package io.github.blackrelaxoo.foyarr.core.data.music

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.library.SdkLibraryRepository
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeMusic
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Music and photos against a server that answers like Jellyfin 12, behind the fake proxy. */
class MusicTest {
    private val proxy = FakeProxy()
    private val address = ServerAddress.of(proxy.appUrl)
    private val user = proxy.jellyfin.user("demo").id
    private val token = proxy.jellyfin.issueToken("demo")
    private val fake = FakeMusic(proxy.jellyfin.serverId).fill()
    private val apis = MutableServerSession(ServerSession(address, token)).let { session ->
        val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
        JellyfinApiFactory(
            FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
                .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build(),
            identity,
        )
    }
    private val music = SdkMusicLibrary(apis, address, user, token)

    @After
    fun tearDown() = proxy.close()

    @Test
    fun `found only where the server has it`() = runBlocking<Unit> {
        assertEquals(MusicAndPhotos(music = false, photos = false), music.available())
        proxy.jellyfin.music = fake
        proxy.jellyfin.addPhotos()
        assertEquals(MusicAndPhotos(music = true, photos = true), music.available())
        proxy.jellyfin.items.removeIf { it.type == "Photo" }
        assertEquals("home videos alone are no photos", false, music.available()!!.photos)
        proxy.jellyfin.unreachable = true
        assertNull("no answer is not a no", music.available())
        proxy.jellyfin.unreachable = false
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        assertThrows(ProxyExpiredException::class.java) { runBlocking { music.available() } }
        assertThrows(ProxyExpiredException::class.java) { runBlocking { music.page() } }
        assertThrows(ProxyExpiredException::class.java) { runBlocking { music.lyrics(fake.tracks[0].id) } }
    }

    @Test
    fun `the page has its rows`() = runBlocking<Unit> {
        proxy.jellyfin.music = fake
        fake.favorites += listOf("$user/${fake.album("Im Flug").id}", "$user/${fake.artist("Kolibri").id}", "$user/${fake.track("Lanterns").id}")
        fake.playCounts["$user/${fake.track("Undertow").id}"] = 3
        fake.playCounts["$user/${fake.track("Undertow 9").id}"] = 7
        val page = music.page()!!
        assertEquals(listOf("Nachtstücke", "Low Tide"), page.recentAlbums.map { it.name })
        assertEquals("Signal and Moss", page.newAlbums.first().name)
        assertEquals("Static Garden", page.newAlbums.first().artist)
        assertEquals(listOf("Im Flug"), page.favoriteAlbums.map { it.name })
        assertEquals(listOf("Kolibri"), page.favoriteArtists.map { it.name })
        assertEquals(listOf("Lanterns"), page.favoriteSongs.map { it.name })
        assertEquals(listOf("Undertow 9", "Undertow"), page.mostPlayed.map { it.name })
        assertEquals(listOf(true, true), page.playlists.map { it.audio })
        assertEquals(listOf(ItemKind.MUSIC_GENRE), page.genres.map { it.kind }.distinct())
        assertEquals(12, page.discover.size)
        proxy.jellyfin.failingPaths = setOf("/Artists")
        assertTrue("one broken row does not take the page", music.page()!!.let { it.favoriteArtists.isEmpty() && it.newAlbums.isNotEmpty() })
    }

    @Test
    fun `songs by their ids, in the order that was asked for`() = runBlocking<Unit> {
        proxy.jellyfin.music = fake
        val (first, second, third) = fake.tracks.map { it.id }
        assertEquals(listOf(third, first, third, second), music.songs(listOf(third, first, third, second))!!.map { it.id })
        // More than fit into one address; the fake has fewer songs, so they repeat.
        val many = (0 until 250).map { fake.tracks[it % fake.tracks.size].id }
        assertEquals(many, music.songs(many)!!.map { it.id })
        assertTrue(music.songs(emptyList())!!.isEmpty())
        proxy.jellyfin.unreachable = true
        assertNull("no answer is not an empty list", music.songs(listOf(first)))
    }

