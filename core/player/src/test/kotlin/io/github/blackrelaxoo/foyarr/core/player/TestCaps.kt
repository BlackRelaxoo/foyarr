package io.github.blackrelaxoo.foyarr.core.player

/** Device capabilities for tests: a 4K HDR10 TV, and an old 1080p box without HEVC. */
object TestCaps {
    val tv4k = DeviceCapabilities(
        videoDecoders = listOf(VideoDecoder("h264", 3840, 2160, 8), VideoDecoder("hevc", 3840, 2160, 10), VideoDecoder("vp9", 3840, 2160, 10)),
        hdr = setOf(HdrFormat.HDR10, HdrFormat.HLG),
        audioDecoders = setOf("aac", "mp3", "opus", "flac"),
        audioPassthrough = setOf("ac3", "eac3"),
        maxAudioChannels = 6,
    )

    val oldBox = DeviceCapabilities(
        videoDecoders = listOf(VideoDecoder("h264", 1920, 1080, 8)),
        hdr = emptySet(),
        audioDecoders = setOf("aac", "mp3"),
        audioPassthrough = emptySet(),
        maxAudioChannels = 2,
    )

    val hd = DeviceCapabilities(
        videoDecoders = listOf(VideoDecoder("h264", 1920, 1080, 8), VideoDecoder("hevc", 1920, 1080, 10)),
        hdr = emptySet(),
        audioDecoders = setOf("aac"),
        audioPassthrough = emptySet(),
        maxAudioChannels = 2,
    )

    /** Like the STRONG Leap-S3 4K of the device tests: a DTS decoder, DTS passthrough, a soundbar that cannot play DTS. */
    val box = DeviceCapabilities(
        videoDecoders = listOf(VideoDecoder("h264", 3840, 2160, 8), VideoDecoder("hevc", 3840, 2160, 10)),
        hdr = setOf(HdrFormat.HDR10, HdrFormat.HLG),
        audioDecoders = setOf("aac", "ac3", "dts", "eac3", "flac", "mp3", "opus", "vorbis"),
        audioPassthrough = setOf("ac3", "dts", "eac3", "truehd"),
        maxAudioChannels = 8,
    )
}
