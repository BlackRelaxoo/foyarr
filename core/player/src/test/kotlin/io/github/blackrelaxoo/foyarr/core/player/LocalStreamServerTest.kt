package io.github.blackrelaxoo.foyarr.core.player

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
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Proxy
import java.net.Socket
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The external player's local address (PARITY note): the stream through the one client, behind a
 * proxy that wants its session, with ranges; nothing for other paths, other devices or after stop.
 */
class LocalStreamServerTest {
    private val proxy = FakeProxy().apply { mode = FakeProxy.Mode.CLOUDFLARE_ACCESS }
    private val address = ServerAddress.of(proxy.appUrl)
    private val token = proxy.jellyfin.issueToken("alex")
    private val userId = proxy.jellyfin.user("alex").id
    private val session = MutableServerSession(ServerSession(address, token))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val cookieJar = HostBoundCookieJar(session, InMemoryCookieStorage())
    private val client = FoyarrHttpClient.create(session, cookieJar, identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val playback = JellyfinPlayback(JellyfinApiFactory(client, identity), address, userId, token)
    private val film = proxy.jellyfin.films.first()
    private val bytes = ByteArray(10_000) { (it % 251).toByte() }
    private var server: LocalStreamServer? = null

    @After
    fun tearDown() {
        server?.stop()
        proxy.close()
    }

    private fun relay(): LocalStreamServer {
        // The app signed in at the proxy: the client holds its cookie; the other app never does.
        cookieJar.importFromWebView(proxy.appUrl, "${FakeProxy.SESSION_COOKIE}=${proxy.createSession()}")
        proxy.jellyfin.media[film.name] = bytes
        val stream = runBlocking { playback.open(film.id, 0, DeviceProfiles.external()) }
        assertEquals(Delivery.DIRECT_PLAY, stream.info.delivery)
        return LocalStreamServer(client, stream.url).also { server = it }
    }

    /** A plain HTTP request, as another app would send it: no cookie, no token. No answer is an [IOException]. */
    private fun get(port: Int, path: String, method: String = "GET", range: String? = null, host: String = "127.0.0.1"): Pair<String, ByteArray> {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), 2_000)
            socket.soTimeout = 5_000
            val head = "$method $path HTTP/1.1\r\nHost: 127.0.0.1:$port\r\n" + (range?.let { "Range: $it\r\n" } ?: "") + "\r\n"
            socket.getOutputStream().write(head.toByteArray())
            val all = socket.getInputStream().readBytes()
            val split = String(all, Charsets.ISO_8859_1).indexOf("\r\n\r\n")
            if (split < 0) throw IOException("closed without an answer")
            return String(all, 0, split, Charsets.ISO_8859_1) to all.copyOfRange(split + 4, all.size)
        }
    }

    private fun path(server: LocalStreamServer) = server.url.removePrefix("http://127.0.0.1:${server.port}")

    @Test
    fun `the other app gets the whole file through the proxy, without cookie or token`() {
        val server = relay()
        assertTrue(server.url.startsWith("http://127.0.0.1:"))
        assertFalse(server.url.contains(token))
        assertFalse(server.url.contains(proxy.appUrl.host))
        val (head, body) = get(server.port, path(server))
        assertTrue(head, head.startsWith("HTTP/1.1 200"))
        assertArrayEquals(bytes, body)
        assertFalse("no cookie handed on", head.contains("Set-Cookie", ignoreCase = true))
        // The relay's request carried the proxy session; the other app's did not need one.
        assertTrue(proxy.appRequests.last().headers["Cookie"].orEmpty().contains(FakeProxy.SESSION_COOKIE))
    }

    @Test
    fun `ranges pass through, so the other app can seek`() {
        val server = relay()
        val (head, body) = get(server.port, path(server), range = "bytes=100-199")
        assertTrue(head, head.startsWith("HTTP/1.1 206"))
        assertTrue(head, head.contains("Content-Range: bytes 100-199/10000"))
        assertArrayEquals(bytes.copyOfRange(100, 200), body)
        val (headOnly, empty) = get(server.port, path(server), method = "HEAD")
        assertTrue(headOnly.contains("Content-Length: 10000"))
        assertEquals(0, empty.size)
    }

    @Test
    fun `anything but the random path, other methods and paths outside the stream are refused`() {
        val server = relay()
        assertTrue(get(server.port, "/").first.startsWith("HTTP/1.1 404"))
        assertTrue(get(server.port, "/0123456789abcdef0123456789abcdef/stream").first.startsWith("HTTP/1.1 404"))
        val prefix = path(server).substringBeforeLast('/')
        assertTrue(get(server.port, "$prefix/../../Users/$userId").first.startsWith("HTTP/1.1 404"))
        assertTrue(get(server.port, "$prefix/%2e%2e/%2e%2e/System/Info").first.startsWith("HTTP/1.1 404"))
        assertTrue(get(server.port, path(server), method = "POST").first.startsWith("HTTP/1.1 405"))
    }

    @Test
    fun `nonsense from another app is refused and harms nothing`() {
        val crashes = java.util.concurrent.CopyOnWriteArrayList<Throwable>()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> crashes += e }
        try {
            val server = relay()
            assertTrue(get(server.port, path(server), range = "bytes=0-\u0001").first.startsWith("HTTP/1.1 400"))
            assertTrue(get(server.port, path(server), method = "").first.startsWith("HTTP/1.1 405"))
            assertTrue(get(server.port, path(server)).first.startsWith("HTTP/1.1 200"))
            assertEquals(emptyList<Throwable>(), crashes.toList())
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
    }

    @Test
    fun `only the device itself can connect`() {
        val server = relay()
        val outside = NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
        if (outside == null) return // no network address in this test machine; the loopback binding is checked by the next line
        try {
            get(server.port, path(server), host = outside.hostAddress!!)
            fail("reachable from ${"another address"}")
        } catch (_: IOException) {
        }
    }

    @Test
    fun `after stop the address is gone`() {
        val server = relay()
        assertTrue(get(server.port, path(server)).first.startsWith("HTTP/1.1 200"))
        server.stop()
        assertThrows(IOException::class.java) { get(server.port, path(server)) }
    }

    /** Java lets go of the address a moment after [LocalStreamServer.stop]: a connection may still come in, but nothing is handed out. */
    @Test
    fun `in the moment of stopping nothing is handed out`() {
        repeat(300) { n ->
            val server = LocalStreamServer(client, proxy.appUrl)
            // Every other time the server is already waiting for connections.
            if (n % 2 == 0) Thread.sleep(1)
            server.stop()
            assertThrows(IOException::class.java) { get(server.port, path(server)) }
        }
    }
}