    @Test
    fun `complete lists, page by page`() = runBlocking<Unit> {
        proxy.jellyfin.music = fake
        suspend fun first(list: MusicList, sort: MusicSort = MusicSort.NAME) = music.list(list, sort, false, 0, 2)!!.let { page -> page.items.map { it.name } to page.total }
        assertEquals(listOf("Kolibri", "Mondlicht Trio") to 6, first(MusicList.ARTISTS))
        assertEquals(6, first(MusicList.ALBUM_ARTISTS).second)
        assertEquals(listOf("Blaue Stunde", "Harbour Lights") to 12, first(MusicList.ALBUMS))
        assertEquals(listOf("Signal and Moss", "Overgrown") to 12, first(MusicList.ALBUMS, MusicSort.YEAR))
        assertEquals(2, first(MusicList.PLAYLISTS).second)
        assertEquals(listOf("Electronic", "Folk") to 4, first(MusicList.GENRES))
        val (songs, total) = music.songs(MusicSort.NAME, false, 8, 3)!!
        assertEquals(3 to 96, songs.size to total)
    }

    @Test
    fun `album, artist, playlist and genre`() = runBlocking<Unit> {
        proxy.jellyfin.music = fake
        val album = music.details(fake.album("Low Tide").id)!!
        assertEquals((1..8).toList(), album.songs.map { it.track })
        val song = album.songs[3]
        assertEquals("Velvet Harbour, Nora Lindqvist", song.artist)
        assertEquals("flac" to 44_100, song.codec to song.sampleRate)
        assertEquals("the album's cover", album.item.id, song.cover!!.itemId)
        assertTrue(album.songs[0].hasLyrics)
        val nora = music.details(fake.artist("Nora Lindqvist").id)!!
        assertEquals(listOf("Second Skin", "Winterlicht"), nora.albums.map { it.name })
        assertEquals(listOf("Low Tide"), nora.appearsOn.map { it.name })
        assertEquals(17, nora.songs.size)
        assertEquals("in its own order", fake.playlists[0].tracks, music.details(fake.playlists[0].id)!!.songs.map { it.id })
        val genre = music.list(MusicList.GENRES, MusicSort.NAME, false, 0, 1)!!.items.single()
        assertEquals(4, music.details(genre.id)!!.albums.size)
        assertEquals(32, music.shuffled(genre)!!.size)
        assertEquals("the song itself first", song.id, music.instantMix(song.id)!!.first().id)
        assertEquals(96, music.shuffled()!!.size)
    }

    @Test
    fun `lyrics with times, without, and none`() = runBlocking<Unit> {
        proxy.jellyfin.music = fake
        assertEquals(LyricLine("the water learns our names", 4_000), music.lyrics(fake.tracks[0].id)!![1])
        assertTrue(music.lyrics(fake.tracks[1].id)!!.all { it.startMs == null })
        assertEquals(emptyList<LyricLine>(), music.lyrics(fake.tracks[2].id))
        proxy.jellyfin.unreachable = true
        assertNull(music.lyrics(fake.tracks[0].id))
    }

    @Test
    fun `search and favourites`() = runBlocking<Unit> {
        proxy.jellyfin.music = fake
        val found = music.search(" kolibri ")!!
        assertEquals(listOf("Kolibri") to listOf("Kolibri"), found.albums.map { it.name } to found.artists.map { it.name })
        assertTrue(music.search("undertow")!!.songs.isNotEmpty())
        val id = fake.track("Undertow").id
        assertTrue(music.setFavorite(id, true))
        assertEquals(listOf("Undertow"), music.songs(MusicSort.NAME, true, 0, 10)!!.first.map { it.name })
        assertTrue(music.setFavorite(id, false))
        assertEquals(0, music.songs(MusicSort.NAME, true, 0, 10)!!.second)
    }

    @Test
    fun `photos of a library, of an album, by date`() = runBlocking<Unit> {
        proxy.jellyfin.addPhotos()
        val library = SdkLibraryRepository(apis, address, user, token)
        val all = library.photos(FakeJellyfin.PHOTO_LIBRARY, recursive = true)!!
        assertEquals(10 to "Garden 1", all.size to all.first().name)
        assertTrue(all.all { it.kind == ItemKind.PHOTO && it.poster != null })
        val album = proxy.jellyfin.item("City at Night")
        assertEquals(listOf(1, 2, 3, 4).map { "City at Night $it" }, library.photos(album.id, recursive = false)!!.map { it.name })
    }
}
