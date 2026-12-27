package io.github.blackrelaxoo.foyarr.core.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import io.github.blackrelaxoo.foyarr.core.data.settings.AdvancedPlayback
import io.github.blackrelaxoo.foyarr.core.data.settings.BufferSize
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.jellyfin.sdk.model.api.ProfileConditionValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Advanced playback": what the server is told, and the sound processing, without a device. */
@OptIn(UnstableApi::class)
class AdvancedPlaybackTest {

    @Test
    fun `automatic changes nothing`() {
        assertSame(TestCaps.tv4k, TestCaps.tv4k.tuned(AdvancedPlayback()))
    }

    @Test
    fun `formats switched off are left out, so the server converts them`() {
        val tuned = TestCaps.tv4k.tuned(AdvancedPlayback(hdrOff = setOf("HDR10"), passthroughOff = setOf("ac3")))
        assertEquals(setOf(HdrFormat.HLG), tuned.hdr)
        assertEquals(setOf("eac3"), tuned.audioPassthrough)
        assertEquals("no AC-3 decoder on this TV, so the server converts it", setOf("ac3"), tuned.serverConverts)
        val ranges = DeviceProfiles.build(tuned).codecProfiles.first { it.codec == "hevc" }.conditions
            .first { it.property == ProfileConditionValue.VIDEO_RANGE_TYPE }.value.orEmpty().split('|')
        assertTrue("HLG" in ranges)
        assertTrue("HDR10" !in ranges)
    }

    @Test
    fun `No in the sound check - the codec is left out of the profile entirely, Dolby Digital first for converted sound`() {
        val tuned = TestCaps.box.tuned(AdvancedPlayback(serverConverts = setOf("dts")))
        assertTrue("dts" !in tuned.audioDecoders)
        assertTrue("dts" !in tuned.audioPassthrough)
        val profile = DeviceProfiles.build(tuned)
        assertTrue(profile.directPlayProfiles.all { "dts" !in it.audioCodec.orEmpty().split(',') })
        assertEquals("ac3,aac,mp3,eac3", profile.transcodingProfiles.single().audioCodec)
        assertEquals("8", profile.transcodingProfiles.single().maxAudioChannels)
        assertTrue(tuned.summary().endsWith("server converts: dts"))
        assertTrue(bitstreamAllowed(AdvancedPlayback(serverConverts = setOf("dts"))).none { it == C.ENCODING_DTS || it == C.ENCODING_DTS_HD })
    }

    @Test
    fun `TV decodes only with a decoder - without one the server converts`() {
        // The box decodes DTS: it stays playable directly, but only as PCM.
        val decodes = TestCaps.box.tuned(AdvancedPlayback(passthroughOff = setOf("dts")))
        assertTrue("dts" in decodes.audioDecoders)
        assertTrue("dts" !in decodes.audioPassthrough)
        assertEquals(emptySet<String>(), decodes.serverConverts)
        // The 4K TV has no TrueHD... and no AC-3 decoder: "TV decodes" for AC-3 cannot work there.
        val none = TestCaps.tv4k.tuned(AdvancedPlayback(passthroughOff = setOf("ac3")))
        assertEquals(setOf("ac3"), none.serverConverts)
        assertTrue(DeviceProfiles.build(none).directPlayProfiles.all { "ac3" !in it.audioCodec.orEmpty().split(',') })
    }

