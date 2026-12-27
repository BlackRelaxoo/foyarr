package io.github.blackrelaxoo.foyarr.player

import io.github.blackrelaxoo.foyarr.core.data.settings.LearnedIntro
import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind
import io.github.blackrelaxoo.foyarr.core.data.settings.SkipMode
import io.github.blackrelaxoo.foyarr.core.player.Segment

/**
 * The rules around the picture, checked four times a second and free of Android so they can be
 * tested: skipping segments (ask, skip automatically or never, per kind), the next-episode card
 * during the credits with its countdown, and when to ask "Are you still watching?".
 */
class PlayerRules(private val skipMode: (SegmentKind) -> SkipMode, private val countdownLengthMs: () -> Long = { NEXT_COUNTDOWN_MS }) {
    sealed interface Action {
        /** Skip automatically: jump to [positionMs] and say that [kind] was skipped. */
        data class SeekTo(val positionMs: Long, val kind: SegmentKind) : Action

        /** The countdown ran out, or the credits are skipped automatically: next episode. */
        data object PlayNext : Action
    }

    /** What to show now, and what to do. */
    data class View(val askSkip: Segment?, val nextVisible: Boolean, val secondsLeft: Int, val action: Action?, /** The credits run (W20). */ val credits: Boolean = false, /** What is left of the countdown, 1 to 0. */ val left: Float = 1f)

    /** Back on the card: the credits run on, no card again for this episode. */
    var nextCancelled = false

    /** Back on the credits card (W20): it stays away for this title. */
    var creditsHidden = false

    private var countdownMs = countdownLengthMs()
    private val autoSkipped = mutableSetOf<Segment>()

    /**
     * [suggestion]: next is a suggestion after a film (W21). It only comes at the very end, so
     * scenes after the credits are never cut off.
     */
    fun tick(positionMs: Long, durationMs: Long, playing: Boolean, segments: List<Segment>, hasNext: Boolean, elapsedMs: Long, suggestion: Boolean = false): View {
        val length = if (suggestion) suggestionLengthMs() else countdownLengthMs()
        val segment = segments.firstOrNull { positionMs in it }
        var action: Action? = null
        fun mode(segment: Segment) = skipMode(segment.kind).let { if (segment.learned && it == SkipMode.AUTO) SkipMode.ASK else it }
        if (segment != null && mode(segment) == SkipMode.AUTO && segment !in autoSkipped) {
            autoSkipped += segment
            action = if (segment.kind == SegmentKind.OUTRO && hasNext && !nextCancelled && !suggestion) Action.PlayNext else Action.SeekTo(skipTo(segment, positionMs, durationMs, suggestion && hasNext && !nextCancelled), segment.kind)
        }
        // The card shows during the credits: from the credits segment, else 30 seconds before the end.
        val creditsFrom = segments.firstOrNull { it.kind == SegmentKind.OUTRO }?.startMs ?: (durationMs - NEXT_BEFORE_END_MS)
        val trigger = if (suggestion) durationMs - length else creditsFrom
        val credits = !creditsHidden && durationMs > MIN_DURATION_FOR_NEXT && positionMs >= creditsFrom
        var nextVisible = hasNext && !nextCancelled && durationMs > MIN_DURATION_FOR_NEXT && positionMs >= trigger
        if (!nextVisible) {
            countdownMs = length
        } else if (playing && action == null) {
            countdownMs -= elapsedMs
            if (countdownMs <= 0) {
                countdownMs = 0
                nextVisible = false
                action = Action.PlayNext
            }
        }
        val ask = segment?.takeIf { mode(it) == SkipMode.ASK && !(it.kind == SegmentKind.OUTRO && nextVisible) }
        return View(ask, nextVisible, ((countdownMs + 999) / 1000).toInt(), action, credits, if (length > 0) (countdownMs.toFloat() / length).coerceIn(0f, 1f) else 0f)
    }

    private fun suggestionLengthMs() = maxOf(countdownLengthMs(), SUGGESTION_COUNTDOWN_MS)

    /**
     * Where skipping [segment] leads: to its end, where a scene may follow. Credits that run to the
     * end of a film with a [suggestion] stop where its card begins; otherwise the film would be
     * over at once and the next one start unannounced.
     */
    fun skipTo(segment: Segment, positionMs: Long, durationMs: Long, suggestion: Boolean): Long =
        if (segment.kind == SegmentKind.OUTRO && suggestion && durationMs > MIN_DURATION_FOR_NEXT) {
            minOf(segment.endMs, maxOf(positionMs, durationMs - suggestionLengthMs()))
        } else {
            segment.endMs
        }

