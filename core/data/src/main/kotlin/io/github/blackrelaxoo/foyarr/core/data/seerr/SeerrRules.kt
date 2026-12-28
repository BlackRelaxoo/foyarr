package io.github.blackrelaxoo.foyarr.core.data.seerr

import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.JsonObject

/**
 * What Seerr's answers mean, for the direct connection: the same states the plugin works out on the
 * server (`docs/API.md` there, "Progress"). Numbers and names after Seerr's source (constants/media.ts,
 * lib/permissions.ts, lib/downloadtracker.ts, entity/MediaRequest.ts).
 */
internal object SeerrRules {
    // MediaRequestStatus
    private const val PENDING = 1
    private const val APPROVED = 2
    private const val DECLINED = 3
    private const val FAILED = 4
    private const val COMPLETED = 5

    // MediaStatus
    private const val MEDIA_UNKNOWN = 1
    private const val MEDIA_PENDING = 2
    private const val MEDIA_PROCESSING = 3
    private const val MEDIA_PARTLY = 4
    private const val MEDIA_HERE = 5
    private const val MEDIA_BLOCKED = 6
    private const val MEDIA_DELETED = 7

    // Permission
    private const val ADMIN = 2L
    private const val REQUEST = 32L
    private const val REQUEST_FILMS = 262_144L
    private const val REQUEST_SERIES = 524_288L

    // TMDB's kinds of release
    private const val LIMITED = 2
    private const val CINEMA = 3
    private const val DIGITAL = 4
    private const val PHYSICAL = 5

    private const val DAY = 10

    /** How long a finished request is worth a look: longer than the row shows it. */
    private val RECENT_MS = TimeUnit.DAYS.toMillis(14)

    /** Whether [permissions] allow requests; without an answer Seerr itself will say no. */
    fun may(permissions: Long?, kind: SeerrKind): Boolean =
        permissions == null || permissions and (ADMIN or REQUEST or if (kind == SeerrKind.FILM) REQUEST_FILMS else REQUEST_SERIES) != 0L

    /** One request from Seerr's list, as far as [details] (Seerr's page about the title, null: not asked) allow. */
    fun asked(request: JsonObject, details: JsonObject?, user: Int?, itemId: String?, today: LocalDate, region: String?): SeerrAsked? {
        val media = request.obj("media") ?: return null
        val kind = SeerrKind.entries.firstOrNull { it.path == (request.string("type") ?: media.string("mediaType")) } ?: return null
        val is4k = request.bool("is4k") == true
        // A copy in normal quality says nothing about a request for 4K.
        val facts = Facts(details, kind, user, itemId != null && !is4k, today, region, specials = true, request = request)
        val seasons = if (kind == SeerrKind.SERIES) facts.seasons() else emptyList()
        val state = if (kind == SeerrKind.SERIES) facts.series(seasons) else facts.film()
        val done = request.string("updatedAt").takeIf { request.int("status") == COMPLETED }
        return SeerrAsked(
            requestId = request.int("id") ?: return null,
            kind = kind,
            id = media.int("tmdbId") ?: return null,
            itemId = itemId,
            availableAtMs = if (state == SeerrState.HERE || state == SeerrState.PARTLY_HERE) {
                instantMs(done ?: media.string(if (kind == SeerrKind.FILM) "mediaAddedAt" else "lastSeasonChange"))
            } else {
                null
            },
            state = state,
            download = facts.download(),
            release = if (kind == SeerrKind.SERIES) facts.seriesRelease(seasons) else facts.filmRelease(),
            seasons = seasons,
            is4k = is4k,
        )
    }

    /** Whether [asked] may be shown, so that its name and pictures are worth a question. */
    fun worthATitle(asked: SeerrAsked, now: Long): Boolean = when (asked.state) {
        SeerrState.HERE -> asked.availableAtMs?.let { now - it < RECENT_MS } == true
        SeerrState.REMOVED -> false
        else -> true
    }

