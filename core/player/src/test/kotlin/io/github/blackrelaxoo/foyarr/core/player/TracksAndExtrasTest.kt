package io.github.blackrelaxoo.foyarr.core.player

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind
import io.github.blackrelaxoo.foyarr.core.data.settings.TrackChoice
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
import java.net.InetAddress
import java.net.Proxy
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Track choice, subtitles, segments, trickplay and the next episode, through the fake proxy. */
class TracksAndExtrasTest {
    private val proxy = FakeProxy()
    private val address = ServerAddress.of(proxy.appUrl)
    private val token = proxy.jellyfin.issueToken("alex")
    private val userId = proxy.jellyfin.user("alex").id
    private val session = MutableServerSession(ServerSession(address, token))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val playback = JellyfinPlayback(JellyfinApiFactory(client, identity), address, userId, token)
    private val profile = DeviceProfiles.build(TestCaps.oldBox)

    @After
    fun tearDown() = proxy.close()

    private fun series(subtitles: List<FakeJellyfin.Track> = listOf(FakeJellyfin.Track("Subtitle", "srt", "eng"), FakeJellyfin.Track("Subtitle", "srt", "ger"))): List<FakeJellyfin.Item> {
        proxy.jellyfin.addSeries(
            "Grat",
            seasons = 1,
            episodes = 3,
            subtitles = subtitles,
            segments = listOf(FakeJellyfin.Segment("Intro", 10_000_000, 600_000_000), FakeJellyfin.Segment("Outro", 27_000_000_000, 29_400_000_000)),
        )
        return proxy.jellyfin.episodes("Grat")
    }

    @Test
    fun `languages compare in every ISO form`() {
        assertTrue(Languages.same("ger", "de"))
        assertTrue(Languages.same("deu", "ger"))
        assertTrue(Languages.same("en", "eng"))
        assertFalse(Languages.same("eng", "deu"))
        assertFalse(Languages.same(null, "deu"))
    }

    @Test
    fun `a remembered choice picks tracks by language, off and back`() {
        val audio = listOf(SourceTrack(1, "English", "eng", "aac", isDefault = true), SourceTrack(2, "Deutsch", "ger", "ac3"))
        val subtitles = listOf(SourceTrack(3, "English", "eng", "srt"), SourceTrack(4, "Deutsch forced", "ger", "srt", forced = true), SourceTrack(5, "Deutsch", "ger", "srt"))
        val german = TrackChoice("deu", "de", subtitlesOff = false)
        assertEquals(2, TrackChooser.audio(german, audio))
        assertEquals(5, TrackChooser.subtitle(german, subtitles))
        assertEquals(TrackChooser.OFF, TrackChooser.subtitle(TrackChoice("eng", null, subtitlesOff = true), subtitles))
        assertNull(TrackChooser.audio(TrackChoice("fra", null, true), audio))
        assertEquals(TrackChoice("deu", "deu", false), TrackChooser.remember(audio, subtitles, 2, 5))
        assertEquals(TrackChoice("eng", null, true), TrackChooser.remember(audio, subtitles, 1, null))
    }

    @Test
    fun `trickplay pictures are found on the right sheet`() {
        val info = TrickplayInfo(width = 320, height = 180, tileWidth = 10, tileHeight = 10, count = 250, intervalMs = 10_000)
        fun place(positionMs: Long) = info.frame(positionMs, 2_500_000)!!.let { Triple(it.sheet, it.column, it.row) }
        assertEquals(Triple(0, 0, 0), place(0))
        assertEquals(Triple(0, 3, 1), place(135_000))
        assertEquals(Triple(0, 9, 9), place(999_999))
        assertEquals(Triple(1, 0, 0), place(1_000_000))
        // Past the end: the last picture.
        assertEquals(Triple(2, 9, 4), place(99_000_000))
    }

