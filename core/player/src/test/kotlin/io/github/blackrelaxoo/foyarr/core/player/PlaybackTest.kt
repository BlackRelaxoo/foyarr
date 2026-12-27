package io.github.blackrelaxoo.foyarr.core.player

import androidx.media3.common.C
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.library.SdkLibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.settings.AdvancedPlayback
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
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** PlaybackInfo, stream URLs and playback reports against the fake Jellyfin behind the fake proxy. */
class PlaybackTest {
    private val proxy = FakeProxy()
    private val address = ServerAddress.of(proxy.appUrl)
    private val token = proxy.jellyfin.issueToken("alex")
    private val userId = proxy.jellyfin.user("alex").id

    // Signed in as alex: the single client adds the token as a header to every server request, video too.
    private val session = MutableServerSession(ServerSession(address, token))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val apis = JellyfinApiFactory(client, identity)
    private val playback = JellyfinPlayback(apis, address, userId, token)

    private fun filmId(name: String) = proxy.jellyfin.films.first { it.name == name }.id

    private fun fetch(stream: PlaybackStream): Int = client.newCall(Request.Builder().url(stream.url).build()).execute().use { it.code }

    @After
    fun tearDown() = proxy.close()

    @Test
    fun `H264 plays directly, without a token in the URL`() = runBlocking {
        val stream = playback.open(filmId("Perihel"), 0, DeviceProfiles.build(TestCaps.oldBox))
        assertEquals(Delivery.DIRECT_PLAY, stream.info.delivery)
        assertFalse(stream.hls)
        assertEquals("h264", stream.info.videoCodec)
        assertEquals(1920, stream.info.width)
        assertTrue(stream.info.transcodeReasons.isEmpty())
        assertNull(stream.url.queryParameter("api_key"))
        assertEquals("true", stream.url.queryParameter("static"))
        assertEquals(200, fetch(stream))
        assertFalse(proxy.jellyfin.streamRequests.single().contains(token))
    }

    @Test
    fun `HEVC plays directly on a device that decodes it`() = runBlocking {
        val stream = playback.open(filmId("Nordlicht"), 0, DeviceProfiles.build(TestCaps.tv4k))
        assertEquals(Delivery.DIRECT_PLAY, stream.info.delivery)
        assertEquals("hevc", stream.info.videoCodec)
        assertEquals(3840, stream.info.width)
    }

    @Test
    fun `HEVC without a decoder is transcoded over HLS, with the reason and no token`() = runBlocking {
        val stream = playback.open(filmId("Nordlicht"), 0, DeviceProfiles.build(TestCaps.oldBox))
        assertEquals(Delivery.TRANSCODE, stream.info.delivery)
        assertTrue(stream.hls)
        assertEquals(listOf("VideoCodecNotSupported"), stream.info.transcodeReasons)
        assertEquals("hevc", stream.info.videoCodec)
        assertEquals("h264", stream.info.targetVideoCodec)
        assertNull("aac stays aac", stream.info.targetAudioCodec)
        assertEquals(8_192_000, stream.info.bitrate)
        assertEquals(4_192_000, stream.info.maxBitrate)
        assertFalse(stream.url.toString().contains("leaked-token-in-url"))
        // The fake, like Jellyfin 12, refuses tokens in URLs; the stripped URL is accepted.
        assertEquals(200, fetch(stream))
    }

    private fun dtsFilm(): String {
        val film = FakeJellyfin.Film("a10000000000000000000000000000d7", "Brandung", 60_000_000_000, "hevc", 3840, 2160)
            .copy(audio = listOf(FakeJellyfin.Track("Audio", "dts", "ger", channels = 6, isDefault = true)))
        proxy.jellyfin.items += film
        return film.id
    }

    @Test
    fun `DTS answered No in the sound check - only the sound is converted, to Dolby Digital, the picture is copied`() = runBlocking {
        val id = dtsFilm()
        // Automatic: the box says it can play DTS, so the file plays directly.
        assertEquals(Delivery.DIRECT_PLAY, playback.open(id, 0, DeviceProfiles.build(TestCaps.box)).info.delivery)

        val caps = TestCaps.box.tuned(AdvancedPlayback(serverConverts = setOf("dts")))
        val stream = playback.open(id, 0, DeviceProfiles.build(caps))
        assertEquals(Delivery.TRANSCODE, stream.info.delivery)
        assertEquals(listOf("AudioCodecNotSupported"), stream.info.transcodeReasons)
        assertEquals("dts", stream.info.audioCodec)
        assertEquals("ac3", stream.info.targetAudioCodec)
        assertNull("the picture is copied, not encoded", stream.info.targetVideoCodec)
        assertEquals("hevc", stream.url.queryParameter("VideoCodec"))
        assertEquals("8", stream.url.queryParameter("MaxAudioChannels"))
        assertEquals(200, fetch(stream))
    }

