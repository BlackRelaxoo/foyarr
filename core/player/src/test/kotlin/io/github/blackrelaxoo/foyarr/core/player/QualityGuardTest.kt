package io.github.blackrelaxoo.foyarr.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W7 against a simulated player: it loads what the connection carries, up to 50 s ahead. */
class QualityGuardTest {
    private val guard = QualityGuard()
    private var now = 0L
    private var position = 0.0
    private var buffered = 0.0
    private var stalledMs = 0L
    private var loading = true
    private var limit: Int? = 10_000_000
    private val source = 30_000_000
    private val changes = mutableListOf<Int?>()

    /** [seconds] of watching over a connection of [connection] bits per second. */
    private fun watch(seconds: Int, connection: Int, playing: Boolean = true) = repeat(seconds) {
        now += 1_000
        val bitrate = limit ?: source
        val ahead = buffered - position
        // As ExoPlayer: loads until 50 s are there, then waits until less than that is left.
        loading = ahead < 50_000
        if (loading) buffered += 1_000.0 * connection / bitrate
        if (playing) if (buffered - position >= 1_000) position += 1_000 else stalledMs += 1_000
        val change = guard.next(QualityGuard.Sample(now, position.toLong(), buffered.toLong(), loading, playing), bitrate, usual = 10_000_000, source = source)
        if (change != null) {
            limit = change.bitsPerSecond
            changes += limit
            // The new stream starts with an empty buffer.
            buffered = position + 2_000
        }
    }

    @Test
    fun `a connection that carries the stream changes nothing`() {
        watch(600, 12_000_000)
        assertTrue(changes.isEmpty())
    }

    @Test
    fun `a connection that gets tight lowers the quality before playback stops`() {
        watch(120, 20_000_000)
        assertEquals(0, stalledMs)
        watch(120, 6_000_000)
        assertEquals(listOf<Int?>(4_000_000), changes)
        assertEquals("nothing stopped", 0, stalledMs)
    }

    @Test
    fun `a slow start finds the right quality within seconds`() {
        watch(30, 2_500_000)
        assertEquals(2_000_000, limit)
        assertTrue("$changes", changes.size <= 2)
        watch(60, 2_500_000)
        assertTrue("stopped for $stalledMs ms", stalledMs <= 10_000)
    }

    @Test
    fun `better again after two quiet minutes, and down for good when that was too much`() {
        watch(60, 20_000_000)
        watch(100, 5_000_000)
        assertEquals(4_000_000, limit)
        watch(200, 20_000_000)
        assertEquals("back to the limit of the settings", 10_000_000, limit)
        watch(100, 5_000_000)
        val down = limit!!
        assertTrue(down < 5_000_000)
        watch(600, 20_000_000)
        assertEquals(down, limit)
    }

    @Test
    fun `nothing below the lowest step, nothing while paused`() {
        limit = 1_000_000
        watch(60, 300_000)
        assertTrue(changes.isEmpty())
        limit = 10_000_000
        watch(60, 1_000_000, playing = false)
        assertTrue(changes.isEmpty())
    }

    @Test
    fun `the next title starts with the quality found, for an hour`() {
        var time = 0L
        val away = AwayQuality { time }
        val limits = { BitrateLimits(home = null, away = 10_000_000, awayNow = away.now()) }
        assertEquals(10_000_000, limits().start(onHomeNetwork = false))
        away.set(4_000_000)
        assertEquals(4_000_000, limits().start(onHomeNetwork = false))
        assertNull("at home always original", limits().start(onHomeNetwork = true))
        time = 61 * 60 * 1000L
        assertEquals(10_000_000, limits().start(onHomeNetwork = false))
    }
}
