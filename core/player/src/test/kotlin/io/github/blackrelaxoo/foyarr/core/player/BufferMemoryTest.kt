package io.github.blackrelaxoo.foyarr.core.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.FixedTrackSelection
import androidx.media3.exoplayer.upstream.Allocation
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.settings.BufferSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** The video buffer on boxes that give an app little memory. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@ConscryptMode(ConscryptMode.Mode.OFF) // shares the process with tests that use the fake proxy
@androidx.annotation.OptIn(UnstableApi::class)
class BufferMemoryTest {
    private val mb = 1024L * 1024

    @Test
    fun `the film gets what pictures and the app leave`() {
        assertEquals(32 * mb, FoyarrPlayer.bufferLimit(128 * mb).toLong())
        assertEquals(80 * mb, FoyarrPlayer.bufferLimit(192 * mb).toLong())
        assertEquals(128 * mb, FoyarrPlayer.bufferLimit(256 * mb).toLong())
        assertEquals("enough to play, whatever the box", 24 * mb, FoyarrPlayer.bufferLimit(64 * mb).toLong())
        assertTrue(FoyarrPlayer.bufferLimit(Long.MAX_VALUE) > 0)
    }

    @Test
    fun `loading stops before a small box runs out of memory, in every setting`() {
        BufferSize.entries.forEach { size ->
            assertEquals("$size", 32L, loadedMegabytes(FoyarrPlayer.loadControl(size, memory = 128 * mb)))
        }
    }

    @Test
    fun `with enough memory the settings mean what they say`() {
        val plenty = 512 * mb
        assertEquals("Media3's own size", 137L, loadedMegabytes(DefaultLoadControl()))
        assertEquals(137L, loadedMegabytes(FoyarrPlayer.loadControl(BufferSize.AUTO, plenty)))
        assertEquals(100L, loadedMegabytes(FoyarrPlayer.loadControl(BufferSize.LARGE, plenty)))
        assertEquals(250L, loadedMegabytes(FoyarrPlayer.loadControl(BufferSize.VERY_LARGE, plenty)))
    }

    /** Fills the buffer as a film with an endless bitrate would, until the player stops loading. */
    private fun loadedMegabytes(control: DefaultLoadControl): Long {
        val player = PlayerId("test")
        val allocations = mutableListOf<Allocation>()
        control.onPrepared(player)
        val film = SinglePeriodTimeline(7_200_000_000, true, false, false, null, MediaItem.fromUri("https://example.com/film"))
        val parameters = LoadControl.Parameters(player, film, MediaPeriodId(film.getUidOfPeriod(0)), 0, 1_000_000, 1f, true, false, C.TIME_UNSET, C.TIME_UNSET)
        val tracks = listOf(MimeTypes.VIDEO_H265, MimeTypes.AUDIO_E_AC3).map { TrackGroup(Format.Builder().setSampleMimeType(it).build()) }
        control.onTracksSelected(parameters, TrackGroupArray(*tracks.toTypedArray()), Array(2) { FixedTrackSelection(tracks[it], 0) })
        while (control.shouldContinueLoading(parameters) && allocations.size < 8_000) allocations += control.getAllocator(player).allocate()
        val bytes = control.getAllocator(player).totalBytesAllocated.toLong()
        control.onReleased(player)
        return bytes / mb
    }
}
