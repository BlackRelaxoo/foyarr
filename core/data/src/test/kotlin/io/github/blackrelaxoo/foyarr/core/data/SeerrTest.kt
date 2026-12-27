package io.github.blackrelaxoo.foyarr.core.data

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.seerr.AskedFor
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrArrivals
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrCheck
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrClient
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrConfig
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrRequest
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrStatus
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrStore
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSeerr
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** IDEAS C5 against a fake Jellyseerr built after its source, in the open and behind the fake proxy. */
class SeerrTest {
    private val seerr = FakeSeerr()
    private val proxy = FakeProxy().also { it.upstream = seerr::handle }
    // Jellyfin's token is in use on the same host name, on another port.
    private val session = MutableServerSession(ServerSession(ServerAddress.parse("https://localhost:1")!!, "jellyfin-token"))
    private val cookies = HostBoundCookieJar(session, InMemoryCookieStorage())
    private val client = FoyarrHttpClient.create(session, cookies, ClientIdentity("Foyarr", "test", "TV", "dev1"), ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val sam = "4a1c1f5e8b2d4c7e9f0a1b2c3d4e5f60"
    private val config = SeerrConfig(ServerAddress.parse(proxy.appUrl.toString())!!, seerr.apiKey)

    init {
        seerr.users[sam] = 7
    }

    @After fun close() = proxy.close()

    private fun client(key: String = seerr.apiKey, user: String = sam, signIn: suspend (HttpUrl) -> Boolean = { false }) =
        SeerrClient(client, config.copy(apiKey = key), user, "de", signIn)

    @Test
    fun `the check tells a wrong key, no Jellyseerr and a proxy apart`() = runBlocking {
        assertEquals(SeerrCheck.OK, client().check())
        assertEquals(SeerrCheck.WRONG_KEY, client(key = "nope").check())
        proxy.upstream = proxy.jellyfin::handle
        assertEquals(SeerrCheck.NOT_SEERR, client().check())
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        assertEquals(SeerrCheck.PROXY, client().check())
        proxy.close()
        assertEquals(SeerrCheck.UNREACHABLE, client().check())
    }

    @Test
    fun `search, request as the person, and the note when it arrives`() = runBlocking {
        val found = client().search("sternwarte")!!
        assertEquals("people are left out", listOf("Sternwarte", "Sternwarte: Die Serie"), found.map { it.name })
        assertEquals(listOf(2026, 2025), found.map { it.year })
        assertEquals("de", seerr.received.last().url.queryParameter("language"))

        assertEquals(SeerrRequest.SENT, client().request(found[1]))
        assertEquals(listOf(FakeSeerr.Asked(7, "tv", 9002, allSeasons = true)), seerr.requests.toList())
        assertEquals(SeerrRequest.ALREADY, client().request(found[1]))
        assertEquals(SeerrStatus.REQUESTED, client().search("sternwarte")!![1].status)

        val store = SeerrStore(MapStore())
        store.updateAsked(sam) { listOf(AskedFor(SeerrKind.SERIES, 9002, "Sternwarte: Die Serie", 0)) }
        val arrivals = SeerrArrivals(store, sam, client(), clock = { 1 })
        arrivals.check()
        assertFalse(store.asked.value.getValue(sam).single().arrived)
        seerr.titles[1].status = 4
        arrivals.check()
        assertTrue("part of a series counts", store.asked.value.getValue(sam).single().arrived)
    }

    @Test
    fun `a declined request is told, a server that does not answer changes nothing`() = runBlocking {
        val store = SeerrStore(MapStore())
        store.updateAsked(sam) { listOf(AskedFor(SeerrKind.FILM, 9001, "Sternwarte", 0)) }
        seerr.titles[0].status = 2
        seerr.titles[0].requestStatus = 3
        SeerrArrivals(store, sam, client(key = "nope"), clock = { 1 }).check()
        assertFalse(store.asked.value.getValue(sam).single().declined)
        SeerrArrivals(store, sam, client(), clock = { 1 }).check()
        assertTrue(store.asked.value.getValue(sam).single().declined)
    }

    @Test
    fun `nobody asks in somebody else's name`() = runBlocking {
        val title = client().search("sternwarte")!!.first()
        assertEquals(SeerrRequest.NO_USER, client(user = "00000000000000000000000000000009").request(title))
        assertTrue(seerr.requests.isEmpty())
        seerr.forbidden += 7
        assertEquals(SeerrRequest.NOT_ALLOWED, client().request(title))
        seerr.forbidden.clear()
        seerr.old = true
        assertEquals("older versions list their users", SeerrRequest.SENT, client().request(title))
        assertEquals(7, seerr.requests.single().userId)
    }

    @Test
    fun `the trends of one kind or mixed, without people, also from an older version`() = runBlocking {
        seerr.trending += listOf("movie" to 1, "person" to 2, "tv" to 3, "movie" to 4)
        for (old in listOf(false, true)) {
            seerr.old = old
            assertEquals(listOf(SeerrKind.FILM to 1, SeerrKind.SERIES to 3, SeerrKind.FILM to 4), client().trending(null, 1)!!.titles)
            assertEquals(listOf(SeerrKind.FILM to 1, SeerrKind.FILM to 4), client().trending(SeerrKind.FILM, 1)!!.titles)
            assertEquals(listOf(SeerrKind.SERIES to 3), client().trending(SeerrKind.SERIES, 1)!!.titles)
        }
        assertNull("a wrong key is no empty list", client(key = "nope").trending(null, 1))
    }

    @Test
    fun `Jellyfin's token never reaches Jellyseerr, and the key never leaves it`() = runBlocking {
        client().search("sternwarte")
        assertTrue(seerr.received.all { it.headers["Authorization"] == null && it.headers["X-Api-Key"] == seerr.apiKey })
        proxy.mode = FakeProxy.Mode.REDIRECT_ONLY
        assertNull(client().search("sternwarte"))
        assertTrue("no redirect is followed", proxy.loginRequests.isEmpty())
        assertFalse(config.toString().contains(seerr.apiKey))
    }

    @Test
    fun `behind the proxy one silent sign-in is enough, also after the session expired`() = runBlocking {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        var signIns = 0
        val behind = client { url ->
            signIns++
            cookies.importFromWebView(url, "${FakeProxy.SESSION_COOKIE}=${proxy.createSession()}")
            true
        }
        assertEquals(2, behind.search("sternwarte")!!.size)
        assertEquals(2, behind.search("sternwarte")!!.size)
        assertEquals(1, signIns)
        proxy.expireSessions()
        assertEquals(2, behind.search("sternwarte")!!.size)
        assertEquals(2, signIns)
        seerr.trending += "movie" to 1
        proxy.expireSessions()
        assertEquals("the trends too", 1, behind.trending(null, 1)!!.titles.size)
        assertEquals(3, signIns)
        proxy.expireSessions()
        assertNull("the proxy wants a person: no endless tries", client().search("sternwarte"))
    }

    @Test
    fun `the address and key survive a restart, per server`() {
        val secrets = MapStore()
        SeerrStore(secrets).save("one", config)
        val again = SeerrStore(secrets)
        assertEquals(config, again.configs.value["one"])
        again.save("one", null)
        assertTrue(SeerrStore(secrets).configs.value.isEmpty())
    }

    private class MapStore : SecretStore {
        private val map = HashMap<String, ByteArray>()
        override fun get(name: String) = map[name]
        override fun put(name: String, value: ByteArray) { map[name] = value }
        override fun remove(name: String) { map.remove(name) }
    }
}
