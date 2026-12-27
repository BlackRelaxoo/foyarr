package io.github.blackrelaxoo.foyarr.core.player

import android.os.Looper
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jellyfin.sdk.model.api.DeviceProfile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** W7 in the session: what it asks the server for when the connection gets tight, and when it must not. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@ConscryptMode(ConscryptMode.Mode.OFF)
class AdaptAwayTest {
    private var home = false
    private var adapt = true
    private var position = 0L
    private var buffered = 4_000L
    private val listeners = mutableListOf<Player.Listener>()
    private val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExoPlayer::class.java)) { _, method, args ->
        when (method.name) {
            "addListener" -> { listeners += args[0] as Player.Listener; null }
            "getCurrentPosition" -> position
            "getBufferedPosition" -> buffered
            "isLoading", "getPlayWhenReady" -> true
            "getCurrentTracks" -> Tracks.EMPTY
            "getTrackSelectionParameters" -> TrackSelectionParameters.DEFAULT
            "getPlaybackParameters" -> PlaybackParameters.DEFAULT
            "getPlaybackState" -> Player.STATE_READY
            "hashCode" -> 1
            "equals" -> false
            else -> when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                Float::class.javaPrimitiveType -> 1f
                else -> null
            }
        }
    } as ExoPlayer
    private val asked = mutableListOf<Int?>()
    private val api = object : PlaybackApi {
        override suspend fun open(itemId: String, startPositionMs: Long, profile: DeviceProfile, options: PlayOptions): PlaybackStream {
            asked += options.maxBitrate
            return PlaybackStream(
                itemId, "s", "p", "https://example.com/Videos/1/stream".toHttpUrl(), true, null,
                StreamInfo(Delivery.TRANSCODE, "ts", "h264", 1920, 1080, "SDR", "aac", 2, 20_000_000, maxBitrate = options.maxBitrate),
            )
        }
        override suspend fun reportStart(stream: PlaybackStream, positionMs: Long, paused: Boolean) = true
        override suspend fun reportProgress(stream: PlaybackStream, positionMs: Long, paused: Boolean) = true
        override suspend fun reportStopped(stream: PlaybackStream, positionMs: Long) = true
        override suspend fun onHomeNetwork() = home
    }
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var kept: Int? = null
    private val session = PlaybackSession(
        player, api, { TestCaps.oldBox }, scope, scope,
        bitrateLimits = { BitrateLimits(null, 10_000_000) }, adaptAway = { adapt }, onAdapted = { kept = it },
    )

    @After
    fun tearDown() = scope.cancel()

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))

    private fun play() {
        session.start("film", 0)
        repeat(500) {
            idle(10)
            if (session.state.value is PlaybackSession.State.Playing) return listeners.toList().forEach { it.onRenderedFirstFrame() }
            Thread.sleep(5)
        }
        error("never played")
    }

    /** Half a second of film arrives per second. */
    private fun tight(seconds: Int) = repeat(seconds) {
        position += 1_000
        buffered = maxOf(buffered + 500, position)
        idle(1_000)
        Thread.sleep(20) // the server's answer comes on another thread
    }

    @Test
    fun `away from home a tight connection gets a lower quality, kept for the next title`() {
        play()
        tight(5)
        idle(100)
        assertEquals(listOf<Int?>(10_000_000, 4_000_000), asked)
        assertEquals(4_000_000, kept)
        assertEquals(4_000_000, session.maxBitrate)
    }

    @Test
    fun `at home nothing changes`() {
        home = true
        play()
        tight(15)
        assertEquals(listOf<Int?>(null), asked)
    }

    @Test
    fun `switched off or a quality chosen by hand - nothing changes`() {
        adapt = false
        play()
        tight(10)
        assertEquals(listOf<Int?>(10_000_000), asked)
        adapt = true
        session.setMaxBitrate(8_000_000)
        idle(100)
        Thread.sleep(100)
        idle(100)
        tight(10)
        assertEquals(listOf<Int?>(10_000_000, 8_000_000), asked)
    }
}
