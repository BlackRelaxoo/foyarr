package io.github.blackrelaxoo.foyarr.core.network

import io.github.blackrelaxoo.foyarr.core.network.ProxyChallenge.NetBird.Kind
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallenge.NetBird.Method
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeNetBird
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Behind NetBird's reverse proxy: every kind of request with a session, with a header, and after the session ended. */
class NetBirdNetworkTest {
    private val proxy = FakeProxy().apply { mode = FakeProxy.Mode.NETBIRD }
    private val netBird = proxy.netBird
    private var session = ServerSession(ServerAddress.of(proxy.appUrl), accessToken = proxy.jellyfin.issueToken("demo"))
    private val cookieJar = HostBoundCookieJar({ session }, InMemoryCookieStorage())
    private val identity = ClientIdentity("Foyarr", "0.6.0-test", "Test TV", "device-1")
    private val client = FoyarrHttpClient.create({ session }, cookieJar, identity, ProxySessionMonitor(), "Foyarr/test").newBuilder()
        .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager)
        .proxy(Proxy.NO_PROXY)
        .build()

    /** One of each: what the API, Coil, Media3 and the subtitles ask for. */
    private val film = proxy.jellyfin.films.first().id
    private val requests = mapOf(
        "API" to "/Users/Me",
        "image" to "/Items/$film/Images/Primary",
        "video" to "/Videos/$film/stream?static=true",
        "HLS" to "/videos/$film/master.m3u8",
        "SyncPlay" to "/SyncPlay/List",
        "clock for SyncPlay" to "/GetUtcTime",
    )

    @After
    fun tearDown() = proxy.close()

    private fun get(path: String): Int = client.newCall(Request.Builder().url(proxy.appUrl.resolve(path)!!).build()).execute().use { it.code }

    private fun signIn() = cookieJar.importFromWebView(proxy.appUrl, "${FakeNetBird.SESSION_COOKIE}=${proxy.createSession()}")

    private fun challenge(path: String): ProxyChallenge.NetBird {
        try {
            get(path)
        } catch (e: ProxyChallengeException) {
            return e.challenge as ProxyChallenge.NetBird
        }
        fail("$path: no challenge")
        error("unreachable")
    }

    private fun socket(): Result<List<String>> = runCatching {
        runBlocking {
            withTimeout(10_000) {
                val seen = mutableListOf<String>()
                try {
                    ServerSocket(client, identity).connect(session).collect { seen.add(it.toString()); throw Enough() }
                } catch (_: Enough) {
                }
                seen
            }
        }
    }

    private class Enough : RuntimeException()

    private fun probe(dns: Dns? = null, address: ServerAddress = session.address) = runBlocking {
        val used = if (dns == null) client else client.newBuilder().dns(dns).build()
        ServerProbe(used).probe(address)
    }

    @Test
    fun `every kind of request goes through with the session, and none after a day`() {
        signIn()
        requests.forEach { (kind, path) -> assertTrue("$kind: ${get(path)}", get(path) < 400) }
        assertTrue(socket().getOrThrow().isNotEmpty())
        for (methods in listOf(setOf(Method.PASSWORD), setOf(Method.OIDC))) {
            netBird.methods = methods.map { FakeNetBird.Method.valueOf(it.name) }.toSet()
            netBird.expireSessions()
            requests.forEach { (kind, path) ->
                val expected = if (methods == setOf(Method.OIDC)) Kind.REDIRECT else Kind.LOGIN_PAGE
                assertEquals(kind, expected, challenge(path).kind)
            }
            assertTrue(socket().exceptionOrNull() is SocketRefusedException)
        }
        assertTrue("nothing goes to the login host by itself", proxy.loginRequests.isEmpty())
    }

    @Test
    fun `every kind of request goes through with a header alone, and NetBird keeps it to itself`() {
        netBird.methods = setOf(FakeNetBird.Method.HEADER)
        val arrived = mutableListOf<String?>()
        proxy.upstream = { request -> synchronized(arrived) { arrived += request.headers[netBird.headerName] }; proxy.jellyfin.handle(request) }
        session = session.copy(customHeaders = listOf(CustomHeader(netBird.headerName, netBird.headerValues.first())))
        requests.forEach { (kind, path) -> assertTrue(kind, get(path) < 400) }
        assertTrue(socket().getOrThrow().isNotEmpty())
        assertTrue(arrived.size > requests.size && arrived.all { it == null })
        assertTrue(probe() is ProbeResult.Jellyfin)
    }

    @Test
    fun `a header that is not right, and too many of them, are told apart from Jellyfin's own refusal`() {
        netBird.methods = setOf(FakeNetBird.Method.HEADER)
        session = session.copy(customHeaders = listOf(CustomHeader(netBird.headerName, "wrong")))
        assertEquals(Kind.HEADER_REJECTED, challenge("/Users/Me").kind)
        repeat(6) { runCatching { get("/Users/Me") } }
        assertEquals(Kind.TOO_MANY_ATTEMPTS, challenge("/Users/Me").kind)
        // Jellyfin's 401 for an old token stays what it was.
        proxy.mode = FakeProxy.Mode.NONE
        session = session.copy(accessToken = "old")
        assertEquals(401, get("/Users/Me"))
    }

    @Test
    fun `the methods of the page are known, also when it is sent compressed`() {
        netBird.methods = setOf(FakeNetBird.Method.PIN, FakeNetBird.Method.OIDC, FakeNetBird.Method.PASSWORD)
        assertEquals(setOf(Method.PIN, Method.OIDC, Method.PASSWORD), challenge("/Users/Me").methods)
        val page = "<html><script>x={\"methods\":{\"pin\":\"pin\"}}</script><script src=\"/__netbird__/a.js\"></script>" + "<!-- long -->".repeat(9_000) + "</html>"
        val packed = okio.Buffer().also { raw -> okio.GzipSink(raw).let { gzip -> gzip.write(okio.Buffer().writeUtf8(page), page.length.toLong()); gzip.close() } }
        val challenge = ProxyChallengeDetector.detect(response(401, "text/html", packed.readByteArray(), "Content-Encoding" to "gzip"))
        assertEquals(setOf(Method.PIN), (challenge as ProxyChallenge.NetBird).methods)
    }

    @Test
    fun `other pages and other plain answers are not NetBird's`() {
        val pangolin = ProxyChallengeDetector.detect(response(401, "text/html", "<html>Sign in</html>".toByteArray()))
        assertTrue(pangolin is ProxyChallenge.OtherProxy)
        assertNull(ProxyChallengeDetector.detect(response(401, "text/plain", "Unauthorized".toByteArray())))
        assertNull(ProxyChallengeDetector.detect(response(401, "text/plain", "Token expired".toByteArray(), "X-Content-Type-Options" to "nosniff")))
        assertNull(ProxyChallengeDetector.detect(response(403, "text/plain", "Forbidden".toByteArray(), "X-Content-Type-Options" to "nosniff")))
        val cloudflare = "https://team.cloudflareaccess.com/cdn-cgi/access/login/example.com?redirect_uri=https%3A%2F%2Fnb.example.com%2Fapi%2Freverse-proxy%2Fcallback"
        assertTrue(ProxyChallengeDetector.detect(response(302, "text/html", ByteArray(0), "Location" to cloudflare)) is ProxyChallenge.CloudflareAccess)
    }

    @Test
    fun `an address only for devices inside NetBird is explained`() {
        assertEquals(UnreachableReason.HOST_NOT_FOUND, reason("media.example.com") { throw UnknownHostException() })
        assertEquals(UnreachableReason.PRIVATE_NETWORK, reason("jellyfin.netbird.cloud") { throw UnknownHostException() })
        assertTrue(PrivateNetwork.isInside("media.example.com") { listOf(InetAddress.getByAddress(byteArrayOf(100, 90, 1, 2))) })
        assertFalse(PrivateNetwork.isInside("media.example.com") { listOf(InetAddress.getByAddress(byteArrayOf(100, 10, 1, 2))) })
        assertFalse(PrivateNetwork.isInside("media.example.com") { listOf(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 2))) })
    }

    @Test
    fun `a rule that keeps the TV out counts for the server, not for one path`() {
        netBird.forbidden = true
        assertEquals(403, get("/Users/Me"))
        assertEquals(Kind.FORBIDDEN, ((probe() as ProbeResult.ProxySignInRequired).challenge as ProxyChallenge.NetBird).kind)
        netBird.forbidden = false
        netBird.netBirdOnly = true
        assertEquals(Kind.NOT_FOUND, challenge("/Users/Me").kind)
    }

    @Test
    fun `NetBird's page while Jellyfin restarts is no sign-in`() {
        signIn()
        proxy.upstream = { MockResponse.Builder().code(502).addHeader("Content-Type", "text/html").body("<script src=\"/__netbird__/a.js\"></script>").build() }
        assertEquals(502, get("/Users/Me"))
        assertFalse(probe() is ProbeResult.ProxySignInRequired)
    }

    private fun reason(host: String, dns: Dns) = (probe(dns, ServerAddress.parse("https://$host")!!) as ProbeResult.Unreachable).reason

    private fun response(code: Int, type: String, body: ByteArray, vararg headers: Pair<String, String>) = Response.Builder()
        .request(Request.Builder().url("https://media.example.com/System/Info/Public").build())
        .protocol(Protocol.HTTP_1_1).code(code).message("")
        .addHeader("Content-Type", type)
        .apply { headers.forEach { (name, value) -> addHeader(name, value) } }
        .body(body.toResponseBody(type.toMediaType()))
        .build()
}
