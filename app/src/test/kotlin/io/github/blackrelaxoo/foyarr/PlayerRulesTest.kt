package io.github.blackrelaxoo.foyarr

import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind
import io.github.blackrelaxoo.foyarr.core.data.settings.SkipMode
import io.github.blackrelaxoo.foyarr.core.player.Segment
import io.github.blackrelaxoo.foyarr.core.data.settings.LearnedIntro
import io.github.blackrelaxoo.foyarr.player.IntroLearner
import io.github.blackrelaxoo.foyarr.player.PlayerRules
import io.github.blackrelaxoo.foyarr.player.SleepTimer
import io.github.blackrelaxoo.foyarr.player.withLearnedIntro
import io.github.blackrelaxoo.foyarr.player.PlayerRules.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Skipping, the next-episode countdown and "still watching", without a player. */
class PlayerRulesTest {
    private val intro = Segment(SegmentKind.INTRO, 60_000, 120_000)
    private val recap = Segment(SegmentKind.RECAP, 0, 30_000)
    private val outro = Segment(SegmentKind.OUTRO, 2_700_000, 2_940_000)
    private val duration = 2_940_000L
    private val modes = mutableMapOf<SegmentKind, SkipMode>()
    private val rules = PlayerRules(skipMode = { modes[it] ?: SkipMode.ASK })

    private fun tick(position: Long, playing: Boolean = true, hasNext: Boolean = true, segments: List<Segment> = listOf(recap, intro, outro), elapsed: Long = 250) =
        rules.tick(position, duration, playing, segments, hasNext, elapsed)

    @Test
    fun `ask - the button shows only while the segment lasts`() {
        assertNull(tick(50_000).askSkip)
        assertEquals(intro, tick(60_000).askSkip)
        assertEquals(intro, tick(119_000).askSkip)
        assertNull(tick(120_000).askSkip)
        assertEquals(recap, tick(10_000).askSkip)
    }

    @Test
    fun `skip automatically - once per segment, so seeking back into it is allowed`() {
        modes[SegmentKind.INTRO] = SkipMode.AUTO
        assertEquals(Action.SeekTo(120_000, SegmentKind.INTRO), tick(61_000).action)
        assertNull(tick(62_000).action)
        assertNull(tick(62_000).askSkip)
    }

    @Test
    fun `never - no button, no skipping`() {
        modes[SegmentKind.INTRO] = SkipMode.NEVER
        val view = tick(61_000)
        assertNull(view.askSkip)
        assertNull(view.action)
    }

    @Test
    fun `next episode - the card shows with the credits and counts down 10 seconds while playing`() {
        assertFalse(tick(2_699_000).nextVisible)
        val first = tick(2_700_000)
        assertTrue(first.nextVisible)
        // The credits' own skip button gives way to the card.
        assertNull(first.askSkip)
        assertEquals(10, first.secondsLeft)
        assertEquals(1f, first.left, 0.05f)
        repeat(20) { tick(2_705_000, elapsed = 250) }
        assertEquals(5, tick(2_706_000, elapsed = 0).secondsLeft)
        // Half of the ring is left.
        assertEquals(0.5f, tick(2_706_000, elapsed = 0).left, 0.05f)
        // Paused: the countdown waits.
        assertEquals(5, tick(2_706_000, playing = false, elapsed = 3_000).secondsLeft)
        var last = tick(2_707_000, elapsed = 4_000)
        assertNull(last.action)
        last = tick(2_708_000, elapsed = 1_000)
        assertEquals(Action.PlayNext, last.action)
    }

    @Test
    fun `next episode - without a credits segment the card comes 30 seconds before the end`() {
        assertFalse(tick(2_905_000, segments = emptyList()).nextVisible)
        assertTrue(tick(2_910_000, segments = emptyList()).nextVisible)
    }

