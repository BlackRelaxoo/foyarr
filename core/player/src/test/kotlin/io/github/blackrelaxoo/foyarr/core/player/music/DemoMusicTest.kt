package io.github.blackrelaxoo.foyarr.core.player.music

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.AccountResult
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.SdkJellyfinAccounts
import io.github.blackrelaxoo.foyarr.core.data.music.MusicList
import io.github.blackrelaxoo.foyarr.core.data.music.MusicSort
import io.github.blackrelaxoo.foyarr.core.data.music.SdkMusicLibrary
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
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Music against a real Jellyfin, the public demo server. Only with `FOYARR_DEMO=1` (not in CI); changes nothing there. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@ConscryptMode(ConscryptMode.Mode.OFF)
class DemoMusicTest {
    private fun OkHttpClient.start(url: String): Pair<Int, String> =
        newCall(Request.Builder().url(url).header("Range", "bytes=0-2047").build()).execute().use { it.code to it.body.source().readByteString(minOf(it.body.contentLength().takeIf { n -> n > 0 } ?: 16, 16)).utf8() }

    @Test
    fun `lists, details, mix, search and streams of a real server`() = runBlocking {
        assumeTrue("set FOYARR_DEMO=1 to run against demo.jellyfin.org", System.getenv("FOYARR_DEMO") == "1")
        val address = ServerAddress.parse("https://demo.jellyfin.org/stable")!!
        val identity = ClientIdentity("Foyarr", "test", "Test", "foyarr-demo-test")
        val session = MutableServerSession(ServerSession(address))
        val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        val apis = JellyfinApiFactory(client, identity)
        val accounts = SdkJellyfinAccounts(apis, address)
        val user = (accounts.signIn("demo", "") as AccountResult.Success).value
        try {
            session.set(ServerSession(address, user.token))
            val music = SdkMusicLibrary(apis, address, user.id, user.token)
            println("Sections: ${music.available()}")
            assumeTrue("the demo server has no music right now", music.available()!!.music)
            val page = music.page()!!
            println("Page: recent ${page.recentAlbums.size}, new ${page.newAlbums.size}, played ${page.mostPlayed.size}, playlists ${page.playlists.size}, genres ${page.genres.map { it.name }}")
            for (list in MusicList.entries) println("$list: " + music.list(list, MusicSort.NAME, false, 0, 3)!!.let { found -> "${found.total} ${found.items.map { "${it.name}/${it.kind}" }}" })
            val album = music.details(page.newAlbums.first().id)!!
            println("Album: ${album.item.name} by ${album.item.artist}, ${album.songs.size} songs, first ${album.songs.first()}")
            val song = album.songs.first()
            song.artists.firstOrNull()?.let { println("Artist: " + music.details(it.id)!!.let { found -> "${found.item.name}, ${found.albums.size} albums, ${found.songs.size} songs" }) }
            page.genres.firstOrNull()?.let { println("Genre: " + music.details(it.id)!!.let { found -> "${found.item.kind}, ${found.albums.size} albums, ${found.songs.size} songs" }) }
            assertTrue(music.instantMix(song.id)!!.isNotEmpty())
            assertTrue(music.shuffled()!!.isNotEmpty())
            assertNotNull(music.lyrics(song.id))
            assertTrue(music.search(album.item.name)!!.albums.any { it.id == album.item.id })

            val streams = MusicStreams(address, JellyfinPlayback(apis, address, user.id, user.token), { TestCaps.box })
            val file = client.start(streams.mediaItem(song, convert = false, uid = 1).localConfiguration!!.uri.toString())
            println("File: ${file.first}, direct ${streams.direct(song)}")
            assertTrue(file.first in 200..206)
            val converted = streams.resolveDataSpec(DataSpec(Uri.parse("foyarr-song://${song.id}")))
            val playlist = client.start(converted.uri.toString())
            println("Converted: ${playlist.first} ${playlist.second.lines().first()}")
            assertEquals("#EXTM3U", playlist.second.lines().first())
        } finally {
            accounts.signOut(user.token)
        }
    }
}
