package io.github.blackrelaxoo.foyarr.core.data.home

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.PendingPosition
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.settings.HomeSection
import io.github.blackrelaxoo.foyarr.core.data.settings.HomeSections
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The home screen's rows. [placeholder] while nothing is known yet: tiles in their final size, no spinner. */
data class HomeState(
    val rows: List<HomeRow>,
    val placeholder: Boolean,
    val version: Int = 0,
    /** Nothing is shown because requests failed (not because the libraries are empty): offer "Try again". */
    val failed: Boolean = false,
)

/** The last home screen of each profile, encrypted like everything else that tells what someone watches. */
class HomeCache(private val store: SecretStore) {
    @Serializable
    data class Snapshot(val date: String, val rows: List<HomeRow>)

    fun load(profileId: String, scope: PageScope = PageScope.HOME): Snapshot? = key(profileId, scope)?.let(store::getString)?.let { text ->
        runCatching { json.decodeFromString(Snapshot.serializer(), text) }.getOrNull()
    }

    /** Whether there is a last home screen, without reading it. */
    fun has(profileId: String): Boolean = key(profileId, PageScope.HOME)?.let(store::has) == true

    fun save(profileId: String, snapshot: Snapshot, scope: PageScope = PageScope.HOME) {
        key(profileId, scope)?.let { store.putString(it, json.encodeToString(Snapshot.serializer(), snapshot)) }
    }

    /** Removes the cached pages of a profile (home, Films and Series). */
    fun remove(profileId: String) = CACHED.forEach { scope -> key(profileId, scope)?.let(store::remove) }

    /** Home, Films and Series are cached; genre pages and pages of one library load when opened. */
    private fun key(profileId: String, scope: PageScope): String? = when (scope) {
        PageScope.HOME -> "home-$profileId"
        in CACHED -> "page-${scope.key}-$profileId"
        else -> null
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        val CACHED = listOf(PageScope.HOME, PageScope.FILMS, PageScope.SERIES)
    }
}

/** The row "Your requests" (IDEAS S1): whether this profile has a way to Seerr now, and what the row shows; null without an answer. */
class HomeRequests(val on: () -> Boolean, val load: suspend () -> List<MediaItem>?)

/**
 * The rows of one profile's home screen. Shows the cached rows at once, then refreshes quietly.
 * A refresh never changes the rows at or above the focus or the row below it (they are on
 * screen); it only updates positions and watched marks there. The full fresh page is shown on the
 * next visit. Mixed rows load while scrolling, [LOOKAHEAD] rows ahead of the focus.
 */
