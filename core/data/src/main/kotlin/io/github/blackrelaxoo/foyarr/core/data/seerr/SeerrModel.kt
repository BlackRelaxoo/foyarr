package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import kotlinx.serialization.Serializable

/** Films and series can be asked for. [path] is Seerr's name of the kind, [type] the plugin's. */
@Serializable
enum class SeerrKind(val path: String, val type: String) {
    FILM("movie", "movie"),
    SERIES("tv", "series"),
    ;

    companion object {
        fun ofType(type: String?): SeerrKind? = entries.firstOrNull { it.type == type }
    }
}

/** How far a title in a list is. */
@Serializable
enum class SeerrStatus(val code: String) {
    /** Nobody asked for it yet. */
    NONE("none"),
    REQUESTED("requested"),
    PARTLY_HERE("partly_available"),
    HERE("available"),
    BLOCKED("blocked"),
    ;

    companion object {
        /** From Seerr's media status (constants/media.ts). */
        fun of(status: Int?): SeerrStatus = when (status) {
            2, 3 -> REQUESTED
            4 -> PARTLY_HERE
            5 -> HERE
            6 -> BLOCKED
            else -> NONE // unknown (1), deleted (7) or never heard of
        }

        /** From the plugin; a value of a later version is shown without offering a request. */
        fun of(code: String?): SeerrStatus = entries.firstOrNull { it.code == code } ?: REQUESTED
    }
}

/** What becomes of a request, a season or a whole title. The order decides when several apply: the first wins. */
@Serializable
enum class SeerrState(val code: String) {
    BLOCKED("blocked"),
    HERE("available"),
    DOWNLOADING("downloading"),
    PREPARING("preparing"),
    WAITING("waiting"),
    PARTLY_HERE("partly_available"),
    NOT_RELEASED("not_released"),
    SEARCHING("searching"),
    FAILED("failed"),
    DECLINED("declined"),
    REMOVED("removed"),
    NONE("none"),
    ;

    /** Something moves: worth asking again every minute. */
    val moving: Boolean get() = this == DOWNLOADING || this == PREPARING

    companion object {
        fun of(code: String?): SeerrState = entries.firstOrNull { it.code == code } ?: SEARCHING

        /** A series (or a request) from its seasons: here only if all of them are, else a season that is here counts as part. */
        fun together(seasons: List<SeerrState>): SeerrState = when {
            seasons.isEmpty() -> NONE
            seasons.all { it == HERE } -> HERE
            else -> seasons.map { if (it == HERE) PARTLY_HERE else it }.minBy { it.ordinal }
        }
    }
}

/** What is in the download queue. */
@Serializable
data class SeerrDownload(val status: Status = Status.DOWNLOADING, val percent: Int = 0, val secondsLeft: Long? = null, val count: Int = 1) {
    @Serializable
    enum class Status(val code: String) {
        QUEUED("queued"), DOWNLOADING("downloading"), PAUSED("paused"), FINISHED("finished"), PROBLEM("problem");

        companion object {
            fun of(code: String?): Status = entries.firstOrNull { it.code == code } ?: DOWNLOADING
        }
    }
}

/** When a title that is not out yet can be had: [date] as `2027-03-12`. */
@Serializable
data class SeerrRelease(val date: String, val kind: Kind) {
    @Serializable
    enum class Kind(val code: String) {
        DIGITAL("digital"), PHYSICAL("physical"), CINEMA("cinema"), TV("tv"), OTHER("");

        companion object {
            fun of(code: String?): Kind = entries.firstOrNull { it.code == code } ?: OTHER
        }
    }
}

/** A season; [total], [here] and [downloading] count episodes. */
@Serializable
data class SeerrSeason(
    val number: Int,
    val name: String? = null,
    val state: SeerrState = SeerrState.NONE,
    val total: Int = 0,
    val here: Int? = null,
    val downloading: Int = 0,
    val download: SeerrDownload? = null,
    val release: SeerrRelease? = null,
    val requestable: Boolean = false,
)

/** A title from Seerr's search or one of its lists. */
data class SeerrTitle(
    val id: Int,
    val kind: SeerrKind,
    val name: String,
    val year: Int? = null,
    /** The cinema for films, the first episode for series: `2027-03-12`. */
    val releaseDate: String? = null,
    val overview: String? = null,
    val poster: ImageRef? = null,
    val backdrop: ImageRef? = null,
    val status: SeerrStatus = SeerrStatus.NONE,
    /** The title in the library, if this person can see it there. */
    val itemId: String? = null,
) {
    val key: String get() = "${kind.path}-$id"
}

/** Everything about one title. */
data class SeerrDetails(
    val title: SeerrTitle,
    val genres: List<String> = emptyList(),
    val runtimeMinutes: Int? = null,
    val rating: Float? = null,
    val state: SeerrState = SeerrState.NONE,
    val requestable: Boolean = false,
    val download: SeerrDownload? = null,
    val release: SeerrRelease? = null,
    /** Empty for films. */
    val seasons: List<SeerrSeason> = emptyList(),
)

