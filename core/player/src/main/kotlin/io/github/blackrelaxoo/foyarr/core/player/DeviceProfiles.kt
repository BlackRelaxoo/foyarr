package io.github.blackrelaxoo.foyarr.core.player

import org.jellyfin.sdk.model.api.CodecProfile
import org.jellyfin.sdk.model.api.CodecType
import org.jellyfin.sdk.model.api.DeviceProfile
import org.jellyfin.sdk.model.api.DirectPlayProfile
import org.jellyfin.sdk.model.api.DlnaProfileType
import org.jellyfin.sdk.model.api.EncodingContext
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.ProfileCondition
import org.jellyfin.sdk.model.api.ProfileConditionType
import org.jellyfin.sdk.model.api.ProfileConditionValue
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import org.jellyfin.sdk.model.api.SubtitleProfile
import org.jellyfin.sdk.model.api.TranscodingProfile

/**
 * Builds the Jellyfin device profile from [DeviceCapabilities], so the server only offers direct
 * play for what this device really decodes and shows; everything else is transcoded to HLS.
 */
object DeviceProfiles {
    const val MAX_STREAMING_BITRATE = 120_000_000
    private const val MAX_STATIC_BITRATE = 200_000_000

    /** Containers ExoPlayer reads, with the video codecs each one can carry. */
    private val CONTAINERS = listOf(
        "mp4,m4v,mov" to listOf("h264", "hevc", "av1", "vp9", "mpeg4"),
        "mkv,webm" to listOf("h264", "hevc", "av1", "vp9", "vp8", "mpeg2video", "mpeg4"),
        "ts,mpegts,m2ts" to listOf("h264", "hevc", "mpeg2video"),
    )

    /** Codecs where the bit depth and HDR range matter. */
    private val HDR_CAPABLE = setOf("hevc", "av1", "vp9")

    /**
     * [pgsDirect] and [assDirect] off: those subtitles are burnt into the picture by the server
     * instead (for devices that show them wrongly), which means transcoding.
     */
    fun build(caps: DeviceCapabilities, pgsDirect: Boolean = true, assDirect: Boolean = true): DeviceProfile {
        val videoCodecs = caps.videoDecoders.map { it.codec }.toSet()
        val audioCodecs = (caps.audioDecoders + caps.audioPassthrough).sorted()
        val directPlay = CONTAINERS.mapNotNull { (container, codecs) ->
            val playable = codecs.filter { it in videoCodecs }
            if (playable.isEmpty()) {
                null
            } else {
                DirectPlayProfile(
                    container = container,
                    videoCodec = playable.joinToString(","),
                    audioCodec = audioCodecs.joinToString(","),
                    type = DlnaProfileType.VIDEO,
                )
            }
        }
        // Only codecs this device decodes. H.264 first: every server can encode it; HEVC is then only copied.
        val transcodeVideo = listOf("h264", "hevc").filter { it in videoCodecs }.ifEmpty { listOf("h264") }
        // Converted sound: Dolby Digital first when it reaches the receiver (5.1 stays 5.1), else AAC.
        val dolbyOut = "ac3" in caps.audioPassthrough && !caps.soundFromServer
        val transcodeAudio = (if (dolbyOut) listOf("ac3") else emptyList()) + listOf("aac", "mp3") +
            listOf("ac3", "eac3").filter { it in audioCodecs && !caps.soundFromServer && !(it == "ac3" && dolbyOut) }
        // A format left out for the receiver and no Dolby Digital to send instead: plain stereo is safest.
        val transcodeChannels = if (!dolbyOut && caps.serverConverts.isNotEmpty()) minOf(2, caps.maxAudioChannels) else caps.maxAudioChannels
        val transcoding = TranscodingProfile(
            container = "ts",
            type = DlnaProfileType.VIDEO,
            videoCodec = transcodeVideo.joinToString(","),
            audioCodec = transcodeAudio.joinToString(","),
            protocol = MediaStreamProtocol.HLS,
            context = EncodingContext.STREAMING,
            maxAudioChannels = transcodeChannels.toString(),
            minSegments = 1,
            breakOnNonKeyFrames = true,
            conditions = emptyList(),
        )
        val codecProfiles = caps.videoDecoders.map { decoder ->
            val conditions = buildList {
                add(condition(ProfileConditionType.LESS_THAN_EQUAL, ProfileConditionValue.WIDTH, decoder.maxWidth.toString()))
                add(condition(ProfileConditionType.LESS_THAN_EQUAL, ProfileConditionValue.HEIGHT, decoder.maxHeight.toString()))
                add(condition(ProfileConditionType.LESS_THAN_EQUAL, ProfileConditionValue.VIDEO_BIT_DEPTH, decoder.maxBitDepth.toString()))
                val ranges = if (decoder.codec in HDR_CAPABLE && decoder.maxBitDepth >= 10) caps.rangeTypes else listOf("SDR")
                add(condition(ProfileConditionType.EQUALS_ANY, ProfileConditionValue.VIDEO_RANGE_TYPE, ranges.joinToString("|")))
                // Only when set in "Advanced playback": by default the device's own report decides.
                caps.maxLevels[decoder.codec]?.let { add(condition(ProfileConditionType.LESS_THAN_EQUAL, ProfileConditionValue.VIDEO_LEVEL, it.toString())) }
            }
            CodecProfile(type = CodecType.VIDEO, codec = decoder.codec, conditions = conditions, applyConditions = emptyList())
        } + listOfNotNull(
            // "No sound?": a 5.1 AAC track is converted too, so only plain stereo leaves the server unchanged.
            if (caps.soundFromServer) {
                CodecProfile(
                    type = CodecType.VIDEO_AUDIO,
                    conditions = listOf(condition(ProfileConditionType.LESS_THAN_EQUAL, ProfileConditionValue.AUDIO_CHANNELS, caps.maxAudioChannels.toString())),
                    applyConditions = emptyList(),
                )
            } else {
                null
            },
        )
        return DeviceProfile(
            name = "Foyarr",
            maxStreamingBitrate = MAX_STREAMING_BITRATE,
            maxStaticBitrate = MAX_STATIC_BITRATE,
            directPlayProfiles = directPlay,
            transcodingProfiles = listOf(transcoding),
            containerProfiles = emptyList(),
            codecProfiles = codecProfiles,
            subtitleProfiles = subtitles(pgsDirect, assDirect),
        )
    }

