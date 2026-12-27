package io.github.blackrelaxoo.foyarr.core.player.music

import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.music.SdkMusicLibrary
import io.github.blackrelaxoo.foyarr.core.data.music.Song
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.player.JellyfinPlayback
import io.github.blackrelaxoo.foyarr.core.player.TestCaps
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeMusic
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** The queue of the music, with reports to a server behind the fake proxy. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@ConscryptMode(ConscryptMode.Mode.OFF)
class MusicPlayerTest {
    private val proxy = FakeProxy()
    private val fake = FakeMusic(proxy.jellyfin.serverId).fill().also { proxy.jellyfin.music = it }
    private val address = ServerAddress.of(proxy.appUrl)
    private val user = proxy.jellyfin.user("demo").id
    private val token = proxy.jellyfin.issueToken("demo")
    private val session = MutableServerSession(ServerSession(address, token))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val apis = JellyfinApiFactory(
        FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
            .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(java.net.Proxy.NO_PROXY).build(),
        identity,
    )
    private val api = JellyfinPlayback(apis, address, user, token)
    private val streams = MusicStreams(address, api, { TestCaps.tv4k })
    private val source = MusicSource(user, api, streams)
    private val songs: List<Song> = runBlocking { SdkMusicLibrary(apis, address, user, token).details(fake.album("Low Tide").id)!!.songs }
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val reports = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val players = mutableListOf<QueuePlayer>()
    private val music = MusicPlayer({ QueuePlayer().also { players += it } }, scope, reports, retryDelaysMs = listOf(10, 20), random = Random(1))
    private val player get() = players.last()
    private val state get() = music.state.value

    @After
    fun tearDown() {
        scope.cancel()
        reports.cancel()
        proxy.close()
    }

    private fun idle(ms: Long = 5) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun until(what: String, condition: () -> Boolean) {
        repeat(1_000) {
            idle()
            if (condition()) return
            Thread.sleep(5)
        }
        error("never: $what")
    }

    private fun play(songs: List<Song> = this.songs, start: Int = 0, shuffle: Boolean = false) {
        music.play(source, songs, start, shuffle)
        idle()
    }

    private fun names() = state.queue.map { it.song.name }

    /** What the player has must be what the screen shows. */
    private fun assertSame() {
        assertEquals(state.queue.map { it.uid }, player.items.map { it.localConfiguration!!.tag })
        assertEquals(state.index, player.currentMediaItemIndex)
    }

    /** The reports in order: "Playing Open Water", "Stopped Open Water 180". */
    private fun reported() = proxy.jellyfin.reports.filter { it.kind != "Progress" }.map { report ->
        val id = Regex("\"ItemId\":\"([^\"]+)\"").find(report.body)!!.groupValues[1].replace("-", "")
        val seconds = Regex("\"PositionTicks\":(\\d+)").find(report.body)!!.groupValues[1].toLong() / 10_000_000
        "${report.kind} ${fake.tracks.first { it.id == id }.name}" + if (report.kind == "Stopped") " $seconds" else ""
    }

    @Test
    fun `an album plays through, and the server hears about every song`() {
        play(songs.take(2))
        assertTrue(state.playing)
        assertEquals("Open Water", state.current!!.name)
        player.playFor(60_000)
        idle()
        assertEquals(60_000, music.positionMs)
        player.playFor(120_000)
        idle()
        assertEquals("Lanterns", state.current!!.name)
        player.playFor(180_000)
        idle()
        assertFalse("at the end", state.playing)
        until("four reports") { reported().size == 4 }
        assertEquals(listOf("Playing Open Water", "Stopped Open Water 180", "Playing Lanterns", "Stopped Lanterns 180"), reported())
        music.toggle()
        idle()
        assertEquals("from the start again", 0 to true, state.index to state.playing)
    }

    @Test
    fun `next, previous and jumping`() {
        play(start = 2)
        assertEquals(2, state.index)
        music.next(); idle()
        assertEquals(3, state.index)
        player.playFor(10_000)
        music.previous(); idle()
        assertEquals("first back to the beginning of the song", 3 to 0L, state.index to music.positionMs)
        music.previous(); idle()
        assertEquals(2, state.index)
        music.jumpTo(songs.lastIndex); idle()
        music.next(); idle()
        assertEquals("nothing after the last", songs.lastIndex, state.index)
        music.setRepeat(RepeatMode.ALL)
        music.next(); idle()
        assertEquals("round again", 0, state.index)
        assertSame()
    }

    @Test
    fun `repeating one song reports every round`() {
        play(songs.take(2))
        music.setRepeat(RepeatMode.ONE)
        player.playFor(180_000)
        idle()
        assertEquals(0, state.index)
        until("second round") { reported().size == 3 }
        assertEquals(listOf("Playing Open Water", "Stopped Open Water 180", "Playing Open Water"), reported())
    }

    @Test
    fun `shuffle keeps the song and gives the order back`() {
        play(start = 3)
        player.playFor(30_000)
        idle()
        val before = names()
        music.setShuffle(true); idle()
        assertEquals("Paper Moon" to 0, state.current!!.name to state.index)
        assertEquals("not touched", 30_000, music.positionMs)
        assertEquals(before.toSet(), names().toSet())
        assertFalse(before == names())
        assertSame()
        music.next(); idle()
        val current = state.current!!.name
        music.setShuffle(false); idle()
        assertEquals(before, names())
        assertEquals(current, state.current!!.name)
        assertSame()
        play(shuffle = true, start = 5)
        assertEquals("starts with the chosen song", "Undertow", state.current!!.name)
    }