class HomeFeed(
    private val library: LibraryRepository,
    private val cache: HomeCache,
    private val profileId: String,
    private val scope: CoroutineScope,
    private val today: () -> LocalDate = LocalDate::now,
    private val kept: () -> List<PendingPosition> = { emptyList() },
    private val io: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
    private val page: PageScope = PageScope.HOME,
    /** What the other profiles of this server on this TV did lately (Top 10, Popular with you all). */
    private val household: suspend () -> Household = { Household() },
    private val time: () -> java.time.LocalTime = java.time.LocalTime::now,
    /** Order and choice of the home screen's sections; other pages keep theirs. */
    private val sections: () -> HomeSections = { HomeSections() },
    /** This page's titles from the trends that are on the server (S6); empty without Seerr. */
    private val trends: suspend () -> List<String> = { emptyList() },
    private val requests: HomeRequests? = null,
) {
    private val mutableState = MutableStateFlow(HomeState(placeholderRows, placeholder = true))
    val state: StateFlow<HomeState> = mutableState.asStateFlow()

    /** Thrown away when the proxy session expired; the app asks to sign in once more. */
    val proxyExpired = MutableStateFlow(false)

    private var rows: List<HomeRow> = emptyList()
    private var fresh: List<HomeRow>? = null
    private var queue = ArrayDeque<RowSpec>()
    /** Sections placed after the curated rows: shown once those have all loaded. */
    private var tail: List<HomeRow> = emptyList()
    private var lastLayout: List<HomeSection>? = null
    private val appearances = mutableMapOf<String, Int>()
    private var focus = 0
    private var started = false
    private var refreshing: Job? = null
    private val loading = Mutex()
    private var lastFailureMs = 0L
    private var version = 0

    /** The last refresh had requests that failed; shown only while no row could be shown. */
    private var failed = false

    /** A visit of the home screen: shows what is known, then refreshes. */
    fun start() {
        scope.launch {
            // Seerr is gone since the last visit, or this is a kids' profile now.
            fun List<HomeRow>.allowed() = if (requests?.on() == true) this else filter { it.spec != RowSpec.Requests }
            val next = fresh?.allowed()
            when {
                next != null -> {
                    fresh = null
                    publish(next, placeholder = false)
                }
                !started -> withContext(io) { cache.load(profileId, page) }?.let { publish(it.rows.allowed(), placeholder = false) }
                rows.size != rows.allowed().size -> publish(rows.allowed(), placeholder = false)
            }
            started = true
            refresh()
        }
    }

    /** "Try again" after nothing could be loaded: placeholders, then a new refresh at once. */
    fun retry() {
        scope.launch {
            lastFailureMs = 0
            failed = false
            if (rows.isEmpty()) publish(placeholderRows, placeholder = true)
            refresh()
        }
    }

    /** The focus is on row [index]: rows further down load now. */
    fun focusRow(index: Int) {
        focus = index
        scope.launch { loadAhead() }
    }

    /** An item changed (watched, favourite, position): every row shows the new state at once. */
    fun update(item: MediaItem) {
        fun List<HomeRow>.patched() = map { row -> row.copy(items = row.items.map { if (it.id == item.id) item else it }) }
        fresh = fresh?.patched()
        publish(rows.patched(), placeholder = false)
    }

    /** Thumbs down: the title leaves every row but the ones that continue what was started. */
    fun dislike(itemId: String) {
        val keep = setOf<RowSpec>(RowSpec.ContinueWatching, RowSpec.NextUp)
        fun List<HomeRow>.without() = mapNotNull { row ->
            if (row.spec in keep) row else row.copy(items = row.items.filterNot { it.id == itemId }).takeIf { it.items.isNotEmpty() }
        }
        fresh = fresh?.without()
        publish(rows.without(), placeholder = false)
    }

    /** "Remove from Continue watching". */
    fun remove(spec: RowSpec, itemId: String) {
        fun List<HomeRow>.without() = mapNotNull { row ->
            if (row.spec != spec) row else row.copy(items = row.items.filterNot { it.id == itemId }).takeIf { it.items.isNotEmpty() }
        }
        fresh = fresh?.without()
        publish(rows.without(), placeholder = false)
    }

    private suspend fun refresh() {
        refreshing?.cancel()
        refreshing = scope.launch {
            try {
                val seed = HomePlanner.seed(today(), profileId, page)
                val layout = if (page == PageScope.HOME) sections().shown() else null
                val specs = layout?.mapNotNull { it.spec() } ?: RowSpec.fixed(page)
                val trending = async { trends() }
                val asked = async { requests?.takeIf { RowSpec.Requests in specs && it.on() }?.let { it.load() } ?: emptyList<MediaItem>().takeIf { _ -> requests?.on() != true } }
                val fixed = coroutineScope { specs.map { spec -> async { spec to if (spec == RowSpec.Requests) withTimeoutOrNull(REQUESTS_WAIT_MS) { asked.await() } else library.homeRow(spec, seed, page) } }.awaitAll() }
                val signals = library.homeSignals(page)?.let { found ->
                    val shared = runCatching { household() }.getOrElse { if (it is ProxyExpiredException || it is kotlinx.coroutines.CancellationException) throw it else Household() }
                    found.copy(household = shared, trends = known(trending))
                }
                // A failing row never empties the page: what loaded is shown; "Try again" only when nothing could be.
                val own = fixed.filter { it.first != RowSpec.Requests }
                failed = own.any { it.second == null } || (signals == null && (layout == null || HomeSection.CURATED in layout))
                if (own.all { it.second == null } && signals == null) {
                    asked.cancel()
                    // Server unreachable: keep what is shown; placeholders become an empty page only if nothing is known.
                    lastFailureMs = System.currentTimeMillis()
                    AppLog.w(TAG, "No row could be loaded")
                    if (mutableState.value.placeholder) publish(emptyList(), placeholder = false)
                    return@launch
                }
                val old = rows.associateBy { it.spec.key }
                val fixedRows = fixed.mapNotNull { (spec, items) ->
                    when {
                        items == null -> old[spec.key] // failed: keep the known row
                        items.isEmpty() -> null
                        else -> HomeRow(spec, items)
                    }
                }
                val curated = layout == null || HomeSection.CURATED in layout
                val plan = when {
                    !curated -> emptyList()
                    signals != null -> HomePlanner.plan(signals, today(), profileId, page, time())
                    else -> rows.map { it.spec }.filter { it.kind != RowKind.FIXED }
                }
                // Sections after the curated rows wait until those have loaded.
                val after = layout?.let { list -> list.drop(list.indexOf(HomeSection.CURATED) + 1).mapNotNull { it.spec() }.map { it.key }.toSet() }.takeIf { curated }.orEmpty()
                val (afterRows, beforeRows) = fixedRows.partition { it.spec.key in after }

                // Rows on screen stay as they are, with current data; everything else is fresh.
                // Sections chosen anew in the settings show at once, in their new order.
                val relaid = lastLayout != null && layout != lastLayout
                lastLayout = layout
                val protectedCount = if (mutableState.value.placeholder || relaid) 0 else (focus + 2).coerceAtMost(rows.size)
                val kept = rows.take(protectedCount).mapIndexedNotNull { index, row -> if (row.spec == RowSpec.Requests && index != focus) fixedRows.firstOrNull { it.spec == row.spec } else row.withDataFrom(fixedRows) }
                val keptKeys = kept.map { it.spec.key }.toSet()
                loading.withLock {
                    appearances.clear()
                    kept.filter { it.spec.kind != RowKind.FIXED }.forEach { row -> row.items.forEach { appearances[it.id] = (appearances[it.id] ?: 0) + 1 } }
                    queue = ArrayDeque(plan.filter { it.key !in keptKeys })
                    tail = afterRows.filter { it.spec.key !in keptKeys }
                    val visible = kept + beforeRows.filter { it.spec.key !in keptKeys }
                    fresh = if (protectedCount > 0) beforeRows + kept.filter { it.spec.kind != RowKind.FIXED } else null
                    publish(visible, placeholder = false)
                }
                loadAhead()
                save()
                // A slow Seerr does not hold up the page: its row follows.
                asked.await()?.let(::showRequests)
            } catch (_: ProxyExpiredException) {
                proxyExpired.value = true
            }
        }
    }

    /** Asks only for "Your requests" again, such as every minute while something downloads. */
    fun refreshRequests() {
        val source = requests?.takeIf { it.on() } ?: return
        scope.launch { source.load()?.let(::showRequests) }
    }

    /**
     * The row "Your requests" with what is known now. The tile with the focus stays where it is: in
     * the focused row titles only change, and new ones come at its end until the next visit.
     */
    private fun showRequests(items: List<MediaItem>) {
        if (mutableState.value.placeholder) return
        val row = HomeRow(RowSpec.Requests, items)
        fun List<HomeRow>.with(row: HomeRow): List<HomeRow> {
            val rest = filter { it.spec != RowSpec.Requests }
            if (row.items.isEmpty()) return rest
            // After the sections before it, wherever the settings put it.
            val before = sections().shown().takeWhile { it != HomeSection.REQUESTS }
            val curated = HomeSection.CURATED in before
            val place = rest.indexOfLast { known -> (curated && known.spec.kind != RowKind.FIXED) || before.any { it.spec()?.key == known.spec.key } } + 1
            return rest.toMutableList().apply { add(place, row) }
        }
        if (HomeSection.REQUESTS !in sections().shown()) return
        fresh = fresh?.with(row)
        val shownAt = rows.indexOfFirst { it.spec == RowSpec.Requests }
        val next = when {
            shownAt == focus && shownAt >= 0 -> {
                val known = rows[shownAt].items.map { it.id }.toSet()
                val current = items.associateBy { it.id }
                rows.map { if (it.spec == RowSpec.Requests) row.copy(items = it.items.map { item -> current[item.id] ?: item } + items.filter { item -> item.id !in known }) else it }
            }
            else -> rows.with(row).takeIf { list -> list.indexOfFirst { it.spec == RowSpec.Requests }.let { it > focus || (it < 0 && shownAt > focus) || it == shownAt } }
        }
        if (next == null) {
            // It would push the focused row down: from the next visit on.
            fresh = (fresh ?: rows).with(row)
        } else if (next != rows) {
            publish(next, placeholder = false)
            save()
        }
    }

    /**
     * The trends as far as they are known. Asked for the first time they take a moment: a page
     * that already shows something waits for them, an empty one does not and has them next time.
     */
    private suspend fun known(trending: Deferred<List<String>>): List<String> {
        val found = if (mutableState.value.placeholder && !trending.isCompleted) null else withTimeoutOrNull(TRENDS_WAIT_MS) { trending.await() }
        trending.cancel()
        return found.orEmpty()
    }

    private suspend fun loadAhead() {
        if (!started && rows.isEmpty()) return
        if (System.currentTimeMillis() - lastFailureMs < RETRY_MS) return
        loading.withLock {
            var added = false
            while (rows.size <= focus + LOOKAHEAD && queue.isNotEmpty()) {
                // Only rows of the last row's kind are left: they would stand together, so the page ends here.
                val spec = nextSpec() ?: run {
                    queue.clear()
                    null
                } ?: break
                val items = try {
                    library.homeRow(spec, HomePlanner.seed(today(), profileId, page), page)
                } catch (_: ProxyExpiredException) {
                    queue.addFirst(spec)
                    proxyExpired.value = true
                    break
                }
                if (items == null) {
                    queue.addFirst(spec) // try again later
                    lastFailureMs = System.currentTimeMillis()
                    if (rows.isEmpty() && !failed) {
                        failed = true
                        publish(rows, placeholder = false)
                    }
                    break
                }
                val row = HomePlanner.accept(spec, items, appearances) ?: continue
                queue.removeAll { it.key == spec.key }
                fresh = fresh?.let { it + row }
                publish(rows + row, placeholder = false)
                added = true
            }
            if (queue.isEmpty() && tail.isNotEmpty()) {
                val shownKeys = rows.map { it.spec.key }.toSet()
                val more = tail.filter { it.spec.key !in shownKeys }
                tail = emptyList()
                fresh = fresh?.let { it + more }
                publish(rows + more, placeholder = false)
                added = true
            }
            if (added) save()
        }
    }

    /** The next planned row whose kind differs from the last row shown (a dropped row may have left two alike). */
    private fun nextSpec(): RowSpec? {
        val lastKind = rows.lastOrNull()?.spec?.kind
        val index = queue.indexOfFirst { it.kind != lastKind }
        return if (index < 0) null else queue.removeAt(index)
    }

    private fun HomeRow.withDataFrom(fixed: List<HomeRow>): HomeRow {
        val current = fixed.flatMap { it.items }.associateBy { it.id }
        return copy(items = items.map { item -> current[item.id] ?: item })
    }

    private fun publish(list: List<HomeRow>, placeholder: Boolean) {
        rows = list
        val positions = kept().associateBy { it.itemId }
        val shown = if (positions.isEmpty()) list else list.map { row ->
            row.copy(items = row.items.map { item -> positions[item.id]?.let { item.copy(positionTicks = it.positionTicks) } ?: item })
        }
        mutableState.value = HomeState(shown, placeholder, ++version, failed = failed && !placeholder && list.isEmpty())
    }

    private fun save() {
        val snapshot = HomeCache.Snapshot(today().toString(), fresh ?: rows)
        scope.launch(io) {
            runCatching { cache.save(profileId, snapshot, page) }.onFailure { AppLog.w(TAG, "Home cache not saved", it) }
        }
    }

    companion object {
        const val LOOKAHEAD = 3
        private const val RETRY_MS = 5_000L
        private const val TRENDS_WAIT_MS = 3_000L
        private const val REQUESTS_WAIT_MS = 1_500L
        private const val TAG = "Home"

        /** First visit without a cache: one wide and one poster row of placeholders. */
        val placeholderRows get() = listOf(HomeRow(RowSpec.ContinueWatching, emptyList()), HomeRow(RowSpec.RecentFilms, emptyList()))
    }
}
