package io.github.blackrelaxoo.foyarr.music

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import io.github.blackrelaxoo.foyarr.FoyarrApplication
import io.github.blackrelaxoo.foyarr.MainActivity
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.music.SdkMusicLibrary
import io.github.blackrelaxoo.foyarr.core.data.settings.AdvancedPlayback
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
import io.github.blackrelaxoo.foyarr.core.player.FoyarrPlayer
import io.github.blackrelaxoo.foyarr.core.player.JellyfinPlayback
import io.github.blackrelaxoo.foyarr.core.player.music.MusicSource
import io.github.blackrelaxoo.foyarr.core.player.music.MusicState
import io.github.blackrelaxoo.foyarr.core.player.music.MusicStreams
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeMusic
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real music on an Android TV emulator, through the fake proxy: it plays on after Home, other apps
 * can see and steer it (as the TV's own controls do), and an expired proxy session pauses it.
 * An emulator is no Fire TV: whether a maker's system ends the app after a while shows only there.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class MusicInBackgroundTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val proxy = FakeProxy()
    private val fake = FakeMusic(proxy.jellyfin.serverId).apply {
        fill()
        file = tone(seconds = 40)
        tracks.replaceAll { it.copy(codec = "pcm_s16le", container = "wav", seconds = 40) }
    }
    private val container = (context.applicationContext as FoyarrApplication).container

    /** A quiet tone: 16 bit, one channel, 22.05 kHz, as a WAV file. */
    private fun tone(seconds: Int): ByteArray {
        val rate = 22_050
        val data = rate * seconds * 2
        return ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + data).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
                .putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(data)
            repeat(rate * seconds) { putShort((sin(2 * PI * 440 * it / rate) * 3_000).toInt().toShort()) }
        }.array()
    }

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { container.stopMusic() }
        proxy.close()
    }

    private suspend fun until(what: String, condition: () -> Boolean) = try {
        withTimeout(30_000) { while (!withContext(Dispatchers.Main) { condition() }) delay(50) }
    } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
        throw AssertionError("never: $what; ${container.music.state.value.copy(queue = emptyList())}", e)
    }

    @Test
    fun musicPlaysOnAfterHomeAndOtherAppsCanSteerIt() = runBlocking {
        AppLog.sink = AppLog.Sink { Log.i("Foyarr/${it.tag}", it.message) }
        proxy.jellyfin.music = fake
        val address = ServerAddress.of(proxy.appUrl)
        val token = proxy.jellyfin.issueToken("demo")
        val user = proxy.jellyfin.user("demo").id
        val session = MutableServerSession(ServerSession(address, token))
        val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
        val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test").newBuilder()
            .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).readTimeout(10, TimeUnit.SECONDS).build()
        val apis = JellyfinApiFactory(client, identity)
        val api = JellyfinPlayback(apis, address, user, token)
        val capabilities = AndroidDeviceCapabilities.read(context)
        val songs = SdkMusicLibrary(apis, address, user, token).details(fake.album("Low Tide").id)!!.songs
        val music = container.music

        val app = ActivityScenario.launch(MainActivity::class.java)
        withContext(Dispatchers.Main) {
            container.createMusicPlayer = { source -> FoyarrPlayer.createForMusic(context, client, AdvancedPlayback(), source.streams) }
            music.play(MusicSource(user, api, MusicStreams(address, api, { capabilities })), songs)
        }
        until("sound") { music.state.value.let { it.playing && !it.loading } && music.positionMs > 500 }

        // Another app's view of it, over the media session.
        val controller = withContext(Dispatchers.Main) { MediaController.Builder(context, SessionToken(context, ComponentName(context, MusicService::class.java))).buildAsync() }
            .let { future -> withContext(Dispatchers.IO) { future.get(20, TimeUnit.SECONDS) } }
        until("the session shows the song") { controller.mediaMetadata.title == "Open Water" && controller.isPlaying }
        withContext(Dispatchers.Main) {
            assertEquals("Velvet Harbour", controller.mediaMetadata.artist)
            assertFalse("the server's address stays in the app", address.host in controller.mediaMetadata.artworkUri.toString() + controller.currentMediaItem?.localConfiguration)
        }

        UiDevice.getInstance(instrumentation).pressHome()
        delay(3_000)
        val before = withContext(Dispatchers.Main) { music.positionMs }
        delay(3_000)
        val after = withContext(Dispatchers.Main) { music.positionMs }
        assertTrue("plays on after Home: $before to $after ms", after - before > 1_500)

        withContext(Dispatchers.Main) { controller.pause() }
        until("paused from outside") { !music.state.value.playing }
        withContext(Dispatchers.Main) { controller.play(); controller.seekToNextMediaItem() }
        until("the next song") { music.state.value.current?.name == "Lanterns" && music.state.value.playing && music.positionMs > 300 }
        assertTrue("the server heard of it", proxy.jellyfin.reports.any { it.kind == "Playing" })

        // The proxy's session ends while a song is about to load.
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        withContext(Dispatchers.Main) { music.jumpTo(6) }
        until("waits for the sign-in") { music.state.value.problem == MusicState.Problem.EXPIRED }
        proxy.mode = FakeProxy.Mode.NONE
        withContext(Dispatchers.Main) { container.musicSignedInAgain() }
        until("goes on") { music.state.value.let { it.playing && !it.loading && it.problem == null } }

        withContext(Dispatchers.Main) {
            music.stop()
            controller.release()
        }
        app.close()
    }
}
