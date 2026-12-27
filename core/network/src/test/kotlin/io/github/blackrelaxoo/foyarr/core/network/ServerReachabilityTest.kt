package io.github.blackrelaxoo.foyarr.core.network

import java.net.Proxy
import java.util.concurrent.TimeUnit
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ServerReachabilityTest {
    private val server = MockWebServer()
    private val sessions = MutableServerSession()
    private var now = 1_000_000L
    private val reachability = ServerReachability(sessions, clock = { now })
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        server.start()
        sessions.set(ServerSession(ServerAddress.of(server.url("/"))))
        reachability.serverChanged()
        client = FoyarrHttpClient.create(sessions, HostBoundCookieJar(sessions, InMemoryCookieStorage()), ClientIdentity("Foyarr", "t", "TV", "d"), ProxySessionMonitor(), "t", reachability)
            .newBuilder().proxy(Proxy.NO_PROXY).readTimeout(1, TimeUnit.SECONDS).build()
    }

    @After
    fun tearDown() = server.close()

    private fun get() = runCatching { client.newCall(Request.Builder().url(server.url("/x")).build()).execute().close() }

    @Test
    fun `an answer means online and is remembered with its time`() {
        server.enqueue(MockResponse.Builder().code(404).build())
        get()
        assertTrue(reachability.status.value.reachable)
        assertEquals(now, reachability.lastOnlineAt(server.hostName))
    }

    @Test
    fun `no answer means not reachable, with the time it was online last`() {
        server.enqueue(MockResponse.Builder().code(200).build())
        get()
        val online = now
        now += 60_000
        val port = server.port
        server.close()
        get()
        assertFalse(reachability.status.value.reachable)
        assertEquals(online, reachability.status.value.lastOnlineAt)

        // It answers again: online at once.
        MockWebServer().use { again ->
            again.start(port)
            again.enqueue(MockResponse.Builder().code(200).build())
            get()
            assertTrue(reachability.status.value.reachable)
            assertEquals(1, reachability.back.value)
        }
    }

    @Test
    fun `a proxy saying the server is down counts as not reachable`() {
        listOf(502, 530).forEach { code ->
            now += 60_000
            server.enqueue(MockResponse.Builder().code(code).build())
            get()
            assertFalse(reachability.status.value.reachable)
            server.enqueue(MockResponse.Builder().code(200).build())
            get()
            assertTrue(reachability.status.value.reachable)
        }
    }

    @Test
    fun `one failure right after an answer does not flip the status`() {
        server.enqueue(MockResponse.Builder().code(200).build())
        get()
        now += 2_000
        server.enqueue(MockResponse.Builder().code(503).build())
        get()
        assertTrue(reachability.status.value.reachable)
    }

    @Test
    fun `another host failing says nothing about the server in use`() {
        now += 60_000
        reachability.failure("other.example.com")
        assertTrue(reachability.status.value.reachable)
    }

    @Test
    fun `the stored time is known before the first request`() {
        reachability.remember("Jellyfin.example.com", 42)
        assertEquals(42, reachability.lastOnlineAt("jellyfin.example.com"))
    }
}
