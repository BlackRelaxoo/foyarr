package io.github.blackrelaxoo.foyarr.core.player

import android.os.SystemClock

/**
 * Notices away from home that the connection no longer carries the stream, before playback has to
 * stop (IDEAS W7). Only from what the player has: when a second of loading brings less than a
 * second of film and little is left in the buffer, the quality goes down to what the connection
 * carries. After two quiet minutes it goes up again, once; if that was too much, it stays down.
 */
class QualityGuard {
    /** The player now: where it is, how far it has loaded, and whether it is loading. */
    data class Sample(val atMs: Long, val positionMs: Long, val bufferedPositionMs: Long, val loading: Boolean, val playing: Boolean, val speed: Float = 1f)

    /** A new limit in bits per second; null for none. */
    data class Limit(val bitsPerSecond: Int?)

    private val samples = ArrayDeque<Sample>()

    /** Film loaded per second of loading, as last measured. */
    private var lastRate: Float? = null
    private var changedAt: Long? = null
    private var lowered = false
    private var raised = false
    private var mayRaise = true

    /** After a seek or a new stream: what was measured before says nothing any more. */
    fun reset() = samples.clear()

    /**
     * Whether to change the quality now. [bitrate] is what the stream needs, [usual] the limit
     * from the settings, [source] the file's own bitrate.
     */
    fun next(sample: Sample, bitrate: Int, usual: Int?, source: Int?): Limit? {
        // Loading pauses while the buffer is full; only the time it really loads counts.
        if (!sample.loading) samples.clear() else samples.addLast(sample)
        while (samples.size > 1 && sample.atMs - samples.first().atMs > WINDOW_MS) samples.removeFirst()
        val span = if (samples.isEmpty()) 0 else sample.atMs - samples.first().atMs
        if (span >= SHORT_MS) lastRate = (sample.bufferedPositionMs - samples.first().bufferedPositionMs).coerceAtLeast(0).toFloat() / span
        if (!sample.playing) return null

        val rate = lastRate ?: return null
        val left = sample.bufferedPositionMs - sample.positionMs
        val tight = left < LITTLE_LEFT_MS && rate < sample.speed && span >= if (left < ALMOST_EMPTY_MS) SHORT_MS else LONG_MS
        if (tight) {
            val carries = (bitrate * rate / sample.speed * SLACK).toInt()
            val lower = STEPS.firstOrNull { it <= carries && it < bitrate } ?: STEPS.last().takeIf { it < bitrate } ?: return null
            if (raised) mayRaise = false
            lowered = true
            return changed(sample, lower)
        }

        val quiet = changedAt?.let { sample.atMs - it >= QUIET_MS } == true
        if (!lowered || !mayRaise || !quiet || left < PLENTY_MS) return null
        // Nothing above the settings' limit, and no limit once that is above what the file needs.
        val carries = (bitrate * rate / sample.speed * RAISE_SLACK).toInt()
        val top = listOfNotNull(usual, source).minOrNull() ?: Int.MAX_VALUE
        val higher = if (carries >= top) usual else STEPS.firstOrNull { it <= carries }?.takeIf { it > bitrate } ?: return null
        raised = true
        return changed(sample, higher)
    }

    private fun changed(sample: Sample, limit: Int?): Limit {
        changedAt = sample.atMs
        lastRate = null
        samples.clear()
        return Limit(limit)
    }

    companion object {
        const val EVERY_MS = 1_000L
        val STEPS = listOf(20_000_000, 15_000_000, 10_000_000, 8_000_000, 6_000_000, 4_000_000, 3_000_000, 2_000_000, 1_000_000)
        private const val WINDOW_MS = 10_000L
        private const val SHORT_MS = 3_000L
        private const val LONG_MS = 6_000L
        private const val LITTLE_LEFT_MS = 15_000L
        private const val ALMOST_EMPTY_MS = 5_000L
        private const val PLENTY_MS = 25_000L
        private const val QUIET_MS = 120_000L

        /** Some of the connection stays free, so the buffer fills again. */
        private const val SLACK = 0.8f
        private const val RAISE_SLACK = 0.6f
    }
}

/** What [QualityGuard] chose last, for the next title in the same evening. */
class AwayQuality(private val clock: () -> Long = SystemClock::elapsedRealtime) {
    @Volatile private var chosen: Pair<Int, Long>? = null

    fun set(bitsPerSecond: Int?) {
        chosen = bitsPerSecond?.let { it to clock() }
    }

    /** Forgotten after a while: the connection may be a different one by then. */
    fun now(): Int? = chosen?.takeIf { clock() - it.second < KEEP_MS }?.first

    private companion object {
        const val KEEP_MS = 60 * 60 * 1000L
    }
}