    /**
     * One title. [details] is Seerr's page about it; with [request], only that request counts, and what
     * it brings along about the title is newer than the page.
     */
    class Facts(
        private val details: JsonObject?,
        private val kind: SeerrKind,
        private val user: Int?,
        private val inLibrary: Boolean,
        private val today: LocalDate,
        private val region: String?,
        private val specials: Boolean,
        private val request: JsonObject? = null,
    ) {
        private val is4k = request?.bool("is4k") == true
        private val media = request?.obj("media") ?: details?.obj("mediaInfo")
        private val requests = request?.let(::listOf) ?: media?.objects("requests").orEmpty().filter { it.bool("is4k") != true }
        private val statusName = if (is4k) "status4k" else "status"
        private val status = media?.int(statusName)
        private val blocked = media?.int("status") == MEDIA_BLOCKED
        private val downloads = media?.objects(if (is4k) "downloadStatus4k" else "downloadStatus").orEmpty()

        fun film(): SeerrState = when {
            blocked -> SeerrState.BLOCKED
            status == MEDIA_HERE || inLibrary -> SeerrState.HERE
            else -> state(status, requests, download(), filmOut())
        }

        fun filmRequestable(): Boolean = film() in setOf(SeerrState.NONE, SeerrState.DECLINED, SeerrState.REMOVED)

        fun series(seasons: List<SeerrSeason>): SeerrState {
            if (blocked) return SeerrState.BLOCKED
            val state = when {
                seasons.isNotEmpty() -> SeerrState.together(seasons.map { it.state })
                status == MEDIA_HERE -> SeerrState.HERE
                else -> state(status, requests, download(), out = true)
            }
            // In the library, but Seerr has not noticed yet. A request for some seasons says more by itself.
            return if (inLibrary && request == null && state.ordinal > SeerrState.PARTLY_HERE.ordinal) SeerrState.PARTLY_HERE else state
        }

        /** The requested seasons of a request, else those that can be asked for. */
        fun seasons(): List<SeerrSeason> {
            val known = details?.objects("seasons").orEmpty().associateBy { it.int("seasonNumber") }
            val numbers = request?.objects("seasons")?.mapNotNull { it.int("seasonNumber") }?.distinct()
                ?: known.keys.filterNotNull().filter { (it > 0 || specials) && (known[it]?.int("episodeCount") ?: 0) > 0 }
            val inSeerr = media?.objects("seasons").orEmpty().associateBy { it.int("seasonNumber") }
            return numbers.sorted().map { number ->
                val season = known[number]
                val status = inSeerr[number]?.int(statusName)
                val asked = requests.filter { request -> request.objects("seasons").any { it.int("seasonNumber") == number } }
                val items = downloads.filter { it.obj("episode")?.int("seasonNumber") == number }
                val download = download(items)
                SeerrSeason(
                    number = number,
                    name = season?.string("name"),
                    state = when {
                        blocked -> SeerrState.BLOCKED
                        status == MEDIA_HERE -> SeerrState.HERE
                        else -> state(status, asked, download, seasonOut(number, season))
                    },
                    total = season?.int("episodeCount") ?: 0,
                    downloading = items.mapNotNull { it.obj("episode")?.int("episodeNumber") }.distinct().size,
                    download = download,
                    release = season?.string("airDate")?.let(::day)?.takeIf { it > today }?.let { SeerrRelease(it.toString(), SeerrRelease.Kind.TV) },
                    requestable = !blocked && (status == null || status == MEDIA_UNKNOWN || status == MEDIA_DELETED) &&
                        asked.none { it.int("status") in setOf(PENDING, APPROVED, FAILED) },
                )
            }
        }

        fun download(): SeerrDownload? = download(downloads)

        /** The day the first of [seasons] starts, as long as none has. */
        fun seriesRelease(seasons: List<SeerrSeason>): SeerrRelease? =
            seasons.mapNotNull { it.release }.takeIf { it.isNotEmpty() && it.size == seasons.size }?.minBy { it.date }

        /** When the film can be had: digital before disc before the cinema, in the person's region or else anywhere. */
        fun filmRelease(): SeerrRelease? {
            if (filmOut()) return null
            val (date, kind) = date(DIGITAL)?.to(SeerrRelease.Kind.DIGITAL)
                ?: date(PHYSICAL)?.to(SeerrRelease.Kind.PHYSICAL)
                ?: (date(CINEMA) ?: date(LIMITED) ?: details?.string("releaseDate")?.let(::day))?.to(SeerrRelease.Kind.CINEMA)
                ?: return null
            return SeerrRelease(date.toString(), kind)
        }

        /** Out on disc or digitally anywhere: from then on it can be found. A film that only was in the cinema: nobody knows. */
        private fun filmOut(): Boolean {
            if (details == null) return true
            val home = releases().filter { it.kind == DIGITAL || it.kind == PHYSICAL }
            if (home.isNotEmpty()) return home.any { it.date <= today }
            val cinema = date(CINEMA) ?: date(LIMITED) ?: details.string("releaseDate")?.let(::day) ?: return false
            return cinema <= today
        }

        private fun seasonOut(number: Int, season: JsonObject?): Boolean {
            if (details == null || season == null) return true
            season.string("airDate")?.let(::day)?.let { return it <= today }
            // No date: announced only, unless something of it was broadcast already.
            val last = details.obj("lastEpisodeToAir")?.int("seasonNumber")
            return if (last != null) number <= last else details.string("firstAirDate")?.let(::day)?.let { it <= today } == true
        }

        private inner class Release(val region: String?, val kind: Int, val date: LocalDate)

        private fun releases(): List<Release> = details?.obj("releases")?.objects("results").orEmpty().flatMap { country ->
            country.objects("release_dates").mapNotNull { release ->
                Release(country.string("iso_3166_1"), release.int("type") ?: return@mapNotNull null, release.string("release_date")?.let(::day) ?: return@mapNotNull null)
            }
        }

        private fun date(kind: Int): LocalDate? = releases().filter { it.kind == kind }.let { all ->
            (all.filter { it.region == region }.ifEmpty { all }).minOfOrNull { it.date }
        }

        private fun state(status: Int?, requests: List<JsonObject>, download: SeerrDownload?, out: Boolean): SeerrState {
            val asked = requests.mapNotNull { it.int("status") }
            // Somebody else's declined request is not this person's business.
            val newest = requests.filter { request != null || it.obj("requestedBy")?.int("id") == user }.maxByOrNull { it.int("id") ?: 0 }
            return when {
                download != null -> if (download.status == SeerrDownload.Status.FINISHED) SeerrState.PREPARING else SeerrState.DOWNLOADING
                PENDING in asked -> SeerrState.WAITING
                status == MEDIA_PARTLY -> SeerrState.PARTLY_HERE
                APPROVED in asked || (status == MEDIA_PROCESSING && request == null) -> if (out) SeerrState.SEARCHING else SeerrState.NOT_RELEASED
                FAILED in asked -> SeerrState.FAILED
                newest?.int("status") == DECLINED -> SeerrState.DECLINED
                status == MEDIA_DELETED || COMPLETED in asked -> SeerrState.REMOVED
                status == MEDIA_PENDING && request == null && asked.isEmpty() -> SeerrState.WAITING
                else -> SeerrState.NONE
            }
        }
    }

