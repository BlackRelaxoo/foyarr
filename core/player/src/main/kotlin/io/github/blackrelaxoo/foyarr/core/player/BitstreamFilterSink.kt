package io.github.blackrelaxoo.foyarr.core.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink

/**
 * Lets only the bitstream encodings in [allowed] through to the receiver; every other encoded
 * format is reported as unsupported, so Media3's audio renderer decodes it to PCM instead (or,
 * without a decoder, does not play it). Plain PCM always passes.
 *
 * Needed because a `DefaultAudioSink` built with a context reads the TV's own capabilities and
 * ignores `setAudioCapabilities` (Media3 1.11: "only used in the absence of a context"), so a
 * format switched off in the settings still went out as a bitstream.
 */
@OptIn(UnstableApi::class)
class BitstreamFilterSink(sink: AudioSink, private val allowed: Set<Int>) : ForwardingAudioSink(sink) {
    override fun supportsFormat(format: Format): Boolean = passes(format) && super.supportsFormat(format)

    override fun getFormatSupport(format: Format): Int =
        if (passes(format)) super.getFormatSupport(format) else AudioSink.SINK_FORMAT_UNSUPPORTED

    private fun passes(format: Format): Boolean {
        if (format.sampleMimeType == MimeTypes.AUDIO_RAW) return true
        val encoding = MimeTypes.getEncoding(format.sampleMimeType ?: return true, format.codecs)
        return encoding == C.ENCODING_INVALID || encoding in allowed
    }

    companion object {
        /** The Android encodings of Jellyfin's bitstream formats [formats] (`ac3`, `eac3`, `dts`, `truehd`). */
        fun encodings(formats: Collection<String>): Set<Int> =
            PASSTHROUGH.filter { (format, _) -> format in formats }.flatMap { it.second }.toSet()
    }
}
