package io.github.blackrelaxoo.foyarr.core.network

import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The server's WebSocket through the app's one client: straight, behind proxies, and nothing for strangers. */
class ServerSocketTest {
    private val proxy = FakeProxy()
    private val user = proxy.jellyfin.user("demo")
    private var headers: List<CustomHeader> = emptyList()
    private val session get() = ServerSession(ServerAddress.of(proxy.appUrl), proxy.jellyfin.issueToken("demo"), headers)
    private var current: ServerSession? = null
    private val identity = ClientIdentity("Foyarr", "0.5.0-test", "Test TV", "device-1")
    private val monitor = ProxySessionMonitor()
    private val cookieJar = HostBoundCookieJar({ current }, InMemoryCookieStorage())
    private val client: OkHttpClient = FoyarrHttpClient.create({ current }, cookieJar, identity, monitor, "Foyarr/test").newBuilder()
        .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager)
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()
    private val socket = ServerSocket(client, identity)
    private val scope = CoroutineScope(Dispatchers.Default)

    @After
    fun tearDown() {
        scope.cancel()
        proxy.close()
    }

    private fun until(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!check()) {
            assertTrue(what, System.currentTimeMillis() < end)
            Thread.sleep(10)
        }
    }

    private val messages = CopyOnWriteArrayList<String>()

    private fun connect(): Job {
        val me = session.also { current = it }
        val job = scope.launch {
            socket.connect(me).collect { if (it is SocketEvent.Message) messages += it.text }
        }
        until("connected") { proxy.jellyfin.remote.open(user.id) != null && messages.isNotEmpty() }
        return job
    }

    private fun refusal(): SocketRefusedException {
        val me = session.also { current = it }
        try {
            runBlocking { withTimeout(10_000) { socket.connect(me).toList() } }
        } catch (e: SocketRefusedException) {
            return e
        }
        fail("connected")
        error("unreachable")
    }

    @Test
    fun `connects with the token in the header and never in the address`() {
        connect()
        val request = proxy.appRequests.last()
        assertEquals("/socket", request.url.encodedPath)
        assertNull(request.url.encodedQuery)
        assertTrue(request.headers["Authorization"]!!.contains("Token=\""))
        assertTrue(request.headers["Authorization"]!!.contains("DeviceId=\"device-1\""))
        assertEquals("Foyarr/test", request.headers["User-Agent"])
        assertTrue(messages.first().contains("ForceKeepAlive"))
    }

    @Test
    fun `cloudflare access and pangolin let it through with the cookie of the sign-in`() {
        for (mode in listOf(FakeProxy.Mode.CLOUDFLARE_ACCESS, FakeProxy.Mode.PANGOLIN)) {
            proxy.mode = mode
            messages.clear()
            current = session
            cookieJar.importFromWebView(proxy.appUrl, "${FakeProxy.SESSION_COOKIE}=${proxy.createSession()}")
            val job = connect()
            assertTrue("$mode", proxy.appRequests.last().headers["Cookie"]!!.contains(FakeProxy.SESSION_COOKIE))
            runBlocking { job.cancelAndJoin() }
            until("the server knows it is gone") { proxy.jellyfin.remote.open(user.id) == null }
        }
    }

    @Test
    fun `cloudflare access and pangolin let it through with service headers`() {
        val tokens = mapOf(
            FakeProxy.Mode.CLOUDFLARE_ACCESS to mapOf("CF-Access-Client-Id" to "id.access", "CF-Access-Client-Secret" to "secret"),
            FakeProxy.Mode.PANGOLIN to mapOf("P-Access-Token-Id" to "id", "P-Access-Token" to "secret"),
        )
        for ((mode, token) in tokens) {
            proxy.mode = mode
            proxy.serviceHeaders = token
            headers = token.map { CustomHeader(it.key, it.value) }
            messages.clear()
            val job = connect()
            runBlocking { job.cancelAndJoin() }
            until("the server knows it is gone") { proxy.jellyfin.remote.open(user.id) == null }
        }
    }

    @Test
    fun `without a proxy session it is refused and nothing goes to the login host`() {
        for (mode in listOf(FakeProxy.Mode.CLOUDFLARE_ACCESS, FakeProxy.Mode.PANGOLIN)) {
            proxy.mode = mode
            headers = listOf(CustomHeader("CF-Access-Client-Secret", "old"))
            assertEquals("$mode", 302, refusal().code)
        }
        assertTrue("a redirect to the login page is not followed", proxy.loginRequests.isEmpty())
    }

    @Test
    fun `a redirect to another host gets neither token nor headers, a redirect on the server is followed`() {
        MockWebServer().use { other ->
            val seen = CopyOnWriteArrayList<RecordedRequest>()
            other.useHttps(TestTls.server.sslSocketFactory())
            other.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = MockResponse.Builder().code(200).build().also { seen += request }
            }
            other.start()
            val elsewhere = other.url("/socket").newBuilder().host("127.0.0.1").build()
            proxy.appOverride = { request -> MockResponse.Builder().code(302).addHeader("Location", elsewhere.toString()).build().takeIf { request.url.encodedPath == "/socket" } }
            headers = listOf(CustomHeader("X-Secret", "value"))
            assertEquals(302, refusal().code)
            assertTrue(seen.isEmpty())
        }
        proxy.appOverride = { request -> MockResponse.Builder().code(307).addHeader("Location", "/base/socket").build().takeIf { request.url.encodedPath == "/socket" } }
        val inner = proxy.upstream
        proxy.upstream = { request -> if (request.url.encodedPath == "/base/socket") proxy.jellyfin.handle(moved(request)) else inner(request) }
        connect()
        assertEquals("/base/socket", proxy.appRequests.last().url.encodedPath)
        assertEquals("value", proxy.appRequests.last().headers["X-Secret"])
    }

    private fun moved(request: RecordedRequest) = RecordedRequest(
        connectionIndex = request.connectionIndex, exchangeIndex = request.exchangeIndex, handshake = request.handshake, handshakeServerNames = request.handshakeServerNames,
        method = request.method, target = "/socket", version = request.version, url = request.url.newBuilder().encodedPath("/socket").build(), headers = request.headers,
        body = request.body, bodySize = request.bodySize, chunkSizes = request.chunkSizes, failure = request.failure,
    )

    @Test
    fun `every message arrives, in order, also when nobody reads for a moment`() = runBlocking {
        current = session
        val got = scope.async {
            val texts = mutableListOf<String>()
            socket.connect(current!!).first { event ->
                if (event is SocketEvent.Message) {
                    if (texts.isEmpty()) Thread.sleep(500)
                    texts += event.text
                }
                texts.size == 1_001
            }
            texts
        }
        until("connected") { proxy.jellyfin.remote.open(user.id) != null }
        repeat(1_000) { proxy.jellyfin.remote.sendRaw(user.id, "$it") }
        val texts = withTimeout(20_000) { got.await() }
        assertEquals((0 until 1_000).map { "$it" }, texts.drop(1))
    }

    @Test
    fun `ends quietly when the server closes it and with an error when it breaks off`() {
        val closing = scope.async { runCatching { socket.connect(session.also { current = it }).toList() } }
        until("connected") { proxy.jellyfin.remote.open(user.id) != null }
        proxy.jellyfin.remote.open(user.id)!!.close()
        assertTrue(runBlocking { withTimeout(10_000) { closing.await() } }.isSuccess)

        val breaking = scope.async { runCatching { socket.connect(session.also { current = it }).toList() } }
        until("connected again") { proxy.jellyfin.remote.open(user.id) != null }
        proxy.jellyfin.remote.open(user.id)!!.breakOff()
        val error = runBlocking { withTimeout(10_000) { breaking.await() } }.exceptionOrNull()
        assertTrue("$error", error is IOException && error !is SocketRefusedException)
    }

    @Test
    fun `a token the server does not know is refused`() {
        current = ServerSession(ServerAddress.of(proxy.appUrl), "unknown")
        val error = runBlocking { runCatching { withTimeout(10_000) { socket.connect(current!!).toList() } } }.exceptionOrNull()
        assertEquals(401, (error as SocketRefusedException).code)
    }
}