    @Test
    fun `DTS answered No and no Dolby Digital to the receiver - stereo AAC`() = runBlocking {
        val id = dtsFilm()
        val caps = TestCaps.box.tuned(AdvancedPlayback(serverConverts = setOf("dts"), passthroughOff = setOf("ac3")))
        val stream = playback.open(id, 0, DeviceProfiles.build(caps))
        assertEquals(Delivery.TRANSCODE, stream.info.delivery)
        assertEquals("aac", stream.info.targetAudioCodec)
        assertEquals("2", stream.url.queryParameter("MaxAudioChannels"))
        assertNull(stream.info.targetVideoCodec)
    }

    @Test
    fun `DTS decoded on the TV - the file plays directly and DTS never goes to the receiver`() = runBlocking {
        val id = dtsFilm()
        val advanced = AdvancedPlayback(passthroughOff = setOf("dts"))
        val stream = playback.open(id, 0, DeviceProfiles.build(TestCaps.box.tuned(advanced)))
        assertEquals(Delivery.DIRECT_PLAY, stream.info.delivery)
        assertTrue(bitstreamAllowed(advanced).none { it == C.ENCODING_DTS || it == C.ENCODING_DTS_HD })
        assertTrue(C.ENCODING_AC3 in bitstreamAllowed(advanced))
    }

    @Test
    fun `4K HEVC on a 1080p decoder is transcoded for the resolution`() = runBlocking {
        val stream = playback.open(filmId("Nordlicht"), 0, DeviceProfiles.build(TestCaps.hd))
        assertEquals(Delivery.TRANSCODE, stream.info.delivery)
        assertEquals(listOf("VideoResolutionNotSupported"), stream.info.transcodeReasons)
    }

    @Test
    fun `an expired proxy session while opening is reported as such`() = runBlocking {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        try {
            playback.open(filmId("Perihel"), 0, DeviceProfiles.build(TestCaps.oldBox))
            fail("expected ProxyExpiredException")
        } catch (_: ProxyExpiredException) {
        }
    }

    @Test
    fun `start, progress and stop reach the server and resume works afterwards`() = runBlocking {
        val stream = playback.open(filmId("Perihel"), 0, DeviceProfiles.build(TestCaps.oldBox))
        playback.reportStart(stream, 0, paused = false)
        playback.reportProgress(stream, 10_000, paused = false)
        playback.reportProgress(stream, 12_000, paused = true)
        playback.reportStopped(stream, 754_000)

        assertEquals(listOf("Playing", "Progress", "Progress", "Stopped"), proxy.jellyfin.reports.map { it.kind })
        assertTrue(proxy.jellyfin.reports[2].body.contains("\"IsPaused\":true"))
        assertTrue(proxy.jellyfin.reports.all { it.body.contains("\"PlayMethod\":\"DirectPlay\"") || it.kind == "Stopped" })
        assertEquals(754_000 * TICKS_PER_MS, proxy.jellyfin.position("alex", "Perihel"))

        // The home rows show the new position, and only for this profile.
        val films = SdkLibraryRepository(apis, address, userId, token).homeRow(RowSpec.RecentFilms, 0)!!
        assertEquals(754_000 * TICKS_PER_MS, films.first { it.name == "Perihel" }.positionTicks)
        assertEquals(0, proxy.jellyfin.position("demo", "Perihel"))
    }

    @Test
    fun `a report during an expired proxy session does not throw`() = runBlocking {
        val stream = playback.open(filmId("Perihel"), 0, DeviceProfiles.build(TestCaps.oldBox))
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        playback.reportProgress(stream, 5_000, paused = false)
        playback.reportStopped(stream, 5_000)
        assertTrue(proxy.jellyfin.reports.isEmpty())
    }
}
