package io.github.blackrelaxoo.foyarr.core.network

import java.net.InetAddress
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.tls.HandshakeCertificates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * The phase 1 network acceptance tests against a fake proxy: no proxy, Cloudflare Access before
 * and after sign-in, expired session, other proxies and unreachable servers. Cookie and header
 * isolation is checked with a second server on a different host name (127.0.0.1 vs localhost).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkLayerTest {
    private lateinit var proxy: FakeProxy
    private lateinit var otherHost: MockWebServer
    private val otherHostRequests = mutableListOf<RecordedRequest>()
    private var session: ServerSession? = null
    private val storage = InMemoryCookieStorage()
    private val monitor = ProxySessionMonitor()
    private lateinit var cookieJar: HostBoundCookieJar
    private lateinit var client: OkHttpClient

    private val identity = ClientIdentity("Foyarr", "0.1.0-test", "Test TV", "device-1")

    @Before
    fun setUp() {
        proxy = FakeProxy()
        otherHost = MockWebServer().apply {
            useHttps(TestTls.server.sslSocketFactory())
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    synchronized(otherHostRequests) { otherHostRequests += request }
                    return MockResponse.Builder().code(200).addHeader("Set-Cookie", "Foreign=1; Path=/").body("ok").build()
                }
            }
            start()
        }
        cookieJar = HostBoundCookieJar({ session }, storage)
        client = testClient(TestTls.client)
        session = ServerSession(ServerAddress.of(proxy.appUrl), accessToken = proxy.jellyfin.issueToken("demo"))
    }

    @After
    fun tearDown() {
        proxy.close()
        otherHost.close()
    }

    private fun testClient(trust: HandshakeCertificates, dns: Dns = Dns.SYSTEM): OkHttpClient =
        FoyarrHttpClient.create({ session }, cookieJar, identity, monitor, "Foyarr/test").newBuilder()
            .sslSocketFactory(trust.sslSocketFactory(), trust.trustManager)
            .proxy(Proxy.NO_PROXY)
            .dns(dns)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()

    private fun probe(url: HttpUrl = proxy.appUrl, probeClient: OkHttpClient = client) =
        ServerProbe(probeClient).probeBlocking(ServerAddress.of(url))

    private fun otherHostUrl(path: String = "/"): HttpUrl = otherHost.url(path).newBuilder().host("127.0.0.1").build()

    // --- No proxy -----------------------------------------------------------------------------

    @Test
    fun `no proxy - jellyfin answers directly`() {
        val result = probe()
        assertTrue(result is ProbeResult.Jellyfin)
        assertEquals("12.4.0", (result as ProbeResult.Jellyfin).info.version)
    }

    @Test
    fun `old jellyfin version is reported as unsupported`() {
        proxy.jellyfin.version = "10.10.7"
        assertEquals(ProbeResult.UnsupportedVersion(ServerAddress.of(proxy.appUrl), "10.10.7"), probe())
    }

    @Test
    fun `a Seerr is known by its status, and learns nothing that is meant for Jellyfin`() {
        val asked = mutableListOf<RecordedRequest>()
        val seerr = MockWebServer().apply {
            useHttps(TestTls.server.sslSocketFactory())
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    asked += request
                    val there = request.url.encodedPath == "/seerr/api/v1/status"
                    return MockResponse.Builder().code(if (there) 200 else 404).addHeader("Content-Type", "application/json").body(if (there) """{"version":"3.5.2"}""" else "{}").build()
                }
            }
            start()
        }
        seerr.use {
            val address = ServerAddress.of(it.url("/seerr").newBuilder().host("127.0.0.1").build())
            assertEquals(ProbeResult.Jellyfin(address, ServerInfo("seerr", "Seerr", "3.5.2")), ServerProbe.ofSeerr(client).probeBlocking(address))
            assertTrue(ServerProbe.ofSeerr(client).probeBlocking(ServerAddress.of(it.url("/").newBuilder().host("127.0.0.1").build())) is ProbeResult.NotJellyfin)
        }
        assertTrue(ServerProbe.ofSeerr(client).probeBlocking(ServerAddress.of(proxy.appUrl)) is ProbeResult.NotJellyfin)
        assertEquals(listOf<String?>(null), asked.map { it.headers["Authorization"] }.distinct())
        assertEquals(null, proxy.appRequests.last().headers["Authorization"])
    }

    @Test
    fun `jellyfin token goes in the authorization header, never in the url`() {
        client.newCall(Request.Builder().url(proxy.appUrl.resolve("/Users/Me")!!).build()).execute().use {
            assertEquals(200, it.code)
        }
        val request = proxy.appRequests.last()
        val authorization = request.headers["Authorization"]!!
        assertTrue(authorization.startsWith("MediaBrowser "))
        assertTrue(authorization.contains("Token=\"${session!!.accessToken}\""))
        assertTrue(authorization.contains("Client=\"Foyarr\""))
        assertNull(request.url.queryParameter("api_key"))
        assertNull(request.url.queryParameter("ApiKey"))
        assertEquals("Foyarr/test", request.headers["User-Agent"])
    }

    // --- Cloudflare Access: before sign-in, after sign-in, expired ------------------------------

    @Test
    fun `cloudflare access without session is detected`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        val result = probe()
        assertTrue(result is ProbeResult.ProxySignInRequired)
        val challenge = (result as ProbeResult.ProxySignInRequired).challenge
        assertTrue(challenge is ProxyChallenge.CloudflareAccess)
        assertTrue(challenge.loginUrl!!.encodedPath.startsWith("/cdn-cgi/access/login"))
    }

    @Test
    fun `cloudflare access with cookies from the webview reaches jellyfin`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        val sessionId = proxy.createSession()
        cookieJar.importFromWebView(proxy.appUrl, "${FakeProxy.SESSION_COOKIE}=$sessionId; other=1")

        assertTrue(probe() is ProbeResult.Jellyfin)
        assertTrue(proxy.appRequests.last().headers["Cookie"]!!.contains("${FakeProxy.SESSION_COOKIE}=$sessionId"))
    }

    @Test
    fun `cookie set by the proxy on the server host is kept host-only`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        val token = proxy.newCallbackToken()
        client.newBuilder().followRedirects(false).build()
            .newCall(Request.Builder().url(proxy.appUrl.resolve("${FakeProxy.CF_CALLBACK}?token=$token&redirect=/")!!).build()).execute().close()

        val stored = storage.load("localhost")
        assertEquals(setOf(FakeProxy.SESSION_COOKIE), stored.map { it.name }.toSet())
        assertTrue(stored.all { it.hostOnly && it.secure })
        assertTrue(probe() is ProbeResult.Jellyfin)
    }

    @Test
    fun `wrong code - proxy keeps asking, reported as sign-in required not as server error`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        proxy.createSession()
        // A failed one-time code leaves the WebView without a valid session cookie.
        cookieJar.importFromWebView(proxy.appUrl, "${FakeProxy.SESSION_COOKIE}=wrong")
        assertTrue(probe() is ProbeResult.ProxySignInRequired)
    }

    @Test
    fun `expired session fails api calls with a proxy challenge, not a jellyfin error`() = runTest(UnconfinedTestDispatcher()) {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        cookieJar.importFromWebView(proxy.appUrl, "${FakeProxy.SESSION_COOKIE}=${proxy.createSession()}")
        client.newCall(Request.Builder().url(proxy.appUrl.resolve("/Users/Me")!!).build()).execute().use { assertEquals(200, it.code) }

        val reported = mutableListOf<ProxyChallenge>()
        val collector = launch { monitor.challenges.collect { reported += it } }
        proxy.expireSessions() // the proxy session expires
        try {
            client.newCall(Request.Builder().url(proxy.appUrl.resolve("/Users/Me")!!).build()).execute().close()
            fail("Expected a ProxyChallengeException")
        } catch (e: ProxyChallengeException) {
            assertTrue(e.challenge is ProxyChallenge.CloudflareAccess)
        }
        collector.cancel()
        assertTrue(reported.single() is ProxyChallenge.CloudflareAccess)
        assertTrue(probe() is ProbeResult.ProxySignInRequired)
    }

    @Test
    fun `wrapped proxy challenge is found in a cause chain`() {
        val wrapped = RuntimeException("sdk error", ProxyChallengeException(ProxyChallenge.CloudflareAccess(null)))
        assertTrue(wrapped.findProxyChallenge() is ProxyChallenge.CloudflareAccess)
    }

    // --- Other proxies ------------------------------------------------------------------------

    @Test
    fun `redirect to another host is another proxy`() {
        proxy.mode = FakeProxy.Mode.REDIRECT_ONLY
        val challenge = (probe() as ProbeResult.ProxySignInRequired).challenge
        assertEquals(ProxyChallenge.OtherProxy.Kind.REDIRECT, (challenge as ProxyChallenge.OtherProxy).kind)
        assertEquals("auth.example.com", challenge.loginUrl!!.host)
    }

    @Test
    fun `html login page is another proxy`() {
        proxy.mode = FakeProxy.Mode.HTML_LOGIN
        val challenge = (probe() as ProbeResult.ProxySignInRequired).challenge
        assertEquals(ProxyChallenge.OtherProxy.Kind.LOGIN_PAGE, (challenge as ProxyChallenge.OtherProxy).kind)
    }

    @Test
    fun `basic auth proxy is recognised`() {
        proxy.mode = FakeProxy.Mode.BASIC_AUTH
        val challenge = (probe() as ProbeResult.ProxySignInRequired).challenge
        assertEquals(ProxyChallenge.OtherProxy.Kind.BASIC_AUTH, (challenge as ProxyChallenge.OtherProxy).kind)
    }

    @Test
    fun `custom headers reach the server host`() {
        proxy.mode = FakeProxy.Mode.NONE
        session = session!!.copy(customHeaders = listOf(CustomHeader("CF-Access-Client-Id", "id.access"), CustomHeader("CF-Access-Client-Secret", "s3cret")))
        assertTrue(probe() is ProbeResult.Jellyfin)
        val headers = proxy.appRequests.last().headers
        assertEquals("id.access", headers["CF-Access-Client-Id"])
        assertEquals("s3cret", headers["CF-Access-Client-Secret"])
    }

    // --- Nothing sensitive leaves the server host ---------------------------------------------

    @Test
    fun `no cookie, token or custom header is sent to another host`() {
        cookieJar.importFromWebView(proxy.appUrl, "${FakeProxy.SESSION_COOKIE}=${proxy.createSession()}")
        session = session!!.copy(customHeaders = listOf(CustomHeader("P-Access-Token", "secret")))

        client.newCall(
            Request.Builder().url(otherHostUrl("/image.jpg"))
                .header("Authorization", "MediaBrowser Token=\"good-token\"")
                .header("P-Access-Token", "secret")
                .header("CF-Access-Client-Secret", "s3cret")
                .build(),
        ).execute().close()

        val headers = otherHostRequests.single().headers
        assertNull(headers["Cookie"])
        assertNull(headers["Authorization"])
        assertNull(headers["P-Access-Token"])
        assertNull(headers["CF-Access-Client-Secret"])
    }

    @Test
    fun `cookies set by another host are not stored`() {
        client.newCall(Request.Builder().url(otherHostUrl()).build()).execute().close()
        assertTrue(storage.load("127.0.0.1").isEmpty())
        assertFalse(storage.load("localhost").any { it.name == "Foreign" })
    }

    @Test
    fun `a redirect that leaves the server host is not followed`() {
        cookieJar.importFromWebView(proxy.appUrl, "${FakeProxy.SESSION_COOKIE}=${proxy.createSession()}")
        val target = otherHostUrl("/stolen").toString()
        proxy.appOverride = { if (it.url.encodedPath == "/leave") MockResponse.Builder().code(302).addHeader("Location", target).build() else null }
        try {
            client.newCall(Request.Builder().url(proxy.appUrl.resolve("/leave")!!).build()).execute().close()
            fail("Expected a ProxyChallengeException")
        } catch (_: ProxyChallengeException) {
        }
        assertTrue(otherHostRequests.isEmpty())
    }

    @Test
    fun `cookies are never sent or stored over plain http`() {
        val plain = MockWebServer().apply {
            enqueue(MockResponse.Builder().code(200).addHeader("Set-Cookie", "Plain=1").build())
            enqueue(MockResponse.Builder().code(200).build())
            start()
        }
        plain.use {
            session = ServerSession(ServerAddress.of(plain.url("/")))
            storage.save("localhost", listOf(okhttp3.Cookie.Builder().name("Old").value("1").hostOnlyDomain("localhost").secure().build()))
            client.newCall(Request.Builder().url(plain.url("/")).build()).execute().close()
            client.newCall(Request.Builder().url(plain.url("/")).build()).execute().close()
            assertNull(plain.takeRequest().headers["Cookie"])
            assertNull(plain.takeRequest().headers["Cookie"])
            assertEquals(listOf("Old"), storage.load("localhost").map { it.name })
        }
    }

    @Test
    fun `a redirect to plain http on the same host gets nothing secret`() {
        val plain = MockWebServer().apply {
            enqueue(MockResponse.Builder().code(200).body("{}").build())
            start()
        }
        plain.use {
            session = session!!.copy(customHeaders = listOf(CustomHeader("P-Access-Token", "secret")))
            val target = plain.url("/Users/Me").newBuilder().host("localhost").build().toString()
            proxy.appOverride = { if (it.url.encodedPath == "/Users/Me") MockResponse.Builder().code(302).addHeader("Location", target).build() else null }
            client.newCall(Request.Builder().url(proxy.appUrl.resolve("/Users/Me")!!).build()).execute().close()
            val headers = plain.takeRequest().headers
            listOf("Authorization", "P-Access-Token", "Cookie").forEach { assertNull(it, headers[it]) }
        }
    }

    @Test
    fun `a header that cannot be sent is left out, and what copy and paste adds is cleaned away`() {
        val broken = CustomHeader("CF-Access-Client-Id", "id.access\n")
        assertFalse(broken.sendable)
        assertFalse(CustomHeader("Bad Name", "x").sendable)
        assertEquals(CustomHeader("CF-Access-Client-Id", "id.access"), CustomHeader("CF-Access-Client-Id:\u00a0", "\u200bid.access\r\n").cleaned())
        assertEquals("a b", CustomHeader("X", " a b ").cleaned().value)
        session = session!!.copy(customHeaders = listOf(broken, CustomHeader("X-Übergang", "1"), CustomHeader("CF-Access-Client-Secret", "s3cret")))
        assertTrue(probe() is ProbeResult.Jellyfin)
        val headers = proxy.appRequests.last().headers
        assertNull(headers["CF-Access-Client-Id"])
        assertEquals("s3cret", headers["CF-Access-Client-Secret"])
    }

    @Test
    fun `an answer without end does not fill the memory`() {
        val huge = okio.Buffer().apply { repeat(3 * 1024) { writeUtf8(" ".repeat(1024)) } }
        proxy.appOverride = { MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(huge.clone()).build() }
        assertEquals(UnreachableReason.OTHER, (probe() as ProbeResult.Unreachable).reason)
    }

    @Test
    fun `an error page while the server restarts is no login page`() {
        proxy.appOverride = { MockResponse.Builder().code(502).addHeader("Content-Type", "text/html").body("<html><h1>502 Bad Gateway</h1></html>").build() }
        client.newCall(Request.Builder().url(proxy.appUrl.resolve("/Users/Me")!!).build()).execute().use { assertEquals(502, it.code) }
        assertTrue(probe() is ProbeResult.Unreachable)
    }

    // --- Unreachable --------------------------------------------------------------------------

    @Test
    fun `refused connection is reported`() {
        val closed = MockWebServer().apply { start() }
        val url = closed.url("/")
        closed.close()
        assertEquals(UnreachableReason.CONNECTION_REFUSED, (probe(url) as ProbeResult.Unreachable).reason)
    }

    @Test
    fun `unknown host is reported`() {
        val noDns = testClient(TestTls.client, dns = { throw UnknownHostException("no such host") })
        assertEquals(UnreachableReason.HOST_NOT_FOUND, (probe(probeClient = noDns) as ProbeResult.Unreachable).reason)
    }

    @Test
    fun `untrusted certificate is reported as tls error`() {
        val trustsNothing = testClient(HandshakeCertificates.Builder().build())
        assertEquals(UnreachableReason.TLS, (probe(probeClient = trustsNothing) as ProbeResult.Unreachable).reason)
    }

    @Test
    fun `timeout is reported`() {
        val slow = MockWebServer().apply {
            enqueue(MockResponse.Builder().code(200).headersDelay(5, TimeUnit.SECONDS).build())
            start(InetAddress.getByName("localhost"), 0)
        }
        slow.use {
            val quick = client.newBuilder().readTimeout(300, TimeUnit.MILLISECONDS).build()
            assertEquals(UnreachableReason.TIMEOUT, (probe(slow.url("/"), quick) as ProbeResult.Unreachable).reason)
        }
    }
}
