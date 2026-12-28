package io.github.blackrelaxoo.foyarr.core.data.library

import java.time.LocalDate
import kotlinx.serialization.Serializable
import org.jellyfin.sdk.model.api.AudioSpatialFormat
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.VideoRangeType

/** The picture's dynamic range, as far as the badges care. */
enum class VideoRange { SDR, HDR10, HDR10_PLUS, HLG, DOLBY_VISION }

/** An audio or subtitle track of a version. [index] is Jellyfin's stream index. */
data class Track(
    val index: Int,
    /** Jellyfin's display title, such as "Deutsch - Dolby Digital+ - 5.1 - Default". */
    val title: String,
    val language: String?,
    val codec: String?,
    val channels: Int? = null,
    val isDefault: Boolean = false,
    val forced: Boolean = false,
    val external: Boolean = false,
    val hearingImpaired: Boolean = false,
    /** Subtitles: text (SRT, ASS, WebVTT) rather than pictures (PGS, VobSub). */
    val text: Boolean = false,
    val atmos: Boolean = false,
    /** What the track's name is built from (W16). */
    val facts: TrackFacts = TrackFacts(language = language, codec = codec, channels = channels, isDefault = isDefault, forced = forced, external = external, hearingImpaired = hearingImpaired),
)

/** One version (media source) of a film or episode: "4K", "Director's cut", … */
data class Version(
    val id: String,
    val name: String,
    val width: Int?,
    val height: Int?,
    val range: VideoRange,
    val videoCodec: String?,
    val audio: List<Track>,
    val subtitles: List<Track>,
    val defaultAudio: Int?,
    val defaultSubtitle: Int?,
    val bitrate: Int?,
    val sizeBytes: Long?,
) {
    val is4k: Boolean get() = (width ?: 0) >= 3200 || (height ?: 0) >= 2000
    val atmos: Boolean get() = audio.any { it.atmos }
}

/** A chapter with its picture, if the server made one. */
data class Chapter(val name: String, val startTicks: Long, val image: ImageRef?)

/**
 * Everything a details page shows. Films and episodes have [versions] and [chapters]; series
 * have [seasons] and [nextUp]; collections have [members].
 */
data class ItemDetails(
    val item: MediaItem,
    val versions: List<Version> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val studios: List<String> = emptyList(),
    val tagline: String? = null,
    val trailers: List<MediaItem> = emptyList(),
    val extras: List<MediaItem> = emptyList(),
    val similar: List<MediaItem> = emptyList(),
    val seasons: List<MediaItem> = emptyList(),
    val nextUp: MediaItem? = null,
    val members: List<MediaItem> = emptyList(),
    /** Trailers on the web (YouTube and the like), opened in another app. */
    val onlineTrailers: List<OnlineTrailer> = emptyList(),
    /** TheMovieDB's number, by which Seerr knows the title. */
    val tmdbId: Int? = null,
)

/** A trailer on the web: Jellyfin's RemoteTrailers. */
data class OnlineTrailer(val name: String, val url: String)

/** A playlist this profile may add to. */
data class PlaylistChoice(val id: String, val name: String, val count: Int)

/** A person's page: age from the birth date and the films and series of the library they are in. */
data class PersonDetails(
    val person: MediaItem,
    val born: LocalDate?,
    val died: LocalDate?,
    val birthPlace: String?,
    val filmography: List<MediaItem>,
) {
    /** Age today, or at death. */
    fun age(today: LocalDate): Int? = born?.let { java.time.Period.between(it, died ?: today).years }
}

/** How the A to Z grid is sorted. */
@Serializable
enum class BrowseSort { NAME, DATE_ADDED, RELEASE_DATE, RATING, CRITIC_RATING, RUNTIME, DATE_PLAYED, PLAY_COUNT, PARENTAL_RATING, RANDOM }

/** The A to Z grid's choice: kept per profile. */
@Serializable
data class BrowseQuery(
    val films: Boolean = true,
    val libraryId: String? = null,
    val sort: BrowseSort = BrowseSort.NAME,
    val descending: Boolean = false,
    val genre: String? = null,
    /** First year of a decade, such as 1990. */
    val decade: Int? = null,
    val unseen: Boolean = false,
    val favourites: Boolean = false,
    val uhd: Boolean = false,
    val hdr: Boolean = false,
) {
    val filtered: Boolean get() = genre != null || decade != null || unseen || favourites || uhd || hdr

    /** Text for the profile's settings. */
    fun encode(): String = browseJson.encodeToString(serializer(), this)

    companion object {
        fun decode(text: String?): BrowseQuery? = text?.let { runCatching { browseJson.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

private val browseJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = false }

/** One page of the grid and how many items there are in all. */
data class BrowsePage(val items: List<MediaItem>, val total: Int)

/** Search results, each kind on its own. */
data class SearchResults(
    val films: List<MediaItem> = emptyList(),
    val series: List<MediaItem> = emptyList(),
    val episodes: List<MediaItem> = emptyList(),
    val people: List<MediaItem> = emptyList(),
    val other: List<MediaItem> = emptyList(),
) {
    val isEmpty: Boolean get() = films.isEmpty() && series.isEmpty() && episodes.isEmpty() && people.isEmpty() && other.isEmpty()
}

internal fun MediaSourceInfo.toVersion(fallbackName: String): Version {
    val streams = mediaStreams.orEmpty()
    val video = streams.firstOrNull { it.type == MediaStreamType.VIDEO }
    return Version(
        id = id.orEmpty(),
        name = name?.takeIf { it.isNotBlank() } ?: fallbackName,
        width = video?.width,
        height = video?.height,
        range = video.range(),
        videoCodec = video?.codec,
        audio = streams.filter { it.type == MediaStreamType.AUDIO }.map { it.toTrack() },
        subtitles = streams.filter { it.type == MediaStreamType.SUBTITLE }.map { it.toTrack() },
        defaultAudio = defaultAudioStreamIndex,
        defaultSubtitle = defaultSubtitleStreamIndex?.takeIf { it >= 0 },
        bitrate = bitrate,
        sizeBytes = size,
    )
}

internal fun MediaStream?.range(): VideoRange = when (this?.videoRangeType) {
    VideoRangeType.HDR10 -> VideoRange.HDR10
    VideoRangeType.HDR10_PLUS -> VideoRange.HDR10_PLUS
    VideoRangeType.HLG -> VideoRange.HLG
    VideoRangeType.DOVI, VideoRangeType.DOVI_WITH_HDR10, VideoRangeType.DOVI_WITH_HLG, VideoRangeType.DOVI_WITH_SDR,
    VideoRangeType.DOVI_WITH_EL, VideoRangeType.DOVI_WITH_HDR10_PLUS, VideoRangeType.DOVI_WITH_ELHDR10_PLUS,
    -> VideoRange.DOLBY_VISION
    else -> VideoRange.SDR
}

internal fun MediaStream.toTrack(): Track = Track(
    index = index,
    title = displayTitle?.takeIf { it.isNotBlank() } ?: title ?: language ?: codec.orEmpty(),
    language = language,
    codec = codec,
    channels = channels,
    isDefault = isDefault,
    forced = isForced,
    external = isExternal,
    hearingImpaired = isHearingImpaired,
    text = isTextSubtitleStream,
    atmos = audioSpatialFormat == AudioSpatialFormat.DOLBY_ATMOS ||
        listOfNotNull(profile, title, displayTitle).any { it.contains("atmos", ignoreCase = true) },
    facts = TrackFacts.of(this),
)
