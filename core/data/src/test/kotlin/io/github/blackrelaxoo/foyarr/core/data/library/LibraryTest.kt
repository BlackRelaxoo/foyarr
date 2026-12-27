package io.github.blackrelaxoo.foyarr.core.data.library

import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LibraryTest {
    private val proxy = FakeProxy()
    private val address = ServerAddress.of(proxy.appUrl)
    private val session = MutableServerSession(ServerSession(address))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val apis = JellyfinApiFactory(client, identity)

    private fun library(user: String) = SdkLibraryRepository(apis, address, proxy.jellyfin.user(user).id, proxy.jellyfin.issueToken(user))

    @After
    fun tearDown() = proxy.close()

    @Test
    fun `two profiles keep separate progress and last watched`() = runBlocking {
        proxy.jellyfin.setPosition("alex", "Perihel", 15_000_000_000)
        val alex = library("alex")
        val demo = library("demo")

        val films = alex.homeRow(RowSpec.RecentFilms, 0)!!
        assertEquals(setOf("Nordlicht", "Perihel"), films.map { it.name }.toSet())
        assertEquals(15_000_000_000, films.first { it.name == "Perihel" }.positionTicks)
        assertTrue(films.all { it.poster != null && it.backdrop != null && it.logo != null })
        assertEquals(listOf("Perihel"), alex.homeRow(RowSpec.ContinueWatching, 0)!!.map { it.name })
        assertEquals(0, demo.homeRow(RowSpec.RecentFilms, 0)!!.first { it.name == "Perihel" }.positionTicks)
        assertEquals(emptyList<MediaItem>(), demo.homeRow(RowSpec.ContinueWatching, 0))

        val last = alex.lastWatched()!!
        assertEquals("Perihel", last.name)
        assertEquals((37_800_000_000 - 15_000_000_000) / 10_000, last.remainingMs)
        assertTrue(last.backdrop.toString().contains("/Images/"))
        assertNull(demo.lastWatched())
    }

    @Test
    fun `an expired proxy session is reported, not swallowed`() = runBlocking {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        try {
            library("alex").homeRow(RowSpec.ContinueWatching, 0)
            fail("expected ProxyExpiredException")
        } catch (_: ProxyExpiredException) {
        }
    }
}
