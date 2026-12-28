package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository

/** What a way to Seerr can do. Nothing is shown for what is missing. */
enum class SeerrAbility(val code: String) {
    SEARCH("search"), TITLES("titles"), REQUESTS("requests"), ARRIVALS("arrivals"), DISCOVER("discover"), TRENDS("trends");

    companion object {
        fun of(code: String): SeerrAbility? = entries.firstOrNull { it.code == code }
    }
}

/** Why Seerr did not do it. */
enum class SeerrProblem {
    /** The Jellyfin user is not known to Seerr; asking as somebody else would be wrong. */
    USER_UNKNOWN,
    NOT_ALLOWED,
    QUOTA,
    BLOCKED,
    ALREADY_HERE,
    ALREADY_ASKED,

    /** Seerr, or the way to it, does not answer. */
    NOT_ANSWERING,

    /** Seerr does not take the key any more: something for the admin. */
    KEY_REJECTED,

    /** The plugin is gone or has no Seerr. */
    NOT_SET_UP,

    /** A proxy wants a sign-in first. */
    PROXY,

    /** Too many questions at once. */
    BUSY,
}

sealed interface SeerrAnswer<out T> {
    data class Yes<T>(val value: T) : SeerrAnswer<T>

    /** [quota] says what is used up, for [SeerrProblem.QUOTA]. */
    data class No(val problem: SeerrProblem, val quota: SeerrQuota? = null) : SeerrAnswer<Nothing>

    val orNull: T? get() = (this as? Yes)?.value
}

/**
 * Where requests go (IDEAS C5 and S1 to S6): the plugin Foyarr Companion on the Jellyfin server, or a
 * Seerr connected directly. Always as one person: their rights, their quota, their requests.
 */
interface SeerrSource {
    val can: Set<SeerrAbility>

    /** How Seerr sees the person. */
    suspend fun me(): SeerrAnswer<SeerrMe>

    /** Films and series matching [term], best match first. */
    suspend fun search(term: String): SeerrAnswer<List<SeerrTitle>>

    suspend fun title(kind: SeerrKind, id: Int): SeerrAnswer<SeerrDetails>

    /** The person's requests, newest first: all that are open, and the latest of the others. */
    suspend fun mine(): SeerrAnswer<List<SeerrAsked>>

    /** Asks for a film or a series; [seasons] null: all of it. */
    suspend fun request(kind: SeerrKind, id: Int, seasons: List<Int>? = null): SeerrAnswer<Unit>

    /** What arrived since [mark], the one from the last answer. Null or not its own: nothing, only a new mark. */
    suspend fun arrivals(mark: String?): SeerrAnswer<SeerrArrivals>

    /** Not released yet, most popular first. */
    suspend fun comingSoon(kind: SeerrKind, page: Int = 1): SeerrAnswer<SeerrPage>

    /** What the world watches this week and the server does not have. */
    suspend fun trending(page: Int = 1): SeerrAnswer<SeerrPage>

    /** The streaming services of the region, the most important first. */
    suspend fun services(kind: SeerrKind): SeerrAnswer<List<SeerrService>>

    suspend fun popularOn(service: Int, kind: SeerrKind, page: Int = 1): SeerrAnswer<SeerrPage>

    /** What the world watches this week and this person finds in [library] (S6). Null without an answer. */
    suspend fun trends(library: LibraryRepository): SeerrTrends?
}
