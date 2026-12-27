package io.github.blackrelaxoo.foyarr.core.player

import android.os.Looper
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeLiveTv
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Channels through the fake proxy: the stream, its tuner, and what happens when someone flips through them. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@ConscryptMode(ConscryptMode.Mode.OFF)
class LivePlaybackTest {
    private val proxy = FakeProxy()
    private val live = FakeLiveTv(proxy.jellyfin.serverId).apply {
        fill()
        enabledUsers += proxy.jellyfin.user("demo").id
        tuners = 1
    }.also { proxy.jellyfin.liveTv = it }
    private val address = ServerAddress.of(proxy.appUrl)
    private val token = proxy.jellyfin.issueToken("demo")
    private val server = MutableServerSession(ServerSession(address, token))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val client = FoyarrHttpClient.create(server, HostBoundCookieJar(server, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(java.net.Proxy.NO_PROXY).build()
    private val api = JellyfinPlayback(JellyfinApiFactory(client, identity), address, proxy.jellyfin.user("demo").id, token)
    private val listeners = mutableListOf<Player.Listener>()

    private fun player() = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExoPlayer::class.java)) { _, method, args ->
        when (method.name) {
            "addListener" -> { listeners += args[0] as Player.Listener; null }
            "removeListener" -> { listeners -= args[0] as Player.Listener; null }
            "getCurrentTracks" -> Tracks.EMPTY
            "getTrackSelectionParameters" -> TrackSelectionParameters.DEFAULT
            "getPlaybackParameters" -> PlaybackParameters.DEFAULT
            "hashCode" -> 1
            "equals" -> false
            else -> when (method.returnType) {
                Boolean::class.javaPrimitiveType -> true
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                Float::class.javaPrimitiveType -> 1f
                else -> null
            }
        }
    } as ExoPlayer

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val reports = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private fun tune(channel: Int, after: Job? = null, options: PlayOptions = PlayOptions()) =
        PlaybackSession(player(), api, { TestCaps.oldBox }, scope, reports).also { it.start(live.channels[channel].id, 0, options, live = true, after = after) }

    private fun until(what: String, condition: () -> Boolean) {
        repeat(1_000) {
            shadowOf(Looper.getMainLooper()).idleFor(5, TimeUnit.MILLISECONDS)
            if (condition()) return
            Thread.sleep(5)
        }
        error("never: $what")
    }

    private fun stream(session: PlaybackSession): PlaybackStream {
        until("playing") { session.state.value is PlaybackSession.State.Playing }
        return (session.state.value as PlaybackSession.State.Playing).stream
    }

    @After
    fun tearDown() {
        scope.cancel()
        reports.cancel()
        proxy.close()
    }

    @Test
    fun `a channel plays through the server, and the stop report gives the tuner back`() {
        val session = tune(0)
        val stream = stream(session)
        assertTrue(stream.live)
        assertEquals(Delivery.DIRECT_PLAY, stream.info.delivery)
        assertEquals("only the server's address", "localhost", stream.url.host)
        assertFalse(stream.url.toString().contains(token))
        client.newCall(Request.Builder().url(stream.url).build()).execute().use { assertEquals("fake-live", it.body.string()) }
        until("reported") { proxy.jellyfin.reports.any { it.kind == "Playing" && "LiveStreamId" in it.body && "\"CanSeek\":false" in it.body } }
        session.stop()
        until("tuner free") { live.open.isEmpty() }
        assertEquals("no position is kept for a channel", 0L, proxy.jellyfin.data("demo", "Perihel").positionTicks)
    }

    @Test
    fun `with one tuner the next channel waits until the one before is given back`() {
        var session = tune(0)
        stream(session)
        for (channel in 1..4) {
            session = tune(channel, after = session.stop())
            assertEquals(live.channels[channel].id, stream(session).itemId)
        }
        assertEquals(1, live.mostOpen)
        session.stop()
        until("tuner free") { live.open.isEmpty() }
    }

    @Test
    fun `leaving while the channel is still being opened gives its tuner back too`() {
        live.openDelayMs = 300
        val session = tune(0)
        until("asked") { proxy.jellyfin.requests.any { it.endsWith("/PlaybackInfo") } }
        val next = tune(1, after = session.stop())
        assertEquals(live.channels[1].id, stream(next).itemId)
        assertEquals("never both", 1, live.mostOpen)
        next.stop()
        until("tuner free") { live.open.isEmpty() }
    }

    @Test
    fun `direct stream off - the server converts, a new quality takes the same tuner`() {
        val session = tune(0, options = PlayOptions(direct = false))
        val stream = stream(session)
        assertEquals(Delivery.TRANSCODE, stream.info.delivery)
        assertTrue(stream.hls)
        assertFalse("no token in the address", stream.url.queryParameterNames.any { it.equals("api_key", true) })
        assertEquals(stream.liveStreamId, stream.url.queryParameter("LiveStreamId"))
        session.setMaxBitrate(4_000_000)
        until("new stream") { (session.state.value as? PlaybackSession.State.Playing)?.stream?.liveStreamId.let { it != null && it != stream.liveStreamId } }
        assertEquals(1, live.mostOpen)
    }

    @Test
    fun `a channel that breaks off has failed, and is not over`() {
        val session = tune(0)
        stream(session)
        listeners.toList().forEach { it.onPlaybackStateChanged(Player.STATE_ENDED) }
        assertEquals(PlaybackSession.State.Failed(PlaybackSession.Failure.NETWORK), session.state.value)
        until("tuner free") { live.open.isEmpty() }
    }

    @Test
    fun `the proxy session expires - the channel stops and says so`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        val session = tune(0)
        until("expired") { session.state.value is PlaybackSession.State.Expired }
    }
}
