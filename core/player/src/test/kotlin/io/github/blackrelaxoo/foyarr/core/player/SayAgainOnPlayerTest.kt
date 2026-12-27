package io.github.blackrelaxoo.foyarr.core.player

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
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
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TalkClip
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jellyfin.sdk.model.api.DeviceProfile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * "What did they say?" (W13) with the real ExoPlayer and a server that remembers the subtitle
 * reported last, as Jellyfin does: the lines come, go, and stay gone the next time.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@ConscryptMode(ConscryptMode.Mode.OFF)
class SayAgainOnPlayerTest {
    private val proxy = FakeProxy()
    private val film = "a1000000000000000000000000000077"
    private val address = ServerAddress.of(proxy.appUrl)
    private val token = proxy.jellyfin.issueToken("demo")
    private val server = MutableServerSession(ServerSession(address, token))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val client = FoyarrHttpClient.create(server, HostBoundCookieJar(server, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(java.net.Proxy.NO_PROXY).build()
    private val jellyfin = JellyfinPlayback(JellyfinApiFactory(client, identity), address, proxy.jellyfin.user("demo").id, token)
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val reports = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var session: PlaybackSession? = null

    /** Subtitles read from the video itself instead of as files from the server. */
    private var embedded = false
    private val api = object : PlaybackApi by jellyfin {
        override suspend fun open(itemId: String, startPositionMs: Long, profile: DeviceProfile, options: PlayOptions): PlaybackStream {
            val stream = jellyfin.open(itemId, startPositionMs, profile, options)
            return if (embedded) stream.copy(subtitleTracks = stream.subtitleTracks.map { it.copy(delivery = SubtitleDelivery.EMBED, deliveryUrl = null) }) else stream
        }
    }

    init {
        TalkClip.add(proxy.jellyfin, FakeJellyfin.Item(film, "Gespräch", libraryId = FakeJellyfin.FILMS_LIBRARY))
        // Without the forced track, which would start by itself.
        proxy.jellyfin.items.replaceAll { if (it.id == film) it.copy(subtitles = it.subtitles.map { track -> track.copy(isForced = false, language = if (track.isForced) "fra" else track.language) }) else it }
    }

    @After
    fun tearDown() {
        session?.stop()
        scope.cancel()
        reports.cancel()
        proxy.close()
    }

    private fun until(what: String, condition: () -> Boolean) {
        repeat(3_000) {
            check(session?.state?.value !is PlaybackSession.State.Failed) { "Playback failed: ${session?.player?.playerError?.cause}" }
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
            if (condition()) return
            Thread.sleep(2)
        }
        error("never: $what at ${session?.positionMs}, line $line, ${session?.state?.value}, ${session?.player?.playbackState}, ${session?.player?.playerError?.cause}, ${session?.player?.currentTracks?.groups?.map { it.type to it.isSelected }}")
    }

    private val line: String? get() = session?.cues?.value?.firstOrNull()?.text?.toString()
    private val shown get() = (session?.state?.value as? PlaybackSession.State.Playing)?.stream?.subtitleIndex

    private fun play(startMs: Long, options: PlayOptions = PlayOptions()): PlaybackSession {
        val player = FoyarrPlayer.create(ApplicationProvider.getApplicationContext(), client)
        return PlaybackSession(player, api, { TestCaps.box }, scope, reports, progressIntervalMs = 1_000).also {
            session = it
            it.start(film, startMs, options)
            until("running") { it.positionMs > startMs + 500 }
        }
    }

    private fun PlaybackSession.leave() {
        val done = stop()
        until("reported") { done?.isCompleted != false }
    }

    private fun comesAndGoes() {
        val session = play(60_000)
        assertNull(line)
        val pressed = session.positionMs
        assertTrue(session.sayAgain())
        until("subtitles") { line != null }
        assertTrue("$line", line!!.startsWith("Deutsch 5"))
        until("the place it was pressed") { session.positionMs > pressed }
        assertEquals(4, shown)
        until("subtitles gone") { shown == null }
        assertTrue(session.positionMs < pressed + 2_000)
        val until = session.positionMs + 5_000
        until("later") { assertNull(line); session.positionMs > until }
        session.leave()
        // The next time it starts without them.
        assertNull(play(100_000).chosenSubtitle)
        assertNull(line)
    }

    @Test
    fun `the lines come for the replayed part and are gone after it - subtitles from the server`() = comesAndGoes()

    @Test
    fun `the lines come for the replayed part and are gone after it - subtitles inside the video`() {
        embedded = true
        comesAndGoes()
    }

    @Test
    fun `leaving during the replayed part - the next time starts without subtitles`() {
        val session = play(60_000)
        session.sayAgain()
        until("subtitles") { line != null }
        val at = session.positionMs + 3_000
        until("some reports") { session.positionMs > at }
        session.leave()
        play(100_000)
        assertNull(shown)
        assertNull(line)
    }

    @Test
    fun `another track before comes back after the part`() {
        embedded = true
        proxy.jellyfin.items.replaceAll { if (it.id == film) it.copy(subtitles = TalkClip.subtitles) else it }
        val session = play(60_000)
        // Jellyfin starts with the forced lines: signs every 20 seconds.
        assertEquals(3, shown)
        session.sayAgain()
        until("full subtitles") { line?.startsWith("Deutsch") == true }
        until("the forced track again") { shown == 3 }
        until("its next line") { line == "Schild 80" }
        session.leave()
        play(100_000)
        assertEquals(3, shown)
    }

    @Test
    fun `subtitles that are on stay on, and the server remembers them`() {
        val session = play(60_000, PlayOptions(subtitleIndex = 2))
        until("English") { line?.startsWith("English 6") == true }
        session.sayAgain()
        until("English, further back") { line?.startsWith("English 5") == true }
        until("after the part") { line == "English 64" }
        session.leave()
        play(100_000)
        assertEquals(2, shown)
    }
}
