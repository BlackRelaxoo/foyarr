package io.github.blackrelaxoo.foyarr.core.player

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecList
import android.os.Build
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioCapabilities

/** Reads [DeviceCapabilities] from what the device reports: `MediaCodecList`, the display and the audio output. */
object AndroidDeviceCapabilities {

    private val VIDEO_TYPES = mapOf(
        "video/avc" to "h264",
        "video/hevc" to "hevc",
        "video/av01" to "av1",
        "video/x-vnd.on2.vp9" to "vp9",
        "video/x-vnd.on2.vp8" to "vp8",
        "video/mpeg2" to "mpeg2video",
        "video/mp4v-es" to "mpeg4",
    )

    private val AUDIO_TYPES = mapOf(
        "audio/mp4a-latm" to "aac",
        "audio/mpeg" to "mp3",
        // The sound of most TV channels.
        "audio/mpeg-L2" to "mp2",
        "audio/ac3" to "ac3",
        "audio/eac3" to "eac3",
        "audio/eac3-joc" to "eac3",
        "audio/opus" to "opus",
        "audio/flac" to "flac",
        "audio/vorbis" to "vorbis",
        "audio/vnd.dts" to "dts",
        "audio/vnd.dts.hd" to "dts",
        "audio/true-hd" to "truehd",
    )

    /** Common frame sizes, largest first; the first one a decoder takes is its limit. */
    private val SIZES = listOf(7680 to 4320, 3840 to 2160, 2560 to 1440, 1920 to 1080, 1280 to 720, 720 to 576)

    // HEVC Main10 HDR10+ and AV1 Main10 constants are inlined ints; older devices simply never report them.
    @Suppress("InlinedApi")
    private val TEN_BIT_PROFILES = mapOf(
        "hevc" to setOf(CodecProfileLevel.HEVCProfileMain10, CodecProfileLevel.HEVCProfileMain10HDR10, CodecProfileLevel.HEVCProfileMain10HDR10Plus),
        "vp9" to setOf(CodecProfileLevel.VP9Profile2, CodecProfileLevel.VP9Profile3, CodecProfileLevel.VP9Profile2HDR, CodecProfileLevel.VP9Profile3HDR),
        "av1" to setOf(CodecProfileLevel.AV1ProfileMain10, CodecProfileLevel.AV1ProfileMain10HDR10, CodecProfileLevel.AV1ProfileMain10HDR10Plus),
    )

    fun read(context: Context): DeviceCapabilities {
        val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
        val video = mutableMapOf<String, VideoDecoder>()
        val audio = mutableSetOf<String>()
        var dolbyVisionDecoder = false
        for (info in decoders) {
            for (type in info.supportedTypes) {
                val mime = type.lowercase()
                if (mime == "video/dolby-vision") dolbyVisionDecoder = true
                AUDIO_TYPES[mime]?.let { audio += it }
                val codec = VIDEO_TYPES[mime] ?: continue
                val decoder = videoDecoder(info, type, codec) ?: continue
                val known = video[codec]
                video[codec] = if (known == null) {
                    decoder
                } else {
                    VideoDecoder(
                        codec,
                        maxOf(known.maxWidth, decoder.maxWidth),
                        maxOf(known.maxHeight, decoder.maxHeight),
                        maxOf(known.maxBitDepth, decoder.maxBitDepth),
                    )
                }
            }
        }
        val hdr = displayHdr(context).filter { it != HdrFormat.DOLBY_VISION || dolbyVisionDecoder }.toSet()
        val (passthrough, channels) = audioOutput(context)
        return DeviceCapabilities(
            videoDecoders = video.values.sortedBy { VIDEO_TYPES.values.indexOf(it.codec) },
            hdr = hdr,
            audioDecoders = audio,
            audioPassthrough = passthrough,
            maxAudioChannels = channels,
        )
    }

    private fun videoDecoder(info: MediaCodecInfo, type: String, codec: String): VideoDecoder? {
        val caps = try {
            info.getCapabilitiesForType(type)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val videoCaps = caps.videoCapabilities ?: return null
        val (width, height) = SIZES.firstOrNull { (w, h) -> videoCaps.isSizeSupported(w, h) } ?: return null
        val tenBit = TEN_BIT_PROFILES[codec].orEmpty()
        val bitDepth = if (caps.profileLevels.any { it.profile in tenBit }) 10 else 8
        return VideoDecoder(codec, width, height, bitDepth)
    }

    private fun displayHdr(context: Context): List<HdrFormat> {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return emptyList()
        val types: IntArray = if (Build.VERSION.SDK_INT >= 34) {
            display.mode.supportedHdrTypes
        } else {
            @Suppress("DEPRECATION")
            display.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)
        }
        return types.toList().mapNotNull {
            @Suppress("DEPRECATION", "InlinedApi")
            when (it) {
                Display.HdrCapabilities.HDR_TYPE_HDR10 -> HdrFormat.HDR10
                Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> HdrFormat.HDR10_PLUS
                Display.HdrCapabilities.HDR_TYPE_HLG -> HdrFormat.HLG
                Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> HdrFormat.DOLBY_VISION
                else -> null
            }
        }
    }

    /** Bitstream formats the audio output takes (passthrough to a soundbar or receiver), and its channel count. */
    @OptIn(UnstableApi::class)
    private fun audioOutput(context: Context): Pair<Set<String>, Int> {
        val caps = AudioCapabilities.getCapabilities(context, AudioAttributes.DEFAULT, null)
        val passthrough = buildSet {
            if (caps.supportsEncoding(C.ENCODING_AC3)) add("ac3")
            if (caps.supportsEncoding(C.ENCODING_E_AC3) || caps.supportsEncoding(C.ENCODING_E_AC3_JOC)) add("eac3")
            if (caps.supportsEncoding(C.ENCODING_DTS) || caps.supportsEncoding(C.ENCODING_DTS_HD)) add("dts")
            if (caps.supportsEncoding(C.ENCODING_DOLBY_TRUEHD)) add("truehd")
        }
        val channels = when {
            "truehd" in passthrough || "dts" in passthrough -> 8
            passthrough.isNotEmpty() -> maxOf(6, caps.maxChannelCount)
            else -> maxOf(2, caps.maxChannelCount)
        }
        return passthrough to channels
    }
}
