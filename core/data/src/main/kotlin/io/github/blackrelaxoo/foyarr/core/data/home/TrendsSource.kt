package io.github.blackrelaxoo.foyarr.core.data.home

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrClient
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The Top 10 from real trends (IDEAS S6): what the world watches now, as Jellyseerr knows it from
 * TMDB, and of that only what is on the server, in the order of the trends. The app holds no TMDB
 * key and never asks TMDB itself.
 *
 * Asked once a day per profile (each may see other libraries), in [scope] so that leaving the page
 * does not stop it. The list of the days before is shown at once while the new one is on its way.
 */
class TrendsSource(
    private val store: SecretStore,
    private val scope: CoroutineScope,
    private val today: () -> LocalDate = LocalDate::now,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Serializable
    private data class Lists(val date: String, val films: List<String>, val series: List<String>, val mixed: List<String>)

    private val known = ConcurrentHashMap<String, Lists>()
    private val running = ConcurrentHashMap<String, Deferred<Lists?>>()
    private val failedAt = ConcurrentHashMap<String, Long>()

    /** The Jellyfin ids for a page of [category]; empty when nothing is known, such as without an answer. */
    suspend fun of(profileId: String, category: Category, seerr: SeerrClient, library: LibraryRepository): List<String> {
        val before = known[profileId] ?: read(profileId)?.also { known[profileId] = it }
        val age = before?.let { runCatching { ChronoUnit.DAYS.between(LocalDate.parse(it.date), today()) }.getOrNull() }
        val usable = before.takeIf { age != null && age in 0..KEPT_DAYS }
        val lists = when {
            age == 0L -> usable
            // Just tried in vain: not again on every visit.
            failedAt[profileId]?.let { clock() - it < RETRY_MS } == true -> usable
            else -> refresh(profileId, seerr, library).let { loading -> usable ?: loading.await() }
        } ?: return emptyList()
        return when (category) {
            Category.FILMS -> lists.films
            Category.SERIES -> lists.series
            Category.ALL -> lists.mixed
        }
    }

    fun remove(profileId: String) {
        running.remove(profileId)?.cancel()
        known.remove(profileId)
        store.remove(key(profileId))
    }

    private fun refresh(profileId: String, seerr: SeerrClient, library: LibraryRepository): Deferred<Lists?> = synchronized(running) {
        running[profileId]?.takeIf { it.isActive } ?: scope.async {
            val lists = try {
                load(seerr, library)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null // also when the proxy asks for a sign-in: the page itself says so
            }
            ensureActive()
            if (lists == null) {
                AppLog.w(TAG, "The trends could not be loaded")
                failedAt[profileId] = clock()
            } else {
                failedAt.remove(profileId)
                known[profileId] = lists
                store.putString(key(profileId), json.encodeToString(Lists.serializer(), lists))
            }
            lists
        }.also { running[profileId] = it }
    }

    private suspend fun load(seerr: SeerrClient, library: LibraryRepository): Lists? {
        val date = today().toString()
        val films = trending(seerr, SeerrKind.FILM) ?: return null
        // The first answer says whether Jellyseerr is there at all, before the whole library is read.
        val here = library.tmdbIds() ?: return null
        suspend fun matching(kind: SeerrKind?, first: Page): List<String>? {
            val found = LinkedHashSet<String>()
            var page = first
            while (true) {
                page.titles.mapNotNullTo(found) { (kind, id) -> if (kind == SeerrKind.FILM) here.films[id] else here.series[id] }
                if (found.size >= HomePlanner.TOP_TEN || page.number >= page.pages.coerceAtMost(PAGES)) return found.take(HomePlanner.TOP_TEN)
                page = trending(seerr, kind, page.number + 1) ?: return null
            }
        }
        return Lists(
            date = date,
            films = matching(SeerrKind.FILM, films) ?: return null,
            series = matching(SeerrKind.SERIES, trending(seerr, SeerrKind.SERIES) ?: return null) ?: return null,
            mixed = matching(null, trending(seerr, null) ?: return null) ?: return null,
        )
    }

    private class Page(val number: Int, val pages: Int, val titles: List<Pair<SeerrKind, Int>>)

    private suspend fun trending(seerr: SeerrClient, kind: SeerrKind?, number: Int = 1): Page? =
        seerr.trending(kind, number)?.let { Page(number, it.pages, it.titles) }

    private fun read(profileId: String): Lists? = store.getString(key(profileId))?.let { text ->
        runCatching { json.decodeFromString(Lists.serializer(), text) }.getOrNull()
    }

    private fun key(profileId: String) = "trends-$profileId"

    private companion object {
        const val TAG = "Trends"

        /** A hundred titles each: what comes after that is hardly a trend. */
        const val PAGES = 5
        const val KEPT_DAYS = 7L
        val RETRY_MS = TimeUnit.MINUTES.toMillis(15)
        val json = Json { ignoreUnknownKeys = true }
    }
}
