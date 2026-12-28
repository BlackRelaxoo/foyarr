package io.github.blackrelaxoo.foyarr.core.data.home

import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrAnswer
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrPage
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrProblem
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrService
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrSource
import io.github.blackrelaxoo.foyarr.core.data.seerr.toMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The rows of the page "Discover" (IDEAS S5): the person's requests, what the world watches and the
 * server does not have, what is coming, and what is popular on each streaming service. All of it comes
 * from Seerr. Rows load while scrolling, [LOOKAHEAD] ahead of the focus, and grow to the right.
 */
class DiscoverFeed(
    private val source: SeerrSource,
    private val scope: CoroutineScope,
    /** The row "Your requests"; null without an answer. */
    private val requests: suspend () -> List<MediaItem>?,
) {
    private val mutableState = MutableStateFlow(HomeState(PLACEHOLDERS, placeholder = true))
    val state: StateFlow<HomeState> = mutableState.asStateFlow()

    /** Why nothing could be shown; null while something is. */
    private val mutableProblem = MutableStateFlow<SeerrProblem?>(null)
    val problem: StateFlow<SeerrProblem?> = mutableProblem.asStateFlow()

    private var asked: List<MediaItem> = emptyList()
    private var rows: List<HomeRow> = emptyList()
    private val queue = ArrayDeque<RowSpec>()

    /** The next page of each row; missing at its end. */
    private val pages = mutableMapOf<String, Int>()
    private val loading = Mutex()
    private var planned = false
    private var focus = 0

    /** The page is on screen (again): requests made since show at once, everything else stays as it was. */
    fun start() {
        scope.launch {
            requests()?.let {
                asked = it
                publish()
            }
        }
        scope.launch { load() }
    }

    fun retry() {
        mutableProblem.value = null
        mutableState.value = HomeState(PLACEHOLDERS, placeholder = true)
        start()
    }

    /** Only the requests again, such as every minute while something downloads. */
    fun refreshRequests() {
        scope.launch {
            requests()?.let {
                asked = it
                publish()
            }
        }
    }

    /** The focus is in row [index] of the page, on its title number [column]. */
    fun focus(index: Int, column: Int) {
        focus = index
        scope.launch {
            load()
            val row = mutableState.value.rows.getOrNull(index) ?: return@launch
            if (column >= row.items.size - MORE_AHEAD) more(row.spec)
        }
    }

    private suspend fun load() = loading.withLock {
        if (!planned) {
            val services = coroutineScope {
                queue.clear()
                queue += listOf(RowSpec.TrendingOutside, RowSpec.ComingSoon(films = true), RowSpec.ComingSoon(films = false))
                val services = async { source.services(SeerrKind.FILM) }
                loadAhead()
                services.await()
            }
            services.orNull?.take(SERVICES)?.mapTo(queue) { service: SeerrService -> RowSpec.PopularOn(service.id, service.name) }
            planned = rows.isNotEmpty() || services is SeerrAnswer.Yes
            if (planned && rows.isEmpty()) mutableProblem.value = null
        }
        loadAhead()
        if (rows.isEmpty() && mutableState.value.placeholder) publish()
    }

    private suspend fun loadAhead() {
        while (queue.isNotEmpty() && shown().size <= focus + LOOKAHEAD) {
            val specs = List(AT_ONCE.coerceAtMost(queue.size)) { queue.removeFirst() }
            val loaded = coroutineScope { specs.map { spec -> async { spec to first(spec) } }.awaitAll() }
            loaded.forEach { (_, answer) -> if (answer is SeerrAnswer.No && rows.isEmpty()) mutableProblem.value = answer.problem }
            val found = loaded.mapNotNull { (spec, answer) -> answer.orNull?.takeIf { it.isNotEmpty() }?.let { HomeRow(spec, it) } }
            if (found.isEmpty()) continue
            rows = rows + found
            mutableProblem.value = null
            publish()
        }
    }

    /** The start of a row: a page the plugin or the library's titles left little of is not enough. */
    private suspend fun first(spec: RowSpec): SeerrAnswer<List<MediaItem>> {
        val items = mutableListOf<MediaItem>()
        pages[spec.key] = 1
        repeat(FIRST_PAGES) {
            val page = pages[spec.key] ?: return@repeat
            when (val answer = page(spec, page)) {
                is SeerrAnswer.No -> return if (items.isEmpty()) answer else SeerrAnswer.Yes(items.distinctBy { it.id })
                is SeerrAnswer.Yes -> items += answer.value.items(spec)
            }
            if (items.size >= ENOUGH) return SeerrAnswer.Yes(items.distinctBy { it.id })
        }
        return SeerrAnswer.Yes(items.distinctBy { it.id })
    }

    private suspend fun more(spec: RowSpec) = loading.withLock {
        val page = pages[spec.key] ?: return@withLock
        val row = rows.firstOrNull { it.spec == spec }?.takeIf { it.items.size < LONGEST } ?: return@withLock
        val items = page(spec, page).orNull?.items(spec) ?: return@withLock
        rows = rows.map { if (it.spec == spec) row.copy(items = (row.items + items).distinctBy { item -> item.id }) else it }
        publish()
    }

    private fun SeerrPage.items(spec: RowSpec): List<MediaItem> {
        pages.remove(spec.key)
        next?.let { pages[spec.key] = it }
        return titles.map { it.toMediaItem() }
    }

    private suspend fun page(spec: RowSpec, page: Int): SeerrAnswer<SeerrPage> = when (spec) {
        RowSpec.TrendingOutside -> source.trending(page)
        is RowSpec.ComingSoon -> source.comingSoon(if (spec.films) SeerrKind.FILM else SeerrKind.SERIES, page)
        is RowSpec.PopularOn -> popular(spec.service, page)
        else -> SeerrAnswer.No(SeerrProblem.NOT_ANSWERING)
    }

    /** Films and series of a service in turns. */
    private suspend fun popular(service: Int, page: Int): SeerrAnswer<SeerrPage> = coroutineScope {
        val films = async { source.popularOn(service, SeerrKind.FILM, page) }
        val series = source.popularOn(service, SeerrKind.SERIES, page)
        val first = films.await()
        if (first is SeerrAnswer.No && series is SeerrAnswer.No) return@coroutineScope first
        val both = listOfNotNull(first.orNull, series.orNull)
        val longest = both.maxOf { it.titles.size }
        SeerrAnswer.Yes(SeerrPage((0 until longest).flatMap { index -> both.mapNotNull { it.titles.getOrNull(index) } }, both.mapNotNull { it.next }.minOrNull()))
    }

    private fun shown(): List<HomeRow> = if (asked.isEmpty()) rows else listOf(HomeRow(RowSpec.Requests, asked)) + rows

    /** What was asked for since the lists were loaded shows in them at once. */
    private fun publish() {
        val known = asked.mapNotNull { it.outside }.associateBy { it.kind to it.id }
        val current = shown().map { row ->
            if (row.spec == RowSpec.Requests) row else row.copy(items = row.items.map { item -> item.outside?.let { known[it.kind to it.id] }?.let { item.copy(outside = item.outside.copy(status = it.status)) } ?: item })
        }
        val waiting = current.isEmpty() && mutableProblem.value == null && !planned
        mutableState.value = HomeState(if (waiting) PLACEHOLDERS else current, placeholder = waiting, version = mutableState.value.version + 1, failed = current.isEmpty() && mutableProblem.value != null)
    }

    private companion object {
        val PLACEHOLDERS = listOf(HomeRow(RowSpec.TrendingOutside, emptyList()), HomeRow(RowSpec.ComingSoon(films = true), emptyList()))
        const val LOOKAHEAD = 3
        const val AT_ONCE = 3
        const val FIRST_PAGES = 3
        const val ENOUGH = 12
        const val MORE_AHEAD = 8
        const val LONGEST = 100

        /** The most important ones; TMDB knows more than a hundred for some countries. */
        const val SERVICES = 8
    }
}
