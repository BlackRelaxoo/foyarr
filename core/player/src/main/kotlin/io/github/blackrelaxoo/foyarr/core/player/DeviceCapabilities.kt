package io.github.blackrelaxoo.foyarr.core.player

import io.github.blackrelaxoo.foyarr.core.data.settings.AdvancedPlayback

/** One video decoder as the device reports it, with Jellyfin's codec name (`h264`, `hevc`, ...). */
data class VideoDecoder(val codec: String, val maxWidth: Int, val maxHeight: Int, val maxBitDepth: Int)

/** HDR formats the display can show, and the Jellyfin video range types each one allows. */
enum class HdrFormat(val rangeTypes: List<String>) {
    HDR10(listOf("HDR10", "DOVIWithHDR10")),
    HDR10_PLUS(listOf("HDR10Plus", "DOVIWithHDR10Plus")),
    HLG(listOf("HLG", "DOVIWithHLG")),
    DOLBY_VISION(listOf("DOVI")),
}

/**
 * What this device can play, as it reports it: video decoders, HDR formats of the display, audio
 * decoders and the formats the audio output takes as a bitstream. Read on the device by
 * [AndroidDeviceCapabilities]; kept free of Android types so the device profile can be tested.
 */
data class DeviceCapabilities(
    val videoDecoders: List<VideoDecoder>,
    val hdr: Set<HdrFormat>,
    val audioDecoders: Set<String>,
    val audioPassthrough: Set<String>,
    val maxAudioChannels: Int,
    /** Highest codec levels (Jellyfin's numbers) the server may send directly, by codec; none: no limit. */
    val maxLevels: Map<String, Int> = emptyMap(),
    /** "No sound?" (W9): the server turns every sound into stereo AAC, nothing goes out as a bitstream. */
    val soundFromServer: Boolean = false,
    /** Formats left out on purpose ("No" in the sound check): the server converts them. */
    val serverConverts: Set<String> = emptySet(),
) {
    /** For "No sound?": only stereo AAC or MP3 is played as it is; everything else the server converts. */
    fun soundFromServer(): DeviceCapabilities = copy(
        audioDecoders = audioDecoders.intersect(SERVER_SOUND),
        audioPassthrough = emptySet(),
        maxAudioChannels = 2,
        soundFromServer = true,
    )

    /**
     * What the device reports, changed by "Advanced playback": formats switched off are left out,
     * stereo and night mode need decoded sound (no bitstream), and level limits are added.
     */
    fun tuned(advanced: AdvancedPlayback): DeviceCapabilities {
        if (advanced.automatic) return this
        val decodeOnly = advanced.stereo || advanced.nightMode
        // "TV decodes" without a decoder on the TV can only mean the server converts it.
        val converts = advanced.serverConverts + advanced.passthroughOff.filter { it !in audioDecoders }
        return copy(
            hdr = hdr.filter { it.name !in advanced.hdrOff }.toSet(),
            audioDecoders = audioDecoders - converts,
            audioPassthrough = if (decodeOnly) emptySet() else audioPassthrough - advanced.passthroughOff - converts,
            serverConverts = converts,
            maxAudioChannels = if (advanced.stereo) 2 else maxAudioChannels,
            maxLevels = buildMap {
                advanced.h264Level?.let { put("h264", it) }
                advanced.hevcLevel?.let { put("hevc", it) }
            },
        )
    }

    /** Jellyfin video range types this device shows correctly. SDR always works. */
    val rangeTypes: List<String>
        get() = listOf("SDR", "DOVIWithSDR") + hdr.sortedBy { it.ordinal }.flatMap { it.rangeTypes }

    fun decoder(codec: String): VideoDecoder? = videoDecoders.firstOrNull { it.codec == codec }

    /** One line for Diagnostics and the log; contains nothing personal. */
    fun summary(): String = buildString {
        append(videoDecoders.joinToString(", ") { "${it.codec} ${it.maxWidth}x${it.maxHeight} ${it.maxBitDepth}-bit" })
        append("; HDR: ").append(if (hdr.isEmpty()) "none" else hdr.joinToString(", ") { it.name })
        append("; audio: ").append(audioDecoders.sorted().joinToString(","))
        if (audioPassthrough.isNotEmpty()) append("; passthrough: ").append(audioPassthrough.sorted().joinToString(","))
        append("; ").append(maxAudioChannels).append(" ch")
        if (soundFromServer) append("; sound from server")
        if (serverConverts.isNotEmpty()) append("; server converts: ").append(serverConverts.sorted().joinToString(","))
        if (maxLevels.isNotEmpty()) append("; levels: ").append(maxLevels.entries.joinToString(",") { "${it.key}<=${it.value}" })
    }

    private companion object {
        val SERVER_SOUND = setOf("aac", "mp3")
    }
}
