package io.github.blackrelaxoo.foyarr.core.player

import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.library.Suggestion
import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind

/**
 * A media segment (intro, recap, credits …) in milliseconds. [learned]: not from the server but
 * from where the person skipped in an earlier episode; only ever offered, never skipped alone.
 */
data class Segment(val kind: SegmentKind, val startMs: Long, val endMs: Long, val learned: Boolean = false) {
    operator fun contains(positionMs: Long) = positionMs in startMs until endMs
}

data class ChapterMark(val name: String?, val startMs: Long)

/**
 * Jellyfin's trickplay sheets for one width: [tileWidth] pictures across and [tileHeight] down on
 * each sheet, one every [intervalMs], row by row. [count] is Jellyfin's `ThumbnailCount`: normally
 * the number of pictures, but when the server took over sheets that were already there it is the
 * number of **sheets** (Jellyfin 12.4, `TrickplayManager`, "Import tiles"), so it never limits
 * which picture is shown.
 */
data class TrickplayInfo(
    val width: Int,
    val height: Int,
    val tileWidth: Int,
    val tileHeight: Int,
    val count: Int,
    val intervalMs: Int,
) {
    /** Which sheet and where on it the picture for [positionMs] is; [durationMs] 0 while unknown. */
    fun frame(positionMs: Long, durationMs: Long = 0): TrickplayFrame? {
        if (intervalMs <= 0 || tileWidth <= 0 || tileHeight <= 0) return null
        // The server rounds the number of pictures, so the last seconds may have none of their own.
        val last = if (durationMs > 0) maxOf(count.toLong(), durationMs / intervalMs, 1) - 1 else Long.MAX_VALUE
        val number = (positionMs.coerceAtLeast(0) / intervalMs).coerceAtMost(last).toInt()
        val perSheet = tileWidth * tileHeight
        val onSheet = number % perSheet
        return TrickplayFrame(number / perSheet, onSheet % tileWidth, onSheet / tileWidth, tileWidth, tileHeight, width, height)
    }
}

/**
 * One preview picture: on sheet number [sheet], in [column] and [row] of a grid of [columns] by
 * [rows]. The grid is laid over the sheet as it was loaded, so a sheet that arrives smaller than
 * the server says is still cut right. [width] and [height] give the picture's shape.
 */
data class TrickplayFrame(val sheet: Int, val column: Int, val row: Int, val columns: Int, val rows: Int, val width: Int, val height: Int)

/** The next episode of the series, for the card during the credits. */
data class NextEpisode(
    val itemId: String,
    val name: String,
    val season: Int?,
    val episode: Int?,
    val image: ImageRef?,
    /** After a film (W21): why this one; null for the next episode or a queued title. */
    val suggestion: Suggestion? = null,
    /** The title's logo; not for an episode, whose card shows the episode's own name. */
    val logo: ImageRef? = null,
)

/** A name and what they play. */
data class CastMember(val name: String, val role: String?)

/**
 * Everything the player shows besides the picture: segments to skip, chapters, preview pictures,
 * the next episode and artwork for its card. Each part may be missing: older servers
 * have no segments, many films no trickplay.
 */
data class PlaybackExtras(
    val name: String? = null,
    val seriesId: String? = null,
    val seriesName: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val chapters: List<ChapterMark> = emptyList(),
    /** Per media source id. */
    val trickplay: Map<String, TrickplayInfo> = emptyMap(),
    /** The film's frame rate, for matching the display. */
    val frameRate: Float? = null,
    val artwork: ImageRef? = null,
    /** The title as a picture (an episode: that of its series). */
    val logo: ImageRef? = null,
    val segments: List<Segment> = emptyList(),
    val next: NextEpisode? = null,
    /** The series' episode before this one. */
    val previous: NextEpisode? = null,
    /** For the pause screen. */
    val overview: String? = null,
    val officialRating: String? = null,
    val communityRating: Float? = null,
    /** A film (not an episode or a video), for cinema mode. */
    val movie: Boolean = false,
    /** For the credits card (W20). */
    val cast: List<CastMember> = emptyList(),
    val music: List<String> = emptyList(),
    val directors: List<String> = emptyList(),
) {
    companion object {
        val NONE = PlaybackExtras()
    }
}