    @Test
    fun `sheets the server took over report the number of sheets, and every picture is still found`() {
        // Jellyfin 12.4 "Import tiles": ThumbnailCount is the number of files.
        val info = TrickplayInfo(width = 320, height = 240, tileWidth = 10, tileHeight = 10, count = 6, intervalMs = 10_000)
        val seen = (0L until 5_717_000L step 10_000L).map { info.frame(it, 5_717_000)!! }
        assertEquals(572, seen.size)
        assertEquals(571, seen.dropLast(1).toSet().size)
        assertEquals(5, seen.last().sheet)
        // Also before the running time is known.
        assertEquals(5, info.frame(5_055_000)!!.sheet)
    }

    @Test
    fun `sheets that are not square are read row by row`() {
        val info = TrickplayInfo(width = 320, height = 180, tileWidth = 4, tileHeight = 3, count = 100, intervalMs = 5_000)
        val frame = info.frame(18 * 5_000L, 500_000)!!
        assertEquals(listOf(1, 2, 1), listOf(frame.sheet, frame.column, frame.row))
    }

    @Test
    fun `home network addresses are private, public ones are away`() {
        assertTrue(NetworkLocation.isPrivate(InetAddress.getByName("192.168.1.20")))
        assertTrue(NetworkLocation.isPrivate(InetAddress.getByName("10.0.0.5")))
        assertTrue(NetworkLocation.isPrivate(InetAddress.getByName("fd12:3456::1")))
        assertFalse(NetworkLocation.isPrivate(InetAddress.getByName("93.184.215.14")))
        assertFalse(NetworkLocation.isPrivate(InetAddress.getByName("2606:4700::1")))
    }

    @Test
    fun `the user's language preferences decide when nothing was chosen`() = runBlocking {
        val episode = series().first()
        val user = proxy.jellyfin.user("alex")
        proxy.jellyfin.users[proxy.jellyfin.users.indexOf(user)] = user.copy(audioLanguage = "ger", subtitleLanguage = "eng", subtitleMode = "Always")
        val stream = playback.open(episode.id, 0, profile)
        assertEquals("ger", stream.audioTracks.first { it.index == stream.audioIndex }.language)
        assertEquals("eng", stream.subtitle?.language)
        assertEquals(listOf(1, 2), stream.audioTracks.map { it.index })
        assertEquals(listOf(3, 4), stream.subtitleTracks.map { it.index })
    }

    @Test
    fun `text subtitles come as separate files through the proxy, without a token`() = runBlocking {
        val episode = series().first()
        val stream = playback.open(episode.id, 0, profile, PlayOptions(subtitleIndex = 4))
        assertEquals(4, stream.subtitleIndex)
        val track = stream.subtitle!!
        assertEquals(SubtitleDelivery.EXTERNAL, track.delivery)
        val url = track.deliveryUrl!!
        assertNull(url.queryParameter("api_key"))
        assertEquals(200, client.newCall(Request.Builder().url(url).build()).execute().use { it.code })
        assertFalse(stream.burnedIn)
        assertEquals(null, playback.open(episode.id, 0, profile, PlayOptions(subtitleIndex = TrackChooser.OFF)).subtitleIndex)
    }

    @Test
    fun `image subtitles play directly when the device can, and are burnt in when transcoding`() = runBlocking {
        val episode = series(subtitles = listOf(FakeJellyfin.Track("Subtitle", "pgssub", "ger"))).first()
        val direct = playback.open(episode.id, 0, profile, PlayOptions(subtitleIndex = 3))
        assertEquals(Delivery.DIRECT_PLAY, direct.info.delivery)
        assertEquals(SubtitleDelivery.EMBED, direct.subtitle?.delivery)
        assertFalse(direct.burnedIn)
        // A low quality limit forces a transcode: the picture subtitle is then drawn by the server.
        val transcoded = playback.open(episode.id, 0, profile, PlayOptions(subtitleIndex = 3, maxBitrate = 2_000_000))
        assertEquals(Delivery.TRANSCODE, transcoded.info.delivery)
        assertEquals(SubtitleDelivery.ENCODE, transcoded.subtitle?.delivery)
        assertTrue(transcoded.burnedIn)
        assertEquals(2_000_000, transcoded.maxBitrate)
    }

