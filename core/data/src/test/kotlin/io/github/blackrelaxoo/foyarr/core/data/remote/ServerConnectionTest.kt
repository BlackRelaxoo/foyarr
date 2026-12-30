package io.github.blackrelaxoo.foyarr.core.data.remote

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallenge
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.network.ServerSocket
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The connection that stays: what the server is told, breaks, proxies that expire and proxies that pass no WebSocket on. */
class ServerConnectionTest {
    private val proxy = FakeProxy()
    private val remote get() = proxy.jellyfin.remote
    private val user = proxy.jellyfin.user("demo")
    private val session = ServerSession(ServerAddress.of(proxy.appUrl), proxy.jellyfin.issueToken("demo"))
    private val identity = ClientIdentity("Foyarr", "0.5.0-test", "Test TV", "device-1")
    private val monitor = ProxySessionMonitor()
    private val cookieJar = HostBoundCookieJar({ session }, InMemoryCookieStorage())
    private val client: OkHttpClient = FoyarrHttpClient.create({ session }, cookieJar, identity, monitor, "Foyarr/test").newBuilder()
        .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager)
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()
    private val back = MutableStateFlow(0)
    private val scope = CoroutineScope(Dispatchers.Default)
    private val commands = CopyOnWriteArrayList<RemoteCommand>()
    private val challenges = CopyOnWriteArrayList<ProxyChallenge>()

    init {
        scope.launch { monitor.challenges.collect { challenges += it } }
    }

    @After
    fun tearDown() {
        scope.cancel()
        proxy.close()
    }

    private fun until(what: String, withinMs: Long = 10_000, check: () -> Boolean) {
        val end = System.currentTimeMillis() + withinMs
        while (!check()) {
            assertTrue(what, System.currentTimeMillis() < end)
            Thread.sleep(10)
        }
    }

    private fun connection(firstWaitMs: Long) = ServerConnection(ServerSocket(client, identity), back, firstWaitMs)

    private fun keep(connection: ServerConnection, music: Boolean = true, volume: Boolean = true): Job {
        val capabilities = SessionCapabilities(JellyfinApiFactory(client, identity), session.address, session.accessToken!!)
        return scope.launch { connection.keep(session, { capabilities.report(music, volume) }) { message -> RemoteCommand.of(message)?.let { commands += it } } }
    }

    @Test
    fun `tells the server what the TV can do and hears the commands in order`() {
        val connection = connection(50)
        keep(connection)
        until("connected") { connection.connected.value }
        val posted = Json.parseToJsonElement(remote.capabilities.single().second).jsonObject
        assertEquals("true", posted["SupportsMediaControl"]!!.jsonPrimitive.content)
        assertEquals(listOf("Video", "Audio"), posted["PlayableMediaTypes"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(
            setOf(
                "Play", "PlayState", "PlayNext", "DisplayMessage", "DisplayContent", "SetAudioStreamIndex", "SetSubtitleStreamIndex", "SendString",
                "VolumeUp", "VolumeDown", "SetVolume", "Mute", "Unmute", "ToggleMute",
            ),
            posted["SupportedCommands"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet(),
        )
        remote.playstate(user.id, "Pause")
        remote.sendRaw(user.id, """{"MessageType":"SomethingNew","Data":{"A":[1]}}""")
        remote.sendRaw(user.id, "broken")
        remote.playstate(user.id, "Unpause")
        remote.message(user.id, "one")
        remote.message(user.id, "two")
        until("all four") { commands.size == 4 }
        assertEquals(listOf(RemoteCommand.Pause, RemoteCommand.Resume), commands.take(2))
        assertEquals(listOf("one", "two"), commands.drop(2).map { (it as RemoteCommand.Message).text })
    }

    @Test
    fun `a kids' profile and a box without its own volume offer less`() {
        val connection = connection(50)
        keep(connection, music = false, volume = false)
        until("connected") { connection.connected.value }
        val posted = Json.parseToJsonElement(remote.capabilities.single().second).jsonObject
        assertEquals(listOf("Video"), posted["PlayableMediaTypes"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertFalse(posted["SupportedCommands"].toString().contains("Volume"))
    }

    @Test
    fun `gives signs of life as often as the server wants`() {
        remote.keepAliveSeconds = 2
        keep(connection(50))
        until("three signs within a few seconds") { (remote.open(user.id)?.received?.count { it.contains("KeepAlive") } ?: 0) >= 3 }
    }

    @Test
    fun `connects again after a break and tells the server again`() {
        val connection = connection(50)
        keep(connection)
        until("connected") { connection.connected.value }
        remote.open(user.id)!!.breakOff()
        until("again") { remote.connections.size == 2 && connection.connected.value }
        remote.open(user.id)!!.close()
        until("and again") { remote.connections.size == 3 && connection.connected.value }
        assertEquals(3, remote.capabilities.size)
        remote.playstate(user.id, "Stop")
        until("still listening") { commands == listOf(RemoteCommand.Stop) }
    }

    @Test
    fun `a long wait ends when the server is back`() {
        val connection = connection(600_000)
        keep(connection)
        until("connected") { connection.connected.value }
        remote.open(user.id)!!.breakOff()
        until("noticed") { !connection.connected.value }
        Thread.sleep(200)
        assertEquals("waits", 1, remote.connections.size)
        back.value++
        until("at once") { remote.connections.size == 2 && connection.connected.value }
    }

    @Test
    fun `an expired proxy session asks for the sign-in, and it goes on after it`() {
        for (mode in listOf(FakeProxy.Mode.CLOUDFLARE_ACCESS, FakeProxy.Mode.PANGOLIN, FakeProxy.Mode.NETBIRD)) {
            proxy.mode = mode
            proxy.expireSessions()
            challenges.clear()
            val connection = connection(50)
            val job = keep(connection)
            until("$mode asks") { challenges.isNotEmpty() }
            assertFalse(connection.connected.value)
            cookieJar.importFromWebView(proxy.appUrl, "${proxy.sessionCookie}=${proxy.createSession()}")
            Thread.sleep(200)
            connection.retryNow()
            until("$mode connected") { connection.connected.value }
            runBlocking { job.cancelAndJoin() }
        }
    }

    @Test
    fun `a proxy that passes no WebSocket on never asks for a sign-in`() {
        remote.refuseWith = 400
        val connection = connection(20)
        keep(connection)
        until("asked in the ordinary way") { remote.capabilities.isNotEmpty() }
        Thread.sleep(500)
        assertTrue("no sign-in for that", challenges.isEmpty())
        assertEquals("and it is left in peace", 1, proxy.appRequests.count { it.url.encodedPath == "/socket" })
        assertFalse(connection.connected.value)
    }

    @Test
    fun `says goodbye when nobody is there any more`() {
        val connection = connection(50)
        val job = keep(connection)
        until("connected") { connection.connected.value }
        runBlocking { job.cancelAndJoin() }
        until("the server knows") { remote.open(user.id) == null }
        assertFalse(connection.connected.value)
    }
}
