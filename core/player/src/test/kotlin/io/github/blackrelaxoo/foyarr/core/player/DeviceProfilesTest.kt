package io.github.blackrelaxoo.foyarr.core.player

import org.jellyfin.sdk.model.api.CodecType
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.ProfileConditionValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfilesTest {

    @Test
    fun `direct play lists only codecs the device decodes`() {
        val profile = DeviceProfiles.build(TestCaps.oldBox)
        val codecs = profile.directPlayProfiles.flatMap { it.videoCodec.orEmpty().split(',') }.toSet()
        assertEquals(setOf("h264"), codecs)
        assertTrue(profile.directPlayProfiles.all { it.audioCodec == "aac,mp3" })
    }

    @Test
    fun `passthrough formats count as playable audio`() {
        val profile = DeviceProfiles.build(TestCaps.tv4k)
        val audio = profile.directPlayProfiles.first().audioCodec.orEmpty().split(',').toSet()
        assertTrue(audio.containsAll(listOf("ac3", "eac3", "aac")))
        assertEquals("ac3,aac,mp3,eac3", profile.transcodingProfiles.single().audioCodec)
        assertEquals("6", profile.transcodingProfiles.single().maxAudioChannels)
    }

    @Test
    fun `transcoding is HLS, H264 first, HEVC copy only when it decodes`() {
        val tv = DeviceProfiles.build(TestCaps.tv4k).transcodingProfiles.single()
        assertEquals(MediaStreamProtocol.HLS, tv.protocol)
        assertEquals("h264,hevc", tv.videoCodec)
        assertEquals("h264", DeviceProfiles.build(TestCaps.oldBox).transcodingProfiles.single().videoCodec)
    }

    @Test
    fun `codec limits follow decoder size, bit depth and the display's HDR`() {
        val profile = DeviceProfiles.build(TestCaps.tv4k)
        fun value(codec: String, property: ProfileConditionValue) =
            profile.codecProfiles.first { it.codec == codec }.conditions.first { it.property == property }.value
        assertEquals("3840", value("hevc", ProfileConditionValue.WIDTH))
        assertEquals("10", value("hevc", ProfileConditionValue.VIDEO_BIT_DEPTH))
        val hevcRanges = value("hevc", ProfileConditionValue.VIDEO_RANGE_TYPE)!!.split('|')
        assertTrue(hevcRanges.containsAll(listOf("SDR", "HDR10", "HLG", "DOVIWithHDR10")))
        assertFalse("no Dolby Vision display", "DOVI" in hevcRanges)
        assertFalse("no HDR10+ display", "HDR10Plus" in hevcRanges)
        assertEquals("SDR", value("h264", ProfileConditionValue.VIDEO_RANGE_TYPE))

        val sdrOnly = DeviceProfiles.build(TestCaps.hd).codecProfiles.first { it.codec == "hevc" }
            .conditions.first { it.property == ProfileConditionValue.VIDEO_RANGE_TYPE }.value!!.split('|')
        assertEquals(listOf("SDR", "DOVIWithSDR"), sdrOnly)
    }

    @Test
    fun `no sound - only stereo AAC or MP3 plays as it is, the server converts the rest to stereo`() {
        val caps = TestCaps.tv4k.soundFromServer()
        assertEquals(emptySet<String>(), caps.audioPassthrough)
        val profile = DeviceProfiles.build(caps)
        assertTrue(profile.directPlayProfiles.all { it.audioCodec == "aac,mp3" })
        val transcoding = profile.transcodingProfiles.single()
        assertEquals("aac,mp3", transcoding.audioCodec)
        assertEquals("2", transcoding.maxAudioChannels)
        val channels = profile.codecProfiles.single { it.type == CodecType.VIDEO_AUDIO }.conditions.single()
        assertEquals(ProfileConditionValue.AUDIO_CHANNELS, channels.property)
        assertEquals("2", channels.value)
        assertTrue(caps.summary().endsWith("sound from server"))
        // Without it, no audio condition: the device mixes 5.1 down itself.
        assertTrue(DeviceProfiles.build(TestCaps.tv4k).codecProfiles.none { it.type == CodecType.VIDEO_AUDIO })
    }

    @Test
    fun `summary names codecs and HDR but nothing personal`() {
        val summary = TestCaps.tv4k.summary()
        assertTrue(summary, summary.startsWith("h264 3840x2160 8-bit, hevc 3840x2160 10-bit"))
        assertTrue(summary, summary.contains("HDR: HDR10, HLG"))
        assertTrue(summary, summary.contains("passthrough: ac3,eac3"))
    }
}
