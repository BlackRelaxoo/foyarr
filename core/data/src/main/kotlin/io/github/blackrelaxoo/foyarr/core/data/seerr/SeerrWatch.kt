package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import java.util.concurrent.TimeUnit

/**
 * What became of the things one profile asked for (IDEAS S3): titles that are here now and requests
 * an admin declined. Every piece of news is told once; it stays in the [store] until it was seen.
 */
class SeerrWatch(
    private val store: SeerrStore,
    private val profileId: String,
    private val source: SeerrSource,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Asks once and returns what is new. The first time for a profile there is nothing new, or old notices would flood it. */
    suspend fun check(): List<SeerrNews> {
        find()
        val before = store.profiles.value[profileId] ?: SeerrMemory()
        val arrived = if (SeerrAbility.ARRIVALS in source.can) source.arrivals(before.mark).orNull else null
        val mine = if (SeerrAbility.REQUESTS in source.can) source.mine().orNull else null

        val news = mutableListOf<SeerrNews>()
        var unnamed = false
        arrived?.items.orEmpty().filter { it.key !in before.told }.forEach { arrival ->
            val name = arrival.name ?: mine?.firstOrNull { it.kind == arrival.kind && it.id == arrival.id }?.name ?: source.title(arrival.kind, arrival.id).orNull?.title?.name
            if (name == null) unnamed = true else news += SeerrNews(arrival.key, arrival.kind, arrival.id, name, clock(), itemId = arrival.itemId, seasons = arrival.seasons, complete = arrival.complete)
        }
        val told = news.map { it.key }
        val declined = mine?.filter { it.state == SeerrState.DECLINED }
        if (before.declined != null) {
            declined.orEmpty().filter { it.requestId !in before.declined && it.name != null }
                .mapTo(news) { SeerrNews("declined-${it.requestId}", it.kind, it.id, it.name!!, clock(), declined = true) }
        }
        store.update(profileId) { memory ->
            memory.copy(
                // Asked again from the same mark while a title could not be named; what was told already is known by its key.
                mark = arrived?.mark?.takeUnless { unnamed } ?: memory.mark,
                told = (memory.told + told).takeLast(TOLD),
                declined = declined?.associate { it.requestId to (memory.declined?.get(it.requestId) ?: if (memory.declined == null) 0L else clock()) } ?: memory.declined,
                news = (memory.news.filter { old -> clock() - old.atMs < NEWS_MS && news.none { it.key == old.key } } + news).takeLast(NEWS),
            )
        }
        return news
    }

    /** News about a title Jellyfin had not found yet: is it there now? */
    private suspend fun find() {
        if (SeerrAbility.TITLES !in source.can) return
        store.profiles.value[profileId]?.news.orEmpty().filter { it.itemId == null && !it.declined }.takeLast(FIND_AT_ONCE).forEach { news ->
            val itemId = source.title(news.kind, news.id).orNull?.title?.itemId ?: return@forEach
            store.update(profileId) { memory -> memory.copy(news = memory.news.map { if (it.key == news.key) it.copy(itemId = itemId) else it }) }
        }
    }

    companion object {
        private const val TOLD = 200
        private const val NEWS = 20
        private const val FIND_AT_ONCE = 3
        private val NEWS_MS = TimeUnit.DAYS.toMillis(14)

        /** "Ready" and "Declined" stay in the row this long. */
        private val SHOWN_MS = TimeUnit.DAYS.toMillis(3)

        /** The row "Your requests" (S1): everything open, and for a few days what is ready or was declined. */
        fun row(mine: List<SeerrAsked>, memory: SeerrMemory?, now: Long): List<MediaItem> = mine.filter { asked ->
            when (asked.state) {
                SeerrState.HERE -> asked.availableAtMs?.let { now - it < SHOWN_MS } == true
                SeerrState.DECLINED -> memory?.declined?.get(asked.requestId)?.let { now - it < SHOWN_MS } == true
                SeerrState.REMOVED, SeerrState.NONE -> false
                else -> true
            }
        }.map { it.toMediaItem() }
    }
}