    /** All downloads together, by size. A season pack is listed once per episode and counts once. */
    private fun download(items: List<JsonObject>): SeerrDownload? {
        val each = items.distinctBy { it.string("downloadId") ?: it }
        if (each.isEmpty()) return null
        fun JsonObject.finished() = string("status") == "completed" || (long("sizeLeft") == 0L && (long("size") ?: 0) > 0)
        val size = each.sumOf { it.double("size") ?: 0.0 }
        val left = each.sumOf { it.double("sizeLeft") ?: 0.0 }
        val statuses = each.map { it.string("status") }
        return SeerrDownload(
            status = when {
                each.all { it.finished() } -> SeerrDownload.Status.FINISHED
                "downloading" in statuses -> SeerrDownload.Status.DOWNLOADING
                statuses.any { it == "warning" || it == "failed" || it == "downloadClientUnavailable" } -> SeerrDownload.Status.PROBLEM
                "paused" in statuses -> SeerrDownload.Status.PAUSED
                statuses.any { it == "queued" || it == "delay" } -> SeerrDownload.Status.QUEUED
                else -> SeerrDownload.Status.DOWNLOADING
            },
            percent = if (size > 0) ((size - left) / size * 100).toInt().coerceIn(0, 100) else 0,
            secondsLeft = each.filterNot { it.finished() }.mapNotNull { seconds(it.string("timeLeft")) }.maxOrNull(),
            count = each.size,
        )
    }

    /** `01:12:30`, or `2.01:12:30` with days. */
    fun seconds(text: String?): Long? {
        val (days, hours, minutes, seconds) = Regex("(?:(\\d+)\\.)?(\\d+):(\\d+):(\\d+).*").matchEntire(text ?: return null)?.destructured ?: return null
        return (((days.toLongOrNull() ?: 0) * 24 + hours.toLong()) * 60 + minutes.toLong()) * 60 + seconds.toLong()
    }

    private fun day(text: String): LocalDate? = runCatching { LocalDate.parse(text.take(DAY)) }.getOrNull()
}