    @Test
    fun `next episode - cancelled, the credits run on and no card comes back`() {
        assertTrue(tick(2_700_000).nextVisible)
        rules.nextCancelled = true
        val view = tick(2_800_000, elapsed = 20_000)
        assertFalse(view.nextVisible)
        assertNull(view.action)
        assertEquals(outro, view.askSkip)
    }

    @Test
    fun `next episode - none at the end of the series, credits are skippable instead`() {
        val view = tick(2_750_000, hasNext = false)
        assertFalse(view.nextVisible)
        assertEquals(outro, view.askSkip)
        modes[SegmentKind.OUTRO] = SkipMode.AUTO
        assertEquals(Action.SeekTo(2_940_000, SegmentKind.OUTRO), tick(2_751_000, hasNext = false).action)
    }

    @Test
    fun `credits skipped automatically start the next episode at once`() {
        modes[SegmentKind.OUTRO] = SkipMode.AUTO
        assertEquals(Action.PlayNext, tick(2_701_000).action)
    }

    @Test
    fun `still watching - asked after three episodes in a row without a key press`() {
        assertEquals(1, PlayerRules.idleAfterAutoAdvance(keyPressed = false, idleSoFar = 0))
        assertEquals(2, PlayerRules.idleAfterAutoAdvance(keyPressed = false, idleSoFar = 1))
        assertNull(PlayerRules.idleAfterAutoAdvance(keyPressed = false, idleSoFar = 2))
        assertEquals(0, PlayerRules.idleAfterAutoAdvance(keyPressed = true, idleSoFar = 2))
    }

    @Test
    fun `sleep timer - full sound until the last minute, then quieter, then due`() {
        val timer = SleepTimer.minutes(30, nowMs = 0)
        assertEquals(1f, timer.level(0, 0, duration), 0f)
        assertEquals(1f, timer.level(29 * 60_000L, 0, duration), 0f)
        assertEquals(0.5f, timer.level(29 * 60_000L + 30_000, 0, duration), 0.001f)
        assertFalse(timer.due(30 * 60_000L - 1))
        assertTrue(timer.due(30 * 60_000L))
        assertEquals(30, timer.minutesLeft(0))
        assertEquals(1, timer.minutesLeft(29 * 60_000L + 59_000))
    }

    @Test
    fun `sleep timer after this episode - fades with the episode's last minute and is never due by the clock`() {
        val timer = SleepTimer(afterEpisode = true)
        assertEquals(1f, timer.level(0, duration - 120_000, duration), 0f)
        assertEquals(0.5f, timer.level(0, duration - 30_000, duration), 0.001f)
        assertFalse(timer.due(Long.MAX_VALUE))
        assertNull(timer.minutesLeft(0))
    }

    @Test
    fun `intro learning - several jumps in a row near the start make one intro, reported once`() {
        val learner = IntroLearner()
        learner.seeked(60_000, 70_000, nowMs = 0)
        learner.seeked(70_000, 80_000, nowMs = 1_000)
        learner.seeked(80_000, 150_000, nowMs = 2_000)
        assertNull("not while still jumping", learner.learned(5_000))
        assertEquals(60_000L to 150_000L, learner.learned(2_000 + IntroLearner.SETTLE_MS))
        learner.seeked(60_000, 150_000, nowMs = 100_000)
        assertNull(learner.learned(200_000))
    }

    @Test
    fun `intro learning - late, backward, too short or too long jumps teach nothing`() {
        val late = IntroLearner().apply { seeked(20 * 60_000L, 21 * 60_000L, 0) }
        assertNull(late.learned(60_000))
        val back = IntroLearner().apply { seeked(60_000, 90_000, 0); seeked(90_000, 30_000, 1_000) }
        assertNull(back.learned(60_000))
        val short = IntroLearner().apply { seeked(60_000, 70_000, 0) }
        assertNull(short.learned(60_000))
        val long = IntroLearner().apply { seeked(60_000, 60_000 + 5 * 60_000L, 0) }
        assertNull(long.learned(60_000))
    }