    @Test
    fun `segments, chapters, trickplay and the next episode load through the proxy`() = runBlocking {
        val episodes = series()
        val first = episodes.first()
        proxy.jellyfin.items[proxy.jellyfin.items.indexOf(first)] = first.copy(trickplay = true, chapters = listOf(FakeJellyfin.Chapter("Start", 0), FakeJellyfin.Chapter("Turn", 9_000_000_000)))
        val extras = playback.extras(first.id)
        assertEquals(proxy.jellyfin.item("Grat").id, extras.seriesId)
        assertEquals(1, extras.season)
        assertEquals(1, extras.episode)
        assertEquals(listOf(0L, 900_000L), extras.chapters.map { it.startMs })
        val trickplay = extras.trickplay.values.single()
        assertEquals(320, trickplay.width)
        assertNotNull(extras.artwork)

        val segments = playback.segments(first.id)
        assertEquals(listOf(SegmentKind.INTRO, SegmentKind.OUTRO), segments.map { it.kind })
        assertEquals(Segment(SegmentKind.INTRO, 1_000, 60_000), segments.first())

        val next = playback.nextEpisode(first.id, extras.seriesId!!)
        assertEquals(episodes[1].id, next?.itemId)
        assertEquals(2, next?.episode)
        assertNull(playback.nextEpisode(episodes.last().id, extras.seriesId!!))
        assertEquals(first.id, playback.previousEpisode(next!!.itemId, extras.seriesId!!)?.itemId)
        assertNull(playback.previousEpisode(episodes.first().id, extras.seriesId!!))

        val sheet = playback.trickplayUrl(first.id, first.id, 320, 0)
        assertEquals(200, client.newCall(Request.Builder().url(sheet).build()).execute().use { it.code })
    }

    @Test
    fun `find subtitles - only with a provider and permission, best first, and downloaded ones appear`() = runBlocking {
        val film = proxy.jellyfin.item("Perihel")
        assertFalse(playback.canFindSubtitles())
        proxy.jellyfin.subtitleProviders += "Open Subtitles"
        assertFalse(playback.canFindSubtitles())
        assertNull(playback.findSubtitles(film.id, "deu"))
        val user = proxy.jellyfin.user("alex")
        proxy.jellyfin.users[proxy.jellyfin.users.indexOf(user)] = user.copy(subtitles = true)
        assertTrue(playback.canFindSubtitles())
        proxy.jellyfin.remoteSubtitles["deu"] = listOf(
            FakeJellyfin.RemoteSubtitle("r1", "Machine", downloads = 900, machine = true),
            FakeJellyfin.RemoteSubtitle("r2", "Often", downloads = 50),
            FakeJellyfin.RemoteSubtitle("r3", "Exact", exact = true),
        )
        val found = playback.findSubtitles(film.id, "deu")!!
        assertEquals(listOf("r3", "r2", "r1"), found.map { it.id })
        assertEquals("Open Subtitles", found.first().provider)
        assertEquals(emptyList<RemoteSubtitle>(), playback.findSubtitles(film.id, "fra"))
        assertTrue(playback.downloadSubtitle(film.id, "r3"))
        assertEquals("deu", playback.open(film.id, 0, profile).subtitleTracks.single().language)
    }

    @Test
    fun `a film has no series, no next episode and no segments`() = runBlocking {
        val film = proxy.jellyfin.films.first { it.name == "Perihel" }
        val extras = playback.extras(film.id)
        assertNull(extras.seriesId)
        assertTrue(playback.segments(film.id).isEmpty())
    }

    @Test
    fun `cinema mode - the intro plugin's titles for a film, in order, none for an episode or without a plugin`() = runBlocking {
        val (film, intro) = proxy.jellyfin.films.take(2)
        val episode = series().first()
        // Any video can be an intro; here a film and an episode stand in for a cinema intro and a trailer.
        val trailer = proxy.jellyfin.episodes("Grat").last()
        assertEquals(emptyList<IntroItem>(), playback.intros(film.id))
        proxy.jellyfin.intros[film.id] = listOf(intro.id, trailer.id)
        assertEquals(listOf(IntroItem(intro.id, intro.name), IntroItem(trailer.id, trailer.name)), playback.intros(film.id))
        proxy.jellyfin.intros[episode.id] = listOf(intro.id)
        assertEquals(emptyList<IntroItem>(), playback.intros(episode.id))
    }
}
