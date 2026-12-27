package io.github.blackrelaxoo.foyarr.player

import android.util.Log
import androidx.activity.compose.setContent
import androidx.media3.exoplayer.ExoPlayer
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.player.DeviceProfiles
import io.github.blackrelaxoo.foyarr.home.SilentTrailer
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.player.AndroidDeviceCapabilities
import io.github.blackrelaxoo.foyarr.core.player.AudioDelay
import io.github.blackrelaxoo.foyarr.core.player.Delivery
import io.github.blackrelaxoo.foyarr.core.player.FoyarrPlayer
import io.github.blackrelaxoo.foyarr.core.player.JellyfinPlayback
import io.github.blackrelaxoo.foyarr.core.player.PlaybackSession
import io.github.blackrelaxoo.foyarr.core.player.TICKS_PER_MS
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real decoding on an Android TV emulator: an H.264 and an HEVC clip (6 s, 320x180, made with
 * ffmpeg's test pattern, in androidTest/assets/media) come from the fake Jellyfin behind the fake
 * proxy, through the app's single OkHttpClient, into ExoPlayer. Checks the first picture, resume,
 * reports, the end of the film and an expired proxy session. Runs in the "Android TV emulator"
 * workflow; an emulator decodes in software, so the time to the first picture says little about a TV.
 */
@RunWith(AndroidJUnit4::class)
class PlaybackOnTvTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testContext = InstrumentationRegistry.getInstrumentation().context
    private lateinit var proxy: FakeProxy
    private lateinit var scenario: ActivityScenario<ComponentActivity>
    private lateinit var surface: SurfaceView
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val monitor = ProxySessionMonitor()
    private lateinit var playback: JellyfinPlayback
    private lateinit var client: okhttp3.OkHttpClient

    @Before
    fun setUp() {
        // The app's (redacted) log in logcat, so the workflow can show it.
        AppLog.sink = AppLog.Sink { Log.i("Foyarr/${it.tag}", it.message) }
        proxy = FakeProxy()
        proxy.jellyfin.films.clear()
        proxy.jellyfin.films += FakeJellyfin.Film("c1000000000000000000000000000001", "Clip H264", 6_000 * TICKS_PER_MS, "h264", 320, 180)
        proxy.jellyfin.films += FakeJellyfin.Film("c1000000000000000000000000000002", "Clip HEVC", 6_000 * TICKS_PER_MS, "hevc", 320, 180)
        proxy.jellyfin.media["Clip H264"] = testContext.assets.open("media/clip-h264.mp4").use { it.readBytes() }
        proxy.jellyfin.media["Clip HEVC"] = testContext.assets.open("media/clip-hevc.mp4").use { it.readBytes() }
        // A codec no device profile lists, so the fake server transcodes: HLS made from the H.264 clip.
        proxy.jellyfin.films += FakeJellyfin.Film("c1000000000000000000000000000003", "Clip MPEG-1", 6_000 * TICKS_PER_MS, "mpeg1video", 320, 180)
        for (name in listOf("main.m3u8", "seg0.ts", "seg1.ts", "seg2.ts")) {
            proxy.jellyfin.hls[name] = testContext.assets.open("media/hls/$name").use { it.readBytes() }
        }

        val address = ServerAddress.of(proxy.appUrl)
        val token = proxy.jellyfin.issueToken("alex")
        val session = MutableServerSession(ServerSession(address, token))
        val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
        client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, monitor, "Foyarr/test")
            .newBuilder()
            .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager)
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
        playback = JellyfinPlayback(JellyfinApiFactory(client, identity), address, proxy.jellyfin.user("alex").id, token)
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity ->
            surface = SurfaceView(activity)
            activity.setContentView(surface)
        }
    }

    @After
    fun tearDown() {
        main.cancel()
        background.cancel()
        scenario.close()
        proxy.close()
    }

    private fun filmId(name: String) = proxy.jellyfin.films.first { it.name == name }.id

    private val audioDelay = AudioDelay()

    private suspend fun newSession(progressMs: Long = 10_000): PlaybackSession = withContext(Dispatchers.Main) {
        val player = FoyarrPlayer.create(context, client, audioDelay = audioDelay)
        player.setVideoSurfaceView(surface)
        val caps = AndroidDeviceCapabilities.read(context)
        Log.i(TAG, "Emulator: ${caps.summary()}")
        PlaybackSession(player, playback, { caps }, main, background, progressIntervalMs = progressMs)
    }

    private suspend fun playUntilFirstPicture(name: String, startMs: Long, progressMs: Long = 10_000): PlaybackSession {
        val session = newSession(progressMs)
        withContext(Dispatchers.Main) { session.start(filmId(name), startMs) }
        val ms = withTimeout(30_000) { session.firstPictureMs.first { it != null } }
        Log.i(TAG, "$name: first picture after $ms ms")
        return session
    }

    private suspend fun reportsOf(kind: String) = proxy.jellyfin.reports.filter { it.kind == kind }

    private fun playsAndStops(name: String, codec: String) = runBlocking {
        val session = playUntilFirstPicture(name, startMs = 0)
        val state = session.state.value as PlaybackSession.State.Playing
        assertEquals(Delivery.DIRECT_PLAY, state.stream.info.delivery)
        assertEquals(codec, state.stream.info.videoCodec)
        withTimeout(10_000) { while (reportsOf("Playing").isEmpty()) kotlinx.coroutines.delay(100) }
        kotlinx.coroutines.delay(1_500)
        val stopped = withContext(Dispatchers.Main) {
            val decoded = session.decodedVideo()
            assertTrue("decoder output: ${decoded?.sampleMimeType}", decoded?.sampleMimeType?.contains(if (codec == "h264") "avc" else "hevc") == true)
            session.stop()
        }
        withTimeout(10_000) { stopped?.join() }
        assertEquals("Stopped", proxy.jellyfin.reports.last().kind)
        assertTrue("a position was saved", proxy.jellyfin.position("alex", name) > 0)
    }

    @Test
    fun h264_playsDirectly_reportsAndStops() = playsAndStops("Clip H264", "h264")

    @Test
    fun hevc_playsDirectly_reportsAndStops() = playsAndStops("Clip HEVC", "hevc")

    @Test
    fun unsupportedCodec_isTranscoded_andPlaysOverHls() = runBlocking {
        val session = playUntilFirstPicture("Clip MPEG-1", startMs = 0)
        val stream = (session.state.value as PlaybackSession.State.Playing).stream
        assertEquals(Delivery.TRANSCODE, stream.info.delivery)
        assertTrue(stream.hls)
        assertEquals(listOf("VideoCodecNotSupported"), stream.info.transcodeReasons)
        // Playlist and segments went through the single client, without a token in any URL.
        val requests = proxy.jellyfin.streamRequests.toList()
        assertTrue(requests.toString(), requests.any { it.contains("seg0.ts") })
        assertTrue(requests.none { it.contains("api_key", ignoreCase = true) })
        val stopped = withContext(Dispatchers.Main) { session.stop() }
        withTimeout(10_000) { stopped?.join() }
        val start = proxy.jellyfin.reports.firstOrNull { it.kind == "Playing" }
        assertTrue("start report: ${start?.body}", start?.body?.contains("\"PlayMethod\":\"Transcode\"") == true)
        assertEquals("Stopped", proxy.jellyfin.reports.last().kind)
    }

    @Test
    fun hevc_resumesAtTheSavedPosition() = runBlocking {
        val session = playUntilFirstPicture("Clip HEVC", startMs = 3_000)
        val position = withContext(Dispatchers.Main) { session.positionMs }
        assertTrue("resumed at $position", position >= 2_900)
        val stopped = withContext(Dispatchers.Main) { session.stop() }
        withTimeout(10_000) { stopped?.join() }
        val saved = proxy.jellyfin.position("alex", "Clip HEVC")
        assertTrue("saved position $saved", saved >= 3_000 * TICKS_PER_MS - 1_000_000)
    }

    @Test
    fun h264_playsToTheEnd_andReportsTheStop() = runBlocking {
        val session = playUntilFirstPicture("Clip H264", startMs = 4_000)
        withTimeout(20_000) { session.state.first { it == PlaybackSession.State.Ended } }
        withTimeout(10_000) { while (proxy.jellyfin.reports.none { it.kind == "Stopped" }) kotlinx.coroutines.delay(100) }
    }

    /** W10: the delay moves the clock the picture follows, live and without a stop. */
    @Test
    fun audioDelay_movesThePictureAgainstTheSound_whilePlaying(): Unit = runBlocking {
        val session = playUntilFirstPicture("Clip H264", startMs = 0)
        suspend fun ahead() = withContext(Dispatchers.Main) { session.positionMs - android.os.SystemClock.elapsedRealtime() }
        kotlinx.coroutines.delay(1_000)
        val before = ahead()
        audioDelay.ms = 400
        kotlinx.coroutines.delay(1_000)
        val later = ahead() - before
        Log.i(TAG, "Audio delay +400 ms: the picture moved by $later ms")
        assertTrue("moved by $later ms", later in 250..550)
        assertTrue(session.state.value is PlaybackSession.State.Playing)
        val stopped = withContext(Dispatchers.Main) { session.stop() }
        withTimeout(10_000) { stopped?.join() }
    }

    /** N5: the trailer behind a title starts after two seconds, shows a picture and has no sound. */
    @Test
    fun silentTrailer_startsAfterARest_withoutSound(): Unit = runBlocking {
        val caps = AndroidDeviceCapabilities.read(context)
        val stream = withContext(Dispatchers.IO) { playback.open(filmId("Clip H264"), 0, DeviceProfiles.build(caps)) }
        var player: ExoPlayer? = null
        val asked = kotlinx.coroutines.CompletableDeferred<Long>()
        val started = android.os.SystemClock.elapsedRealtime()
        scenario.onActivity { activity ->
            activity.setContent {
                SilentTrailer(MediaItem(filmId("Clip H264"), "Clip", ItemKind.MOVIE), { asked.complete(android.os.SystemClock.elapsedRealtime() - started); stream }) {
                    FoyarrPlayer.create(context, client).also { player = it }
                }
            }
        }
        assertTrue("rested", withTimeout(10_000) { asked.await() } >= 2_000)
        withTimeout(20_000) { while (withContext(Dispatchers.Main) { (player?.currentPosition ?: 0) < 500 }) kotlinx.coroutines.delay(100) }
        withContext(Dispatchers.Main) {
            assertTrue("decodes a picture", player?.videoFormat != null)
            assertTrue("no sound", player?.audioFormat == null)
        }
        assertTrue("nothing reported as watched", proxy.jellyfin.reports.isEmpty())
    }

    @Test
    fun expiredProxySession_pausesAndKeepsThePosition() = runBlocking {
        // As in the app: a proxy challenge on any request (here the next progress report) ends playback.
        val session = playUntilFirstPicture("Clip H264", startMs = 0, progressMs = 1_000)
        main.launch { monitor.challenges.collect { session.proxyExpired() } }
        withTimeout(10_000) {
            while (reportsOf("Playing").isEmpty() || withContext(Dispatchers.Main) { session.positionMs } < 500) kotlinx.coroutines.delay(100)
        }
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        val expired = withTimeout(10_000) { session.state.first { it is PlaybackSession.State.Expired } } as PlaybackSession.State.Expired
        assertTrue("kept position ${expired.positionMs}", expired.positionMs > 0)
        assertTrue(proxy.jellyfin.reports.none { it.kind == "Stopped" })
    }

    private companion object {
        const val TAG = "PlaybackOnTvTest"
    }
}
