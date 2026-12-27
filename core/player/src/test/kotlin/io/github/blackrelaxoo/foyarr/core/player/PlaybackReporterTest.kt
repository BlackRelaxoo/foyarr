package io.github.blackrelaxoo.foyarr.core.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jellyfin.sdk.model.api.DeviceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackReporterTest {
    private val calls = mutableListOf<String>()
    private var position = 0L
    private var paused = false

    private val api = object : PlaybackApi {
        override suspend fun open(itemId: String, startPositionMs: Long, profile: DeviceProfile, options: PlayOptions) = error("not used")
        override suspend fun reportStart(stream: PlaybackStream, positionMs: Long, paused: Boolean) = true.also { calls += "start $positionMs${if (paused) " paused" else ""}" }
        override suspend fun reportProgress(stream: PlaybackStream, positionMs: Long, paused: Boolean) = true.also { calls += "progress $positionMs${if (paused) " paused" else ""}" }
        override suspend fun reportStopped(stream: PlaybackStream, positionMs: Long) = true.also { calls += "stop $positionMs" }
    }

    private val stream = PlaybackStream(
        "a1", "a1", "ps1", "https://example.com/Videos/a1/stream".toHttpUrl(), false, null,
        StreamInfo(Delivery.DIRECT_PLAY, "mp4", "h264", 1920, 1080, "SDR", "aac", 2, 8_000_000),
    )

    private fun TestScope.reporter() = PlaybackReporter(api, stream, backgroundScope, backgroundScope, { position }, { paused })

    @Test
    fun `progress every 10 seconds, pause at once, stop with the last position`() = runTest {
        val reporter = reporter()
        position = 120_000
        reporter.started()
        runCurrent()
        position = 130_000
        advanceTimeBy(10_001)
        position = 140_000
        advanceTimeBy(10_000)
        position = 141_500
        paused = true
        reporter.pauseChanged()
        runCurrent()
        position = 141_500
        advanceTimeBy(10_000)
        reporter.stopped()
        runCurrent()
        assertEquals(
            listOf("start 120000", "progress 130000", "progress 140000", "progress 141500 paused", "progress 141500 paused", "stop 141500"),
            calls,
        )
        assertTrue(reporter.done.isCompleted)

        // Nothing after the stop.
        advanceTimeBy(60_000)
        reporter.pauseChanged()
        reporter.stopped()
        runCurrent()
        assertEquals(6, calls.size)
    }

    @Test
    fun `the next song is reported only after a slow stop of the one before`() = runTest {
        val slow = object : PlaybackApi by api {
            override suspend fun reportStopped(stream: PlaybackStream, positionMs: Long): Boolean {
                delay(3_000)
                return api.reportStopped(stream, positionMs)
            }
        }
        val first = PlaybackReporter(slow, stream, backgroundScope, backgroundScope, { position }, { paused })
        first.started()
        position = 180_000
        first.stopped()
        position = 0
        val second = PlaybackReporter(slow, stream, backgroundScope, backgroundScope, { position }, { paused }, after = first.done)
        second.started()
        advanceTimeBy(1_000)
        assertEquals("still stopping", listOf("start 0"), calls)
        advanceTimeBy(2_001)
        assertEquals(listOf("start 0", "stop 180000", "start 0"), calls)
    }

    @Test
    fun `no stop report for a playback that never started`() = runTest {
        val reporter = reporter()
        reporter.stopped()
        runCurrent()
        assertTrue(calls.isEmpty())
        assertTrue(reporter.done.isCompleted)
    }

    @Test
    fun `an expired proxy session ends reporting without a stop`() = runTest {
        val reporter = reporter()
        reporter.started()
        runCurrent()
        reporter.abandon()
        advanceTimeBy(30_000)
        reporter.stopped()
        runCurrent()
        assertEquals(listOf("start 0"), calls)
    }
}
