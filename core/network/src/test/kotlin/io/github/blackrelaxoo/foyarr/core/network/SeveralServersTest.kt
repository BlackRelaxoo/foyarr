package io.github.blackrelaxoo.foyarr.core.network

import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Two saved servers on one TV, each behind its own proxy: the one in use ("home", host localhost)
 * and another ("friend", host 127.0.0.1). Each keeps its own cookies and service tokens; the
 * Jellyfin token only goes to the server in use.
 */
class SeveralServersTest {
    private lateinit var home: MockWebServer
    private lateinit var friend: MockWebServer
    private val sessions = MutableServerSession()
    private val storage = InMemoryCookieStorage()
    private val monitor = ProxySessionMonitor()
    private lateinit var client: OkHttpClient
    private val identity = ClientIdentity("Foyarr", "0.3.0-test", "Test TV", "device-1")

    private fun server() = MockWebServer().apply {
        useHttps(TestTls.server.sslSocketFactory())
        start()
    }

    private val homeUrl: HttpUrl get() = home.url("/")
    private val friendUrl: HttpUrl get() = friend.url("/").newBuilder().host("127.0.0.1").build()

    @Before
    fun setUp() {
        home = server()
        friend = server()
        client = FoyarrHttpClient.create(sessions, HostBoundCookieJar(sessions, storage), identity, monitor, "Foyarr/test").newBuilder()
            .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager)
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        val homeSession = ServerSession(ServerAddress.of(homeUrl), "home-token", listOf(CustomHeader("CF-Access-Client-Secret", "home-secret")))
        val friendSession = ServerSession(ServerAddress.of(friendUrl), "friend-token-never-used", listOf(CustomHeader("P-Access-Token", "friend-secret")))
        sessions.set(homeSession)
        sessions.setSaved(listOf(homeSession, friendSession))
    }

    @After
    fun tearDown() {
        home.close()
        friend.close()
    }

    private fun get(url: HttpUrl) = client.newCall(Request.Builder().url(url).build()).execute().use { it.code }

    @Test
    fun `each server gets its own service token and cookies, the token only goes to the server in use`() {
        home.enqueue(MockResponse.Builder().code(200).addHeader("Set-Cookie", "CF_Authorization=home-cookie; Path=/; Secure").build())
        friend.enqueue(MockResponse.Builder().code(200).addHeader("Set-Cookie", "p_session=friend-cookie; Path=/; Secure").build())
        home.enqueue(MockResponse.Builder().code(200).build())
        friend.enqueue(MockResponse.Builder().code(200).build())

        get(homeUrl.resolve("/a")!!)
        get(friendUrl.resolve("/a")!!)
        get(homeUrl.resolve("/b")!!)
        get(friendUrl.resolve("/b")!!)

        home.takeRequest()
        friend.takeRequest()
        val toHome = home.takeRequest()
        val toFriend = friend.takeRequest()
        assertEquals("CF_Authorization=home-cookie", toHome.headers["Cookie"])
        assertEquals("home-secret", toHome.headers["CF-Access-Client-Secret"])
        assertNull(toHome.headers["P-Access-Token"])
        assertTrue(toHome.headers["Authorization"]!!.contains("Token=\"home-token\""))

        assertEquals("p_session=friend-cookie", toFriend.headers["Cookie"])
        assertEquals("friend-secret", toFriend.headers["P-Access-Token"])
        assertNull(toFriend.headers["CF-Access-Client-Secret"])
        val authorization = toFriend.headers["Authorization"]!!
        assertFalse(authorization.contains("Token="))
    }

    @Test
    fun `a token the caller set itself for the other server reaches it`() {
        friend.enqueue(MockResponse.Builder().code(200).build())
        client.newCall(Request.Builder().url(friendUrl.resolve("/Users/Me")!!).header("Authorization", "MediaBrowser Token=\"profile-token\"").build()).execute().close()
        assertEquals("MediaBrowser Token=\"profile-token\"", friend.takeRequest().headers["Authorization"])
    }

    @Test
    fun `after switching, the other server is the one in use`() {
        val friendSession = ServerSession(ServerAddress.of(friendUrl), "friend-token", listOf(CustomHeader("P-Access-Token", "friend-secret")))
        sessions.set(friendSession)
        friend.enqueue(MockResponse.Builder().code(200).build())
        get(friendUrl.resolve("/x")!!)
        assertTrue(friend.takeRequest().headers["Authorization"]!!.contains("Token=\"friend-token\""))
    }

    @Test
    fun `an expired proxy session of the other server fails its request but does not ask to sign in again`() = runBlocking {
        friend.enqueue(MockResponse.Builder().code(302).addHeader("Location", "https://example.cloudflareaccess.com/cdn-cgi/access/login").build())
        try {
            get(friendUrl.resolve("/Users/Me")!!)
            fail("expected a proxy challenge")
        } catch (_: ProxyChallengeException) {
        }
        assertNull(withTimeoutOrNull(200) { monitor.challenges.first() })
    }

    @Test
    fun `a server that is not saved gets nothing`() {
        sessions.setSaved(emptyList())
        friend.enqueue(MockResponse.Builder().code(200).build())
        client.newCall(
            Request.Builder().url(friendUrl.resolve("/x")!!)
                .header("P-Access-Token", "friend-secret")
                .header("CF-Access-Client-Secret", "home-secret")
                .build(),
        ).execute().close()
        val request = friend.takeRequest()
        assertNull(request.headers["Authorization"])
        assertNull(request.headers["P-Access-Token"])
        assertNull(request.headers["CF-Access-Client-Secret"])
        assertNull(request.headers["Cookie"])
    }
}
