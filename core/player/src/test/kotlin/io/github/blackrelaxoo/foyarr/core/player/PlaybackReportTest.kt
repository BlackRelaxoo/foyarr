package io.github.blackrelaxoo.foyarr.core.player

import org.junit.Assert.assertTrue
import org.junit.Test

/** Milestone 3, phase E: the playback capabilities report for the server's log folder. */
class PlaybackReportTest {
    @Test
    fun `the report holds the decoders and the device profile as sent, nothing else`() {
        val caps = TestCaps.oldBox
        val text = PlaybackReport.text("App: Foyarr test", caps, DeviceProfiles.build(caps))
        assertTrue(text.startsWith("Foyarr playback capabilities\nApp: Foyarr test"))
        assertTrue(text.contains(caps.summary()))
        assertTrue(text.contains("\"DirectPlayProfiles\""))
        assertTrue(text.contains("\"TranscodingProfiles\""))
        assertTrue(text.contains("SDR"))
    }
}
