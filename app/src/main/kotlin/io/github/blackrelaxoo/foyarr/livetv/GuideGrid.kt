package io.github.blackrelaxoo.foyarr.livetv

import io.github.blackrelaxoo.foyarr.core.data.livetv.Program

/**
 * Where the focus is in the guide: a channel and a moment. The moment stays when going up and
 * down, so the focus follows the time and does not drift sideways. The window is what is visible.
 */
data class GuideGrid(
    val channel: Int = 0,
    val atMs: Long,
    val windowMs: Long,
    /** The half hour that is running; the guide does not go back before it. */
    val earliestMs: Long,
) {
    val endMs: Long get() = windowMs + LENGTH_MS

    fun focused(programs: List<Program>?): Program? = programs?.firstOrNull { atMs >= it.startMs && atMs < it.endMs }

    /** Null at the edge of the grid: the press belongs to what is outside. */
    fun up(): GuideGrid? = if (channel > 0) copy(channel = channel - 1) else null
    fun down(channels: Int): GuideGrid = copy(channel = (channel + 1).coerceAtMost(channels - 1).coerceAtLeast(0))
    fun page(by: Int, channels: Int): GuideGrid = copy(channel = (channel + by).coerceIn(0, (channels - 1).coerceAtLeast(0)))

    fun right(programs: List<Program>?): GuideGrid {
        val focused = focused(programs)
        // Without a programme here, on to the next one or by half an hour.
        val at = focused?.endMs ?: programs?.firstOrNull { it.startMs > atMs }?.startMs?.coerceAtMost(atMs + HOUR_MS) ?: (atMs + STEP_MS)
        return copy(atMs = at).show()
    }

    fun left(programs: List<Program>?): GuideGrid? {
        val start = focused(programs)?.startMs ?: (floor(atMs))
        if (start <= earliestMs) return null
        val previous = programs?.lastOrNull { it.endMs <= start }?.takeIf { it.endMs == start }
        val at = (previous?.startMs ?: (start - STEP_MS)).coerceAtLeast(earliestMs)
        return copy(atMs = at).show()
    }

    /** Moves the window as well: Fast forward, Rewind and "Go to". */
    fun jump(toMs: Long): GuideGrid = floor(toMs).coerceAtLeast(earliestMs).let { copy(atMs = maxOf(it, toMs), windowMs = it) }

    /** Time went on while the guide was open. */
    fun tick(nowMs: Long): GuideGrid {
        val earliest = floor(nowMs)
        if (earliest == earliestMs) return this
        return copy(earliestMs = earliest, windowMs = maxOf(windowMs, earliest), atMs = maxOf(atMs, earliest))
    }

    private fun show(): GuideGrid = when {
        atMs >= endMs || atMs < windowMs -> copy(windowMs = floor(atMs).coerceAtLeast(earliestMs))
        else -> this
    }

    companion object {
        const val HOUR_MS = 3_600_000L
        const val STEP_MS = HOUR_MS / 2
        const val LENGTH_MS = 2 * HOUR_MS

        fun floor(ms: Long): Long = ms.floorDiv(STEP_MS) * STEP_MS
        fun at(nowMs: Long, channel: Int = 0) = GuideGrid(channel, nowMs, floor(nowMs), floor(nowMs))
    }
}
