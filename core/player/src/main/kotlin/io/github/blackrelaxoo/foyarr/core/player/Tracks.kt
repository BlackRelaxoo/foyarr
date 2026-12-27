package io.github.blackrelaxoo.foyarr.core.player

import io.github.blackrelaxoo.foyarr.core.data.library.TrackFacts
import io.github.blackrelaxoo.foyarr.core.data.settings.TrackChoice
import java.util.Locale
import okhttp3.HttpUrl

/** How the server delivers a subtitle track for the current stream. */
enum class SubtitleDelivery {
    /** Inside the video file; the player reads it (text, PGS, DVD). */
    EMBED,

    /** A separate file next to the video, loaded through the same HTTP client. */
    EXTERNAL,

    /** Burnt into the picture by the server: only possible while transcoding. */
    ENCODE,
    HLS,
}

/** An audio or subtitle track of the playing version, with Jellyfin's stream index. */
data class SourceTrack(
    val index: Int,
    val title: String,
    val language: String?,
    val codec: String?,
    val channels: Int? = null,
    val isDefault: Boolean = false,
    val forced: Boolean = false,
    val external: Boolean = false,
    val text: Boolean = false,
    val delivery: SubtitleDelivery? = null,
    /** For [SubtitleDelivery.EXTERNAL]: the file, without any token. */
    val deliveryUrl: HttpUrl? = null,
    /** What the track's name is built from (W16). */
    val facts: TrackFacts = TrackFacts(language = language, codec = codec, channels = channels, isDefault = isDefault, forced = forced, external = external),
) {
    // The URL contains the server host, so it is never printed.
    override fun toString() = "SourceTrack($index, $language, $codec, $delivery)"
}

/**
 * Turns a remembered choice of a series into Jellyfin stream indexes for one episode, and a choice
 * made while watching back into a remembered one. Languages are compared as ISO 639 codes, so
 * `de`, `deu` and `ger` are the same.
 */
object TrackChooser {
    /** Subtitle index meaning "off", as Jellyfin uses it. */
    const val OFF = -1

    /** The audio track in the remembered language, the default one first; null when none matches. */
    fun audio(choice: TrackChoice, tracks: List<SourceTrack>): Int? {
        val language = choice.audioLanguage ?: return null
        val matching = tracks.filter { Languages.same(it.language, language) }
        return (matching.firstOrNull { it.isDefault } ?: matching.firstOrNull())?.index
    }

    /** [OFF], the subtitle in the remembered language (full before forced), or null when none matches. */
    fun subtitle(choice: TrackChoice, tracks: List<SourceTrack>): Int? {
        if (choice.subtitlesOff) return OFF
        val language = choice.subtitleLanguage ?: return null
        val matching = tracks.filter { Languages.same(it.language, language) }
        return (matching.firstOrNull { !it.forced } ?: matching.firstOrNull())?.index
    }

    /** What to remember after the tracks [audioIndex] and [subtitleIndex] (null: off) were chosen. */
    fun remember(audioTracks: List<SourceTrack>, subtitleTracks: List<SourceTrack>, audioIndex: Int?, subtitleIndex: Int?): TrackChoice {
        val subtitle = subtitleTracks.firstOrNull { it.index == subtitleIndex }
        return TrackChoice(
            audioLanguage = audioTracks.firstOrNull { it.index == audioIndex }?.language?.let(Languages::normalize),
            subtitleLanguage = subtitle?.language?.let(Languages::normalize),
            subtitlesOff = subtitle == null,
        )
    }
}

/** ISO 639 language codes in one form (639-2/T, `deu`), so tracks and preferences compare. */
object Languages {
    private val BIBLIOGRAPHIC = mapOf(
        "ger" to "deu", "fre" to "fra", "dut" to "nld", "chi" to "zho", "cze" to "ces", "gre" to "ell", "per" to "fas",
        "rum" to "ron", "slo" to "slk", "wel" to "cym", "arm" to "hye", "baq" to "eus", "bur" to "mya", "geo" to "kat",
        "ice" to "isl", "mac" to "mkd", "mao" to "mri", "may" to "msa", "alb" to "sqi", "tib" to "bod",
    )

    fun normalize(code: String): String {
        val lower = code.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
        return when (lower.length) {
            2 -> runCatching { Locale.forLanguageTag(lower).isO3Language }.getOrNull()?.takeIf { it.isNotEmpty() } ?: lower
            else -> BIBLIOGRAPHIC[lower] ?: lower
        }
    }

    fun same(a: String?, b: String?): Boolean = a != null && b != null && normalize(a) == normalize(b)
}