    /** Starts the countdown over, after "still watching" was answered. */
    fun resetCountdown() {
        countdownMs = countdownLengthMs()
    }

    companion object {
        const val NEXT_COUNTDOWN_MS = 10_000L
        const val NEXT_BEFORE_END_MS = 30_000L
        const val SUGGESTION_COUNTDOWN_MS = 20_000L
        const val MIN_DURATION_FOR_NEXT = 180_000L

        /** Episodes in a row without any key press before asking "Are you still watching?". */
        const val STILL_WATCHING_AFTER = 3

        /**
         * An episode starts the next one on its own. Returns the new count of such episodes in a
         * row, or null when it is time to ask whether someone is still watching.
         */
        fun idleAfterAutoAdvance(keyPressed: Boolean, idleSoFar: Int): Int? {
            val idle = if (keyPressed) 0 else idleSoFar + 1
            return if (idle >= STILL_WATCHING_AFTER) null else idle
        }
    }
}

/**
 * The sleep timer (IDEAS W5): after this episode, or after a number of minutes. During the last
 * minute the sound gets quieter and the picture darker; then playback stops.
 */
data class SleepTimer(val afterEpisode: Boolean = false, val untilMs: Long? = null) {
    /** 1 while far from the end, falling to 0 at the end. */
    fun level(nowMs: Long, positionMs: Long, durationMs: Long): Float {
        val left = when {
            untilMs != null -> untilMs - nowMs
            afterEpisode && durationMs > 0 -> durationMs - positionMs
            else -> return 1f
        }
        return (left.toFloat() / FADE_MS).coerceIn(0f, 1f)
    }

    /** Time is up (minutes only; "after this episode" ends with the episode). */
    fun due(nowMs: Long): Boolean = untilMs != null && nowMs >= untilMs

    /** Minutes left, rounded up; null for "after this episode". */
    fun minutesLeft(nowMs: Long): Int? = untilMs?.let { ((it - nowMs).coerceAtLeast(0) + MINUTE_MS - 1) / MINUTE_MS }?.toInt()

    companion object {
        val MINUTES = listOf(30, 60, 90)
        const val FADE_MS = 60_000L
        const val MINUTE_MS = 60_000L

        fun minutes(minutes: Int, nowMs: Long) = SleepTimer(untilMs = nowMs + minutes * MINUTE_MS)
    }
}

/**
 * Learns where a series' intro is without a server plugin (IDEAS W6): the person jumps forward
 * near the start of an episode (one or several presses in a row); when they stop, from where to
 * where is the intro. A server's own intro segment always wins.
 */
class IntroLearner {
    private var from: Long? = null
    private var to: Long? = null
    private var lastSeekAt = 0L
    private var reported = false

    fun seeked(fromMs: Long, toMs: Long, nowMs: Long) {
        if (reported) return
        val continuing = from != null && nowMs - lastSeekAt < SETTLE_MS
        when {
            toMs > fromMs && (continuing || fromMs < LATEST_START_MS) -> {
                if (!continuing) from = fromMs
                to = toMs
                lastSeekAt = nowMs
            }
            else -> {
                from = null
                to = null
            }
        }
    }

    /** Once the jumping stopped: the intro's start and end, if they look like one. Reported once. */
    fun learned(nowMs: Long): Pair<Long, Long>? {
        val start = from ?: return null
        val end = to ?: return null
        if (reported || nowMs - lastSeekAt < SETTLE_MS) return null
        from = null
        to = null
        if (end - start !in MIN_LENGTH_MS..MAX_LENGTH_MS) return null
        reported = true
        return start to end
    }

    companion object {
        const val SETTLE_MS = 8_000L
        const val LATEST_START_MS = 10 * 60_000L
        const val MIN_LENGTH_MS = 15_000L
        const val MAX_LENGTH_MS = 3 * 60_000L
    }
}

/** The server's segments, plus the series' learned intro when the server knows no intro. */
fun withLearnedIntro(segments: List<Segment>, learned: LearnedIntro?): List<Segment> =
    if (learned == null || segments.any { it.kind == SegmentKind.INTRO }) {
        segments
    } else {
        (segments + Segment(SegmentKind.INTRO, learned.startMs, learned.endMs, learned = true)).sortedBy { it.startMs }
    }
