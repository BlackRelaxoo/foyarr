package io.github.blackrelaxoo.foyarr.core.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Tells the server about one playback: start, progress every [intervalMs], pause and unpause at
 * once, and stop. Reports are sent one after another in order on [sendScope], which should outlive
 * the player screen so the stop report still goes out when the screen closes or the app goes to
 * the background. [position] and [paused] are read on [tickScope] (the player's thread).
 */
class PlaybackReporter(
    private val api: PlaybackApi,
    /** Changes when a track is switched without reloading, so reports name the tracks playing. */
    @Volatile var stream: PlaybackStream,
    private val tickScope: CoroutineScope,
    sendScope: CoroutineScope,
    private val position: () -> Long,
    private val paused: () -> Boolean,
    private val intervalMs: Long = 10_000,
    /** The [done] of what played before: its stop goes out first, or the server would think nothing plays. */
    after: Job? = null,
) {
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private var ticker: Job? = null
    private var started = false
    private var stopped = false

    /** Completes once the stop report was sent (or failed); the film grid waits for it before reloading. */
    val done: Job = sendScope.launch {
        after?.join()
        for (report in queue) report()
    }

    fun started() {
        if (started || stopped) return
        started = true
        val at = position()
        val isPaused = paused()
        val current = stream
        queue.trySend { api.reportStart(current, at, isPaused) }
        ticker = tickScope.launch {
            while (isActive) {
                delay(intervalMs)
                progress()
            }
        }
    }

    /** Pause or unpause: reported at once, so other apps and resume see it. */
    fun pauseChanged() {
        if (started && !stopped) progress()
    }

    /** After a seek, so a stop that never arrives still leaves a recent position. */
    fun seeked() {
        if (started && !stopped) progress()
    }

    fun stopped() {
        if (stopped) return
        stopped = true
        ticker?.cancel()
        if (started) {
            val at = position()
            val current = stream
            queue.trySend { api.reportStopped(current, at) }
        }
        queue.close()
    }

    /**
     * The proxy session expired: nothing can reach the server now, so nothing more is sent. The
     * position is kept on the device and sent once the session is back.
     */
    fun abandon() {
        if (stopped) return
        stopped = true
        ticker?.cancel()
        if (started) api.keepLocally(stream, position())
        queue.close()
    }

    private fun progress() {
        val at = position()
        val isPaused = paused()
        val current = stream
        queue.trySend { api.reportProgress(current, at, isPaused) }
    }
}
