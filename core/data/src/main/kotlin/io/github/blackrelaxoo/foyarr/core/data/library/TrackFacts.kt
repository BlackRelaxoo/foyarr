package io.github.blackrelaxoo.foyarr.core.data.library

import java.util.Locale
import org.jellyfin.sdk.model.api.AudioSpatialFormat
import org.jellyfin.sdk.model.api.MediaStream

/**
 * What is known about an audio or subtitle track, for one clear name everywhere (IDEAS W16):
 * "Deutsch · Dolby Digital 5.1 · Standard", "English · SDH · PGS". The app adds the words in the
 * person's language; the player and the details page use the same ones.
 */
data class TrackFacts(
    val language: String? = null,
    val codec: String? = null,
    /** Jellyfin's codec profile, such as "DTS-HD MA". */
    val profile: String? = null,
    val channels: Int? = null,
    val isDefault: Boolean = false,
    val forced: Boolean = false,
    val external: Boolean = false,
    val hearingImpaired: Boolean = false,
    val commentary: Boolean = false,
    val audioDescription: Boolean = false,
    val atmos: Boolean = false,
    /** The name inside the file ("Director's commentary"), shown when two tracks would read the same. */
    val title: String? = null,
) {
    /** "Dolby Digital Plus", "DTS-HD MA", "PGS"; null when the codec is unknown. */
    val format: String? get() = codec?.let { formatName(it, profile, atmos) }

    /** "5.1", "7.1"; null for mono and stereo, which the app names in words, and when unknown. */
    val layout: String? get() = when (channels) {
        null, 0, 1, 2 -> null
        3 -> "2.1"
        6 -> "5.1"
        7 -> "6.1"
        8 -> "7.1"
        else -> "$channels.0"
    }

    /** The language's name in [locale] ("Deutsch"), or null without a known one. */
    fun languageName(locale: Locale): String? {
        val code = language?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() && it !in NO_LANGUAGE } ?: return null
        val short = code.substringBefore('-').substringBefore('_').let { if (it.length == 3) TWO_LETTERS[BIBLIOGRAPHIC[it] ?: it] ?: it else it }
        val name = Locale.forLanguageTag(short).getDisplayLanguage(locale)
        return name.takeIf { it.isNotBlank() && !it.equals(short, true) }?.replaceFirstChar { it.titlecase(locale) } ?: code.uppercase(Locale.ROOT)
    }

    companion object {
        fun of(stream: MediaStream): TrackFacts {
            val title = stream.title?.trim()?.takeIf { it.isNotEmpty() }
            val words = title?.lowercase(Locale.ROOT).orEmpty()
            return TrackFacts(
                language = stream.language,
                codec = stream.codec,
                profile = stream.profile,
                channels = stream.channels,
                isDefault = stream.isDefault,
                forced = stream.isForced || FORCED.any { it in words },
                external = stream.isExternal,
                hearingImpaired = stream.isHearingImpaired || SDH.containsMatchIn(words),
                commentary = COMMENTARY.any { it in words },
                audioDescription = DESCRIPTION.any { it in words },
                atmos = stream.audioSpatialFormat == AudioSpatialFormat.DOLBY_ATMOS ||
                    listOfNotNull(stream.profile, title).any { it.contains("atmos", ignoreCase = true) },
                title = title,
            )
        }

        /** The name people know a codec by; unknown ones keep Jellyfin's, in capitals. */
        fun formatName(codec: String, profile: String? = null, atmos: Boolean = false): String {
            val kind = profile.orEmpty().uppercase(Locale.ROOT)
            val name = when (codec.lowercase(Locale.ROOT)) {
                "ac3" -> "Dolby Digital"
                "eac3" -> "Dolby Digital Plus"
                "truehd", "mlp" -> "Dolby TrueHD"
                "ac4" -> "Dolby AC-4"
                "dts", "dca" -> when {
                    "DTS:X" in kind || "DTS-X" in kind -> "DTS:X"
                    "HD MA" in kind || "HD-MA" in kind -> "DTS-HD MA"
                    "HRA" in kind -> "DTS-HD HRA"
                    "EXPRESS" in kind -> "DTS Express"
                    "ES" in kind.split(' ', '-') -> "DTS-ES"
                    else -> "DTS"
                }
                "vorbis" -> "Vorbis"
                "opus" -> "Opus"
                "subrip", "srt" -> "SRT"
                "pgssub", "pgs", "hdmv_pgs_subtitle" -> "PGS"
                "dvdsub", "dvd_subtitle", "vobsub" -> "VobSub"
                "dvbsub", "dvb_subtitle" -> "DVB"
                "webvtt", "vtt" -> "WebVTT"
                "mov_text" -> "MP4"
                "ass", "ssa" -> codec.uppercase(Locale.ROOT)
                else -> if (codec.startsWith("pcm", true)) "PCM" else codec.uppercase(Locale.ROOT)
            }
            return if (atmos) "$name Atmos" else name
        }

        private val NO_LANGUAGE = setOf("und", "zxx", "mis", "mul", "qaa")
        private val COMMENTARY = listOf("comment", "kommentar")
        private val DESCRIPTION = listOf("audio descri", "audiodescri", "audiodeskription", "hörfilm", "descriptive")
        private val FORCED = listOf("forced", "erzwungen")
        private val SDH = Regex("""\b(sdh|cc|hoh)\b|hearing impaired|hörgeschädigt""")
        private val TWO_LETTERS: Map<String, String> by lazy {
            Locale.getISOLanguages().mapNotNull { two -> runCatching { Locale.forLanguageTag(two).isO3Language to two }.getOrNull() }.toMap()
        }
        private val BIBLIOGRAPHIC = mapOf(
            "ger" to "deu", "fre" to "fra", "dut" to "nld", "chi" to "zho", "cze" to "ces", "gre" to "ell", "per" to "fas",
            "rum" to "ron", "slo" to "slk", "wel" to "cym", "arm" to "hye", "baq" to "eus", "bur" to "mya", "geo" to "kat",
            "ice" to "isl", "mac" to "mkd", "mao" to "mri", "may" to "msa", "alb" to "sqi", "tib" to "bod",
        )
    }
}