/** One request of the person. [name] is null if Seerr could not load the title just now. */
data class SeerrAsked(
    val requestId: Int,
    val kind: SeerrKind,
    val id: Int,
    val name: String? = null,
    val year: Int? = null,
    val poster: ImageRef? = null,
    val backdrop: ImageRef? = null,
    val itemId: String? = null,
    val availableAtMs: Long? = null,
    val state: SeerrState = SeerrState.SEARCHING,
    val download: SeerrDownload? = null,
    val release: SeerrRelease? = null,
    /** The requested seasons; empty for films. */
    val seasons: List<SeerrSeason> = emptyList(),
    val is4k: Boolean = false,
)

/** How many titles (for series: seasons) somebody may ask for in [days]; null: the limit never resets. */
@Serializable
data class SeerrQuota(val limit: Int, val days: Int?, val used: Int, val remaining: Int)

/** How Seerr sees the person. */
data class SeerrMe(
    val known: Boolean,
    val mayFilms: Boolean = false,
    val maySeries: Boolean = false,
    /** Single seasons are switched off: only the whole series can be asked for. */
    val wholeSeriesOnly: Boolean = false,
    val filmQuota: SeerrQuota? = null,
    val seriesQuota: SeerrQuota? = null,
) {
    fun may(kind: SeerrKind) = if (kind == SeerrKind.FILM) mayFilms else maySeries
    fun quota(kind: SeerrKind) = if (kind == SeerrKind.FILM) filmQuota else seriesQuota
}

/** A streaming service TMDB knows for the region. */
@Serializable
data class SeerrService(val id: Int, val name: String)

/** One page of titles; [next] is null after the last. */
data class SeerrPage(val titles: List<SeerrTitle>, val next: Int?)

/** A requested title that is here now. The same one always has the same [key]. */
data class SeerrArrival(
    val key: String,
    val kind: SeerrKind,
    val id: Int,
    val name: String?,
    val itemId: String?,
    val seasons: List<Int> = emptyList(),
    /** False: only the first episodes. */
    val complete: Boolean = true,
)

/** What arrived since the last time, and the [mark] to ask with next time. */
data class SeerrArrivals(val mark: String, val items: List<SeerrArrival>)

/** Jellyfin ids of what the world watches and this person finds on the server, for the Top 10 (S6). */
@Serializable
data class SeerrTrends(val films: List<String>, val series: List<String>, val mixed: List<String>)

/**
 * What a tile of the app needs to know about a title from Seerr. It travels inside [MediaItem], so
 * that the rows, the cache and the pictures work as they do for the library.
 */
@Serializable
data class Outside(
    val kind: SeerrKind,
    val id: Int,
    /** Null: a title from a list, of which only [status] is known. */
    val state: SeerrState? = null,
    val status: SeerrStatus = SeerrStatus.NONE,
    val download: SeerrDownload? = null,
    val release: SeerrRelease? = null,
    val seasons: List<SeerrSeason> = emptyList(),
    /** The title in the library, if this person can see it there. */
    val itemId: String? = null,
    val releaseDate: String? = null,
    /** Asked for in 4K. */
    val is4k: Boolean = false,
)

private fun outsideId(kind: SeerrKind, id: Int) = "seerr-${kind.path}-$id"

private fun SeerrKind.itemKind() = if (this == SeerrKind.FILM) ItemKind.MOVIE else ItemKind.SERIES

fun SeerrTitle.toMediaItem(): MediaItem = MediaItem(
    id = outsideId(kind, id),
    name = name,
    kind = kind.itemKind(),
    year = year,
    overview = overview,
    poster = poster,
    backdrop = backdrop,
    wide = backdrop ?: poster,
    outside = Outside(kind, id, status = status, itemId = itemId, releaseDate = releaseDate),
)

/** One tile per request: the same series can have several, one per season asked for. */
fun SeerrAsked.toMediaItem(): MediaItem = MediaItem(
    id = "${outsideId(kind, id)}-$requestId",
    name = name.orEmpty(),
    kind = kind.itemKind(),
    year = year,
    poster = poster,
    backdrop = backdrop,
    wide = backdrop ?: poster,
    outside = Outside(kind, id, state = state, status = statusOf(state), download = download, release = release, seasons = seasons, itemId = itemId, is4k = is4k),
)

/** What a list would say about a title in [state]. */
fun statusOf(state: SeerrState): SeerrStatus = when (state) {
    SeerrState.BLOCKED -> SeerrStatus.BLOCKED
    SeerrState.HERE -> SeerrStatus.HERE
    SeerrState.PARTLY_HERE -> SeerrStatus.PARTLY_HERE
    SeerrState.DECLINED, SeerrState.REMOVED, SeerrState.NONE -> SeerrStatus.NONE
    else -> SeerrStatus.REQUESTED
}
