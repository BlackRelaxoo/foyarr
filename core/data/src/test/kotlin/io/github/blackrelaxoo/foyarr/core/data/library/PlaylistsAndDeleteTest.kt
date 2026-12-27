package io.github.blackrelaxoo.foyarr.core.data.library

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
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Milestone 3, phase C: playlists, deleting from the server and online trailers, against the fake Jellyfin. */
class PlaylistsAndDeleteTest {
    private val proxy = FakeProxy()
    private val jellyfin get() = proxy.jellyfin
    private val address = ServerAddress.of(proxy.appUrl)
    private val session = MutableServerSession(ServerSession(address))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val apis = JellyfinApiFactory(client, identity)

    private fun library(user: String) = SdkLibraryRepository(apis, address, jellyfin.user(user).id, jellyfin.issueToken(user))

    @After
    fun tearDown() = proxy.close()

    @Test
    fun `playlists - only those this profile may change, created, added to, played in their order`() = runBlocking {
        jellyfin.generate(films = 6, seed = 3)
        val films = jellyfin.items.filter { it.type == "Movie" }
        val alex = jellyfin.user("alex").id
        jellyfin.items += FakeJellyfin.Item(id = "b".repeat(32), name = "Someone else's", type = "Playlist", owner = "0".repeat(32), images = emptySet())
        jellyfin.items += FakeJellyfin.Item(id = "c".repeat(32), name = "Shared with Alex", type = "Playlist", owner = "0".repeat(32), editors = setOf(alex), images = emptySet())
        val library = library("alex")

        val id = library.createPlaylist("Friday", listOf(films[2].id))
        assertNotNull(id)
        assertTrue(library.addToPlaylist(id!!, listOf(films[0].id)))
        assertEquals(listOf("Friday", "Shared with Alex"), library.playlists()!!.map { it.name })
        assertEquals(2, library.playlists()!!.first().count)

        val details = library.details(id)!!
        assertEquals(ItemKind.PLAYLIST, details.item.kind)
        assertEquals(listOf(films[2].id, films[0].id), details.members.map { it.id })
    }

    @Test
    fun `delete - only where Jellyfin allows it, and the item is gone`() = runBlocking {
        jellyfin.generate(films = 3, seed = 3)
        val alex = jellyfin.user("alex").id
        val film = jellyfin.items.first { it.type == "Movie" }
        val other = jellyfin.items.last { it.type == "Movie" }
        jellyfin.items[jellyfin.items.indexOf(film)] = film.copy(deletableBy = setOf(alex))
        val library = library("alex")
        assertTrue(library.details(film.id)!!.item.canDelete)
        assertFalse(library.details(other.id)!!.item.canDelete)
        assertFalse(library.delete(other.id))
        assertTrue(library.delete(film.id))
        assertNull(library.details(film.id))
    }

    @Test
    fun `online trailers - web addresses only`() = runBlocking {
        jellyfin.generate(films = 1, seed = 3)
        val film = jellyfin.items.first { it.type == "Movie" }
        jellyfin.items[jellyfin.items.indexOf(film)] = film.copy(onlineTrailers = listOf("Trailer" to "https://www.youtube.com/watch?v=abc", "Odd" to "javascript:alert(1)"))
        assertEquals(listOf(OnlineTrailer("Trailer", "https://www.youtube.com/watch?v=abc")), library("alex").details(film.id)!!.onlineTrailers)
    }

    @Test
    fun `screensaver - pictures only, unwatched if asked, an age limit leaves out unrated titles`() = runBlocking {
        fun film(id: Char, name: String, rating: String?, backdrop: Boolean = true) =
            FakeJellyfin.Item(id = id.toString().repeat(32), name = name, officialRating = rating, images = if (backdrop) setOf("Primary", "Backdrop") else setOf("Primary"))
        jellyfin.items += listOf(film('1', "Kids", "FSK-0"), film('2', "Teens", "FSK-12"), film('3', "Adults", "FSK-18"), film('4', "Unrated", null), film('5', "No picture", "FSK-0", backdrop = false))
        jellyfin.setData("alex", "Teens") { it.copy(played = true) }
        val library = library("alex")
        val ours = setOf("Kids", "Teens", "Adults", "Unrated", "No picture")
        suspend fun names(unwatched: Boolean, age: Int?) = library.screensaver(unwatched, age)!!.map { it.name }.filter { it in ours }.toSet()

        assertEquals(setOf("Kids", "Teens", "Adults", "Unrated"), names(false, null))
        assertEquals(setOf("Kids", "Teens"), names(false, 12))
        assertEquals(setOf("Kids"), names(true, 12))
        assertTrue(library.screensaver(false, null)!!.all { it.backdrop != null })
    }
}