    @Test
    fun `the sink refuses bitstreams that are not allowed, so the renderer decodes them`() {
        // A sink that, like the TV's own, would take every format as a bitstream.
        val everything = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(androidx.media3.exoplayer.audio.AudioSink::class.java)) { _, method, _ ->
            when (method.name) {
                "supportsFormat" -> true
                "getFormatSupport" -> androidx.media3.exoplayer.audio.AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
                else -> null
            }
        } as androidx.media3.exoplayer.audio.AudioSink
        val sink = BitstreamFilterSink(everything, bitstreamAllowed(AdvancedPlayback(serverConverts = setOf("dts"))))
        fun format(mime: String) = androidx.media3.common.Format.Builder().setSampleMimeType(mime).setChannelCount(6).setSampleRate(48_000).build()
        assertTrue(!sink.supportsFormat(format(androidx.media3.common.MimeTypes.AUDIO_DTS)))
        assertTrue(!sink.supportsFormat(format(androidx.media3.common.MimeTypes.AUDIO_DTS_HD)))
        assertEquals(androidx.media3.exoplayer.audio.AudioSink.SINK_FORMAT_UNSUPPORTED, sink.getFormatSupport(format(androidx.media3.common.MimeTypes.AUDIO_DTS)))
        assertTrue(sink.supportsFormat(format(androidx.media3.common.MimeTypes.AUDIO_AC3)))
        assertTrue(sink.supportsFormat(format(androidx.media3.common.MimeTypes.AUDIO_E_AC3_JOC)))
        assertTrue("decoded sound always passes", sink.supportsFormat(format(androidx.media3.common.MimeTypes.AUDIO_RAW)))
    }

    @Test
    fun `stereo and night mode send no bitstream at all`() {
        assertEquals(emptySet<Int>(), bitstreamAllowed(AdvancedPlayback(stereo = true)))
        assertEquals(emptySet<Int>(), bitstreamAllowed(AdvancedPlayback(nightMode = true)))
    }

    @Test
    fun `stereo and night mode decode the sound, stereo with two channels`() {
        val stereo = TestCaps.tv4k.tuned(AdvancedPlayback(stereo = true))
        assertEquals(emptySet<String>(), stereo.audioPassthrough)
        assertEquals(2, stereo.maxAudioChannels)
        assertEquals("2", DeviceProfiles.build(stereo).transcodingProfiles.single().maxAudioChannels)
        val night = TestCaps.tv4k.tuned(AdvancedPlayback(nightMode = true))
        assertEquals(emptySet<String>(), night.audioPassthrough)
        assertEquals(6, night.maxAudioChannels)
    }

    @Test
    fun `level limits only when set`() {
        fun level(caps: DeviceCapabilities, codec: String) = DeviceProfiles.build(caps).codecProfiles.first { it.codec == codec }.conditions
            .firstOrNull { it.property == ProfileConditionValue.VIDEO_LEVEL }?.value
        assertNull(level(TestCaps.tv4k, "h264"))
        val tuned = TestCaps.tv4k.tuned(AdvancedPlayback(h264Level = 41, hevcLevel = 153))
        assertEquals("41", level(tuned, "h264"))
        assertEquals("153", level(tuned, "hevc"))
        assertNull(level(tuned, "vp9"))
    }

    @Test
    fun `buffer sizes`() {
        assertTrue(FoyarrPlayer.loadControl(BufferSize.AUTO) !== FoyarrPlayer.loadControl(BufferSize.LARGE))
    }

    @Test
    fun `night mode - quiet passages louder, loud ones quieter`() {
        assertEquals(NightModeAudioProcessor.MAKE_UP, NightModeAudioProcessor.gain(0.01f), 0f)
        assertTrue(NightModeAudioProcessor.gain(0.5f) * 0.5f < 0.5f)
        val processor = NightModeAudioProcessor()
        processor.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        assertEquals(peak(processor, 0.02) > 0.02 * 2, true)
        assertTrue(peak(processor, 0.9) < 0.9 * 0.8)
    }

    @Test
    fun `night mode leaves float or bitstream sound alone`() {
        val processor = NightModeAudioProcessor()
        processor.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        assertTrue(!processor.isActive)
    }

    @Test
    fun `stereo downmix - centre in both, LFE left out, never louder than full scale`() {
        val matrix = StereoDownmix.matrix(6)
        assertEquals(matrix.getMixingCoefficient(2, 0), matrix.getMixingCoefficient(2, 1), 0f)
        assertTrue(matrix.getMixingCoefficient(2, 0) > 0f)
        assertEquals(0f, matrix.getMixingCoefficient(3, 0), 0f)
        assertEquals(0f, matrix.getMixingCoefficient(1, 0), 0f)
        for (channels in 1..StereoDownmix.MAX_CHANNELS) {
            val m = StereoDownmix.matrix(channels)
            for (output in 0..1) {
                val sum = (0 until channels).sumOf { m.getMixingCoefficient(it, output).toDouble() }
                assertTrue("$channels channels, output $output: $sum", sum <= 1.0001)
            }
        }
    }

    /** One second of a 1 kHz tone at [amplitude] (0..1) through the processor; the peak of the last half. */
    private fun peak(processor: NightModeAudioProcessor, amplitude: Double): Double {
        val frames = 48_000
        val input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        repeat(frames) { i ->
            val sample = (sin(2 * PI * 1000 * i / 48_000) * amplitude * 32767).toInt().toShort()
            input.putShort(sample)
            input.putShort(sample)
        }
        input.flip()
        processor.queueInput(input)
        val output = processor.output.order(ByteOrder.nativeOrder())
        var peak = 0.0
        var index = 0
        while (output.remaining() >= 2) {
            val value = abs(output.getShort().toDouble()) / 32768
            if (index++ > frames) peak = maxOf(peak, value)
        }
        return peak
    }
}