    @Test
    fun `the queue grows, shrinks and moves`() {
        play(songs.take(3))
        music.playNext(source, listOf(songs[6]))
        music.addToQueue(source, listOf(songs[7], songs[0]))
        idle()
        assertEquals(listOf("Open Water", "Northbound", "Lanterns", "Slow Return", "Afterglow", "Open Water"), names())
        assertSame()
        music.move(state.queue[1].uid, 1); idle()
        assertEquals(listOf("Open Water", "Lanterns", "Northbound"), names().take(3))
        assertSame()
        music.jumpTo(2); idle()
        music.move(state.queue[2].uid, -1); idle()
        assertEquals("moves along with the queue", "Northbound" to 1, state.current!!.name to state.index)
        assertSame()
        music.remove(state.queue[0].uid); idle()
        assertEquals("Northbound" to 0, state.current!!.name to state.index)
        music.remove(state.queue[0].uid); idle()
        assertEquals("the next one plays", "Lanterns", state.current!!.name)
        assertSame()
        repeat(3) { music.remove(state.queue.last().uid) }
        music.remove(state.queue.single().uid)
        assertFalse(state.active)
        assertTrue(player.released)
        assertNull(music.player)
    }

    @Test
    fun `a song the TV cannot play after all is converted, a broken one is skipped`() {
        play()
        player.playFor(5_000)
        player.fail(PlaybackException.ERROR_CODE_DECODING_FAILED)
        idle()
        assertEquals("the same song, at the same place", 0 to 5_000L, state.index to music.positionMs)
        assertEquals("foyarr-song", player.items[0].localConfiguration!!.uri.scheme)
        assertTrue(state.playing)
        player.fail(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)
        idle()
        assertEquals(1, state.index)
        assertNull(state.problem)
    }

    @Test
    fun `a server that breaks every song is not asked forever`() {
        val broken = MusicPlayer({ QueuePlayer(broken = true).also { players += it } }, scope, reports, random = Random(1))
        broken.play(source, songs)
        idle(50)
        assertEquals(MusicState.Problem.UNPLAYABLE, broken.state.value.problem)
        assertFalse(broken.state.value.playing)
        assertTrue("gave up early", broken.state.value.index <= 2)
        broken.stop()
    }

    @Test
    fun `a lost connection is tried again, then said`() {
        play()
        player.fail(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        idle(1)
        assertTrue("still trying", state.playing && state.loading)
        idle(50)
        assertFalse("back", state.loading)
        assertNull(state.problem)
    }

    @Test
    fun `an expired proxy session waits, and goes on after the sign-in`() {
        play()
        player.playFor(20_000)
        player.fail(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, IOException(ProxyExpiredException()))
        idle()
        assertEquals(MusicState.Problem.EXPIRED, state.problem)
        assertFalse(state.playing)
        music.signedInAgain()
        idle()
        assertNull(state.problem)
        assertTrue(state.playing)
        assertEquals(20_000, music.positionMs)
        // Play from the remote goes past the app's own button.
        player.fail(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, IOException(ProxyExpiredException()))
        idle()
        player.prepare()
        player.play()
        idle()
        assertNull(state.problem)
    }

    @Test
    fun `another profile gets its own player`() {
        play()
        music.play(MusicSource("other", api, streams), songs.take(1))
        idle()
        assertEquals(2, players.size)
        assertTrue(players[0].released)
        assertEquals(1, state.queue.size)
    }

    @Test
    fun `files the TV reads come as they are, others are converted when they are reached`() {
        val direct = songs[0]
        val alac = runBlocking { SdkMusicLibrary(apis, address, user, token).details(fake.album("Second Skin").id)!!.songs[0] }
        assertTrue(streams.direct(direct))
        assertFalse(streams.direct(alac))
        assertFalse("too much for the connection", MusicStreams(address, api, { TestCaps.tv4k }, { 500_000 }).direct(direct))
        val item = streams.mediaItem(direct, convert = false, uid = 1)
        val url = item.localConfiguration!!.uri
        assertEquals("/Audio/${direct.id}/stream", url.path)
        assertEquals("true", url.getQueryParameter("static"))
        assertFalse("no token in the address", token in url.toString())
        assertFalse("other apps do not learn the server", address.host in item.mediaMetadata.artworkUri.toString())
        assertEquals(direct.cover, MusicStreams.artwork(item.mediaMetadata.artworkUri!!))

        play(listOf(direct, alac))
        assertTrue("nothing is converted before its turn", fake.converted.isEmpty())
        val placeholder = player.items[1].localConfiguration!!.uri
        val resolved = streams.resolveDataSpec(DataSpec(placeholder))
        assertEquals(listOf(alac.id), fake.converted.toList())
        assertTrue(resolved.uri.path!!.endsWith("main.m3u8"))
        assertFalse(token in resolved.uri.toString())
        val plain = DataSpec(Uri.parse("https://example.com/x"))
        assertEquals(plain, streams.resolveDataSpec(plain))
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        assertThrows(IOException::class.java) { streams.resolveDataSpec(DataSpec(placeholder)) }
    }
}
