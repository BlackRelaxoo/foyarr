package io.github.blackrelaxoo.foyarr.core.player.together

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** One player kept in step with its group, on a clock that is moved by hand. */
class InStepTest {
    private var now = 100_000L
    private val told = mutableListOf<String>()
    private val player = FakePlayer()
    private val inStep = InStep({ now }, object : InStep.Tell {
        override fun loading(positionMs: Long) { told += "loading $positionMs" }
        override fun ready(positionMs: Long) { told += "ready $positionMs" }
    }).also { it.player = player }

    /** A player whose time runs with [now]; seeking takes [seekTakesMs]. */
    private inner class FakePlayer : SteppedPlayer {
        override var loaded = true
        var stuck = false
        var readyAt = 0L
        var seekTakesMs = 300L
        var rate = 1f
        var ignoresSpeed = false
        val seeks = mutableListOf<Long>()
        val speeds = mutableListOf<Float>()
        var exact = 0.0
        override val ready get() = loaded && !stuck && now >= readyAt
        override var ended = false
        override var playing = false
        override var aside = false
        override val durationMs = 3_600_000L
        override val positionMs get() = exact.toLong()
        override fun play() { playing = true }
        override fun pause() { playing = false }
        override fun seekTo(positionMs: Long) {
            seeks += positionMs
            exact = positionMs.toDouble()
            readyAt = now + seekTakesMs
        }
        override fun setSpeed(speed: Float) {
            rate = speed
            speeds += speed
        }
        fun pass(ms: Long) { if (playing && ready) exact += ms * (if (ignoresSpeed) 1f else rate) }
    }

    /** Lets [ms] go by, looking as often as asked to; [each] sees every step. */
    private fun pass(ms: Long, each: () -> Unit = {}) {
        val end = now + ms
        var next = now
        while (now < end) {
            if (now >= next) next = now + inStep.step().coerceAtLeast(1)
            now += 5
            player.pass(5)
            each()
        }
    }

    private fun behind() = inStep.positionMs!! - player.positionMs

    @Test
    fun `stands where the group stands and says so once it can go on`() {
        inStep.hold(60_000, answer = true)
        pass(200)
        assertEquals(listOf(60_000L), player.seeks)
        assertEquals("not before it is loaded", emptyList<String>(), told)
        pass(1_000)
        assertEquals("once", listOf("ready 60000"), told)
        assertFalse(player.playing)
    }

    @Test
    fun `begins at the moment the server names`() {
        inStep.hold(60_000, answer = true)
        pass(1_000)
        inStep.run(now + 500, 60_000)
        pass(480)
        assertFalse("too early", player.playing)
        pass(40)
        assertTrue(player.playing)
        pass(5_000)
        assertTrue("${behind()} ms off", abs(behind()) <= InStep.OUT_OF_STEP_MS)
        assertEquals("no jump was needed", listOf(60_000L), player.seeks)
    }

    @Test
    fun `a small difference is made up by playing a touch faster`() {
        inStep.run(now, 60_000)
        player.exact = 59_700.0
        pass(300)
        assertTrue("faster", player.rate in 1.01f..1.05f)
        pass(20_000)
        assertTrue("${behind()} ms off", abs(behind()) <= InStep.OUT_OF_STEP_MS)
        assertEquals("and back to normal", 1f, player.rate)
        assertTrue("nobody sees a jump", player.seeks.isEmpty())
        assertTrue("no flutter: ${player.speeds}", player.speeds.size <= 3)
    }

    @Test
    fun `ahead of the group it plays slower`() {
        inStep.run(now, 60_000)
        player.exact = 60_300.0
        pass(500)
        assertTrue(player.rate < 1f)
        pass(20_000)
        assertTrue(abs(behind()) <= InStep.OUT_OF_STEP_MS)
    }

    @Test
    fun `far behind it jumps once, ahead of the group, and waits for it there`() {
        inStep.run(now - 30_000, 60_000)
        player.exact = 60_000.0
        pass(3_000)
        assertEquals("one jump", 1, player.seeks.size)
        assertTrue(player.playing)
        assertTrue("${behind()} ms off", abs(behind()) <= InStep.OUT_OF_STEP_MS)
        assertTrue("nobody had to wait", told.isEmpty())
    }

    @Test
    fun `sound that cannot be played faster is brought back with a jump, rarely`() {
        player.ignoresSpeed = true
        inStep.run(now, 60_000)
        player.exact = 59_500.0
        pass(60_000)
        assertEquals("one jump", 1, player.seeks.size)
        assertTrue(abs(behind()) < 100)
        assertEquals(1f, player.rate)
    }

    @Test
    fun `a short hiccup is made up, a long one makes the others wait`() {
        inStep.run(now, 60_000)
        player.exact = 60_000.0
        pass(1_000)
        player.stuck = true
        pass(1_000)
        player.stuck = false
        pass(1_000)
        assertTrue(told.isEmpty())
        pass(30_000)
        assertTrue(abs(behind()) <= InStep.OUT_OF_STEP_MS)

        player.stuck = true
        pass(2_500)
        assertEquals("told once", 1, told.size)
        assertTrue(told[0], told[0].startsWith("loading"))
        val place = told[0].substringAfter(' ')
        assertFalse(player.playing)
        player.stuck = false
        pass(1_000)
        assertEquals("ready at the same place", "ready $place", told[1])
    }

    @Test
    fun `a device too slow to catch up makes the others wait instead of jumping for ever`() {
        inStep.run(now - 30_000, 60_000)
        player.exact = 60_000.0
        player.seekTakesMs = 8_000
        pass(12_500)
        assertEquals(1, told.count { it.startsWith("loading") })
        pass(8_000)
        assertEquals(1, told.count { it.startsWith("ready") })
        assertTrue("${player.seeks}", player.seeks.size <= 2)
    }

    @Test
    fun `somebody who looks at a scene again catches up afterwards`() {
        inStep.run(now, 60_000)
        player.exact = 60_000.0
        pass(1_000)
        player.exact -= 10_000
        player.aside = true
        pass(10_000)
        assertTrue("left alone meanwhile", player.seeks.isEmpty())
        assertTrue(player.playing)
        player.aside = false
        pass(3_000)
        assertEquals(1, player.seeks.size)
        assertTrue(abs(behind()) <= InStep.OUT_OF_STEP_MS)
        assertTrue("nobody had to wait", told.isEmpty())
    }

    @Test
    fun `a pause stops it at the same picture, and playing goes on from there`() {
        inStep.run(now, 60_000)
        player.exact = 60_000.0
        pass(5_000)
        inStep.hold(64_700, answer = false)
        pass(1_000)
        assertFalse(player.playing)
        assertEquals(64_700L, player.positionMs)
        assertTrue("nobody asked", told.isEmpty())
        inStep.run(now + 500, 64_700)
        pass(2_000)
        assertTrue(player.playing)
        assertTrue(abs(behind()) <= InStep.OUT_OF_STEP_MS)
    }

    @Test
    fun `the goal waits for a player that is still being opened`() {
        inStep.player = null
        player.loaded = false
        inStep.hold(60_000, answer = true)
        pass(500)
        inStep.player = player
        pass(500)
        assertTrue(told.isEmpty())
        player.loaded = true
        pass(1_000)
        assertEquals(listOf("ready 60000"), told)
    }

    @Test
    fun `after the end nothing pulls it back`() {
        inStep.run(now - 3_600_000, 60_000)
        player.ended = true
        pass(5_000)
        assertTrue(player.seeks.isEmpty())
        assertTrue(told.isEmpty())
    }
}