    @Test
    fun `a learned intro is added only without the server's, and only offered, never skipped alone`() {
        val learned = LearnedIntro(30_000, 90_000)
        assertEquals(listOf(intro), withLearnedIntro(listOf(intro), learned))
        val segments = withLearnedIntro(listOf(outro), learned)
        assertEquals(Segment(SegmentKind.INTRO, 30_000, 90_000, learned = true), segments.first())
        modes[SegmentKind.INTRO] = SkipMode.AUTO
        val view = tick(40_000, segments = segments)
        assertNull(view.action)
        assertEquals(segments.first(), view.askSkip)
    }

    @Test
    fun `a suggestion after a film only comes in the last seconds, so scenes after the credits are never cut`() {
        fun film(position: Long) = rules.tick(position, duration, true, listOf(outro), hasNext = true, elapsedMs = 250, suggestion = true)
        assertFalse(film(2_701_000).nextVisible)
        assertTrue(film(2_701_000).credits)
        assertFalse(film(duration - 21_000).nextVisible)
        assertTrue(film(duration - 19_900).nextVisible)
    }

    /**
     * After a film, with and without a credits segment, with and without a suggestion: when the
     * credits card and the suggestion's card come, and that nothing starts without its countdown.
     */
    @Test
    fun `after a film - credits segment or not, suggestion or not`() {
        for (segments in listOf(listOf(outro), emptyList())) for (suggestion in listOf(true, false)) {
            val rules = PlayerRules(skipMode = { SkipMode.ASK })
            val from = segments.firstOrNull()?.startMs ?: (duration - 30_000)
            var creditsAt: Long? = null
            var cardAt: Long? = null
            var playedAt: Long? = null
            for (position in 2_600_000L..duration step 250) {
                val view = rules.tick(position, duration, true, segments, hasNext = suggestion, elapsedMs = 250, suggestion = suggestion)
                if (view.credits && creditsAt == null) creditsAt = position
                if (view.nextVisible && cardAt == null) cardAt = position
                if (view.action == Action.PlayNext && playedAt == null) playedAt = position
            }
            val case = "segment ${segments.isNotEmpty()}, suggestion $suggestion"
            assertEquals(case, from, creditsAt)
            assertEquals(case, if (suggestion) duration - 20_000 else null, cardAt)
            // The countdown ends with the film.
            assertEquals(case, if (suggestion) duration - 250 else null, playedAt)
        }
    }

    @Test
    fun `a film's credits that run to its end - skipping leads to the suggestion, not past it`() {
        modes[SegmentKind.OUTRO] = SkipMode.AUTO
        fun skipped(segment: Segment, suggestion: Boolean) = PlayerRules(skipMode = { SkipMode.AUTO })
            .tick(segment.startMs + 1_000, duration, true, listOf(segment), hasNext = suggestion, elapsedMs = 250, suggestion = suggestion).action
        assertEquals(Action.SeekTo(duration - 20_000, SegmentKind.OUTRO), skipped(outro, suggestion = true))
        // Without one the film is simply over.
        assertEquals(Action.SeekTo(outro.endMs, SegmentKind.OUTRO), skipped(outro, suggestion = false))
        // A scene after the credits: to that.
        val early = outro.copy(endMs = duration - 90_000)
        assertEquals(Action.SeekTo(early.endMs, SegmentKind.OUTRO), skipped(early, suggestion = true))
        // Never backwards.
        assertEquals(duration - 5_000, rules.skipTo(outro, duration - 5_000, duration, suggestion = true))
        // The person said no to the suggestion: to the end.
        rules.nextCancelled = true
        assertEquals(outro.endMs, (rules.tick(outro.startMs + 1_000, duration, true, listOf(outro), hasNext = true, elapsedMs = 250, suggestion = true).action as Action.SeekTo).positionMs)
    }

    @Test
    fun `credits card - from the start of the credits until it is hidden`() {
        assertFalse(tick(2_600_000).credits)
        assertTrue(tick(2_701_000).credits)
        rules.creditsHidden = true
        assertFalse(tick(2_702_000).credits)
    }
}
