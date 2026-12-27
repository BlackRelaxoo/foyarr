package io.github.blackrelaxoo.foyarr.core.data.home

import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * What the profiles of one server on this TV did lately, for "Popular with you all" and the Top 10
 * (IDEAS N1, N2). Asked at most once an hour per profile.
 *
 * - Popular with you all: titles other profiles liked, put on My list or watched in the last 60
 *   days. Profiles with a PIN are private and never count.
 * - Top 10: admins read Jellyfin's activity log, which covers every user of the server. Everyone
 *   else gets the titles most played by the profiles of this TV in the last 7 days.
 */
class HouseholdSource(
    /** The other profiles of the same server on this TV, each with its library (null: no token). */
    private val others: (Profile) -> List<Pair<Profile, LibraryRepository?>>,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val cache = ConcurrentHashMap<String, Pair<Long, Household>>()

    suspend fun of(profile: Profile, own: LibraryRepository): Household {
        val now = clock()
        cache[profile.id]?.let { (at, value) -> if (now - at < TimeUnit.HOURS.toMillis(1)) return value }
        val household = load(profile, own, now)
        cache[profile.id] = now to household
        return household
    }

    private suspend fun load(profile: Profile, own: LibraryRepository, now: Long): Household = coroutineScope {
        val others = others(profile)
        val weekAgo = now - TimeUnit.DAYS.toMillis(TOP_TEN_DAYS)
        val server = async { if (own.isAdministrator()) own.serverTopTen(TOP_TEN_DAYS) else null }
        val activities = others.map { (other, library) -> async { other to library?.recentActivity(SHARED_DAYS) } }
        val mine = async { own.recentActivity(TOP_TEN_DAYS) }
        val found = activities.awaitAll()
        val shared = found.filter { (other, _) -> !other.locked }
            .flatMap { (_, activity) -> activity?.loved.orEmpty() + activity?.watched.orEmpty().map { it.first } }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }
        val serverTop = server.await()
        val top = serverTop ?: (found.mapNotNull { it.second } + listOfNotNull(mine.await()))
            .flatMap { activity -> activity.watched.filter { it.second >= weekAgo }.map { it.first } }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }
            .take(HomePlanner.TOP_TEN)
        Household(profiles = others.size + 1, shared = shared, topTen = top, topTenServer = serverTop != null)
    }

    companion object {
        const val SHARED_DAYS = 60L
        const val TOP_TEN_DAYS = 7L
    }
}