    /** For songs this TV cannot play as they are: always stereo AAC in HLS, so seeking works. */
    fun convertedMusic(): DeviceProfile = DeviceProfile(
        name = "Foyarr music",
        maxStreamingBitrate = CONVERTED_MUSIC_BITRATE,
        maxStaticBitrate = MAX_STATIC_BITRATE,
        musicStreamingTranscodingBitrate = CONVERTED_MUSIC_BITRATE,
        directPlayProfiles = emptyList(),
        transcodingProfiles = listOf(
            TranscodingProfile(
                container = "ts",
                type = DlnaProfileType.AUDIO,
                videoCodec = "",
                audioCodec = "aac",
                protocol = MediaStreamProtocol.HLS,
                context = EncodingContext.STREAMING,
                maxAudioChannels = "2",
                minSegments = 1,
                breakOnNonKeyFrames = false,
                conditions = emptyList(),
            ),
        ),
        containerProfiles = emptyList(),
        codecProfiles = emptyList(),
        subtitleProfiles = emptyList(),
    )

    /** AAC at this bitrate cannot be told from the original by ear. */
    const val CONVERTED_MUSIC_BITRATE = 320_000

    /**
     * For another app (external player): it plays what it plays, so the file is asked for as it
     * is. Empty containers and codecs mean "all" to Jellyfin (`ContainerHelper.ContainsContainer`).
     * Subtitles stay inside the file; a quality limit can still make the server transcode to HLS.
     */
    fun external(): DeviceProfile = DeviceProfile(
        name = "Foyarr external player",
        maxStreamingBitrate = MAX_STREAMING_BITRATE,
        maxStaticBitrate = MAX_STATIC_BITRATE,
        directPlayProfiles = listOf(DirectPlayProfile(container = "", videoCodec = "", audioCodec = "", type = DlnaProfileType.VIDEO)),
        transcodingProfiles = listOf(
            TranscodingProfile(
                container = "ts",
                type = DlnaProfileType.VIDEO,
                videoCodec = "h264",
                audioCodec = "aac,ac3",
                protocol = MediaStreamProtocol.HLS,
                context = EncodingContext.STREAMING,
                maxAudioChannels = "6",
                minSegments = 1,
                breakOnNonKeyFrames = true,
                conditions = emptyList(),
            ),
        ),
        containerProfiles = emptyList(),
        codecProfiles = emptyList(),
        subtitleProfiles = listOf("srt", "subrip", "ass", "ssa", "vtt", "webvtt", "pgssub", "dvdsub", "dvbsub").map { SubtitleProfile(format = it, method = SubtitleDeliveryMethod.EMBED) },
    )

    private fun condition(type: ProfileConditionType, property: ProfileConditionValue, value: String) =
        ProfileCondition(condition = type, property = property, value = value, isRequired = true)

    private fun subtitles(pgsDirect: Boolean, assDirect: Boolean): List<SubtitleProfile> {
        val ass = listOf("ass", "ssa")
        val text = listOf("srt", "subrip", "vtt", "webvtt") + if (assDirect) ass else emptyList()
        val pictures = listOf("dvdsub") + if (pgsDirect) listOf("pgssub") else emptyList()
        val burnt = listOf("dvbsub") + (if (pgsDirect) emptyList() else listOf("pgssub")) + (if (assDirect) emptyList() else ass)
        return text.map { SubtitleProfile(format = it, method = SubtitleDeliveryMethod.EMBED) } +
            text.map { SubtitleProfile(format = it, method = SubtitleDeliveryMethod.EXTERNAL) } +
            pictures.map { SubtitleProfile(format = it, method = SubtitleDeliveryMethod.EMBED) } +
            burnt.map { SubtitleProfile(format = it, method = SubtitleDeliveryMethod.ENCODE) }
    }
}
