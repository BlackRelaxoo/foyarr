package io.github.blackrelaxoo.foyarr.core.data.library

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackFactsTest {
    @Test
    fun `formats have the names on the box, not the codec's`() {
        assertEquals("Dolby Digital", TrackFacts.formatName("ac3"))
        assertEquals("Dolby Digital Plus Atmos", TrackFacts.formatName("eac3", atmos = true))
        assertEquals("Dolby TrueHD Atmos", TrackFacts.formatName("truehd", atmos = true))
        assertEquals("DTS-HD MA", TrackFacts.formatName("dts", "DTS-HD MA"))
        assertEquals("DTS:X", TrackFacts.formatName("dts", "DTS-HD MA + DTS:X"))
        assertEquals("DTS", TrackFacts.formatName("dts", "DTS"))
        assertEquals("AAC", TrackFacts.formatName("aac", "LC"))
        assertEquals("PCM", TrackFacts.formatName("pcm_s16le"))
        assertEquals("PGS", TrackFacts.formatName("PGSSUB"))
        assertEquals("SRT", TrackFacts.formatName("subrip"))
    }

    @Test
    fun `languages in every ISO form, in the person's language`() {
        listOf("ger", "deu", "de", "de-AT").forEach {
            assertEquals("Deutsch", TrackFacts(language = it).languageName(Locale.GERMAN))
            assertEquals("German", TrackFacts(language = it).languageName(Locale.ENGLISH))
        }
        assertNull(TrackFacts(language = "und").languageName(Locale.ENGLISH))
        assertNull(TrackFacts(language = null).languageName(Locale.ENGLISH))
    }

    @Test
    fun `layouts - surround as numbers, mono and stereo in words elsewhere`() {
        assertEquals("5.1", TrackFacts(channels = 6).layout)
        assertEquals("7.1", TrackFacts(channels = 8).layout)
        assertNull(TrackFacts(channels = 2).layout)
    }
}
