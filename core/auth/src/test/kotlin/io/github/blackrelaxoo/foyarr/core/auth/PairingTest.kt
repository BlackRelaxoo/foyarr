package io.github.blackrelaxoo.foyarr.core.auth

import io.github.blackrelaxoo.foyarr.core.auth.pairing.AssetSource
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingCode
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingCrypto
import io.github.blackrelaxoo.foyarr.core.auth.pairing.HttpResponse
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingHttpServer
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingSession
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingSession.Companion.decode
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneBridge
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhonePageEndpoint
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneScreen
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PairingTest {
    private var now = 1_000_000L
    private val changedCodes = mutableListOf<String>()
    private lateinit var session: PairingSession
    private lateinit var server: PairingHttpServer
    private val actions = mutableListOf<PhoneAction>()
    private var screen: PhoneScreen = PhoneScreen.ServerAddress()
    private val loopback = InetAddress.getByName("127.0.0.1")

    private val bridge = object : PhoneBridge {
        override fun screen() = screen
        override fun onAction(action: PhoneAction) {
            actions += action
        }
        override fun exportLog() = "redacted log"
    }

    @Before
    fun setUp() {
        session = PairingSession(clock = { now }, onCodeChanged = { changedCodes += it })
        val assets = AssetSource { name -> if (name == "index.html") "<html>phone</html>".toByteArray() else null }
        server = PairingHttpServer(loopback, PhonePageEndpoint(session, bridge, assets), firstPort = 18099)
        server.start()
    }

    @After
    fun tearDown() = server.stop()

    private fun phone() = TestPhone("http://127.0.0.1:${server.port}/".toHttpUrl())

    @Test
    fun `kotlin crypto matches tweetnacl`() {
        val v = Json.parseToJsonElement(javaClass.getResource("/tweetnacl-vectors.json")!!.readText()) as JsonObject
        fun bytes(name: String) = decode(v[name]!!.jsonPrimitive.content)!!
        val tv = PairingCrypto.keyPairFrom(bytes("tvSk"))
        val phone = PairingCrypto.keyPairFrom(bytes("phoneSk"))
        assertArrayEquals(bytes("tvPub"), tv.publicKey)
        assertArrayEquals(bytes("phonePub"), phone.publicKey)
        val shared = PairingCrypto.sharedSecret(tv.privateKey, phone.publicKey)!!
        assertArrayEquals(bytes("shared"), shared)
        val key = PairingCrypto.deriveKey(shared, tv.publicKey, phone.publicKey, v["code"]!!.jsonPrimitive.content)
        assertArrayEquals(bytes("key"), key)
        val message = v["message"]!!.jsonPrimitive.content.toByteArray()
        assertArrayEquals(bytes("box"), PairingCrypto.seal(message, bytes("nonce"), key))
        assertArrayEquals(message, PairingCrypto.open(bytes("box"), bytes("nonce"), key))
    }

    @Test
    fun `tampered box does not open`() {
        val key = ByteArray(32) { 1 }
        val nonce = ByteArray(24) { 2 }
        val box = PairingCrypto.seal("hello".toByteArray(), nonce, key)
        box[box.size - 1] = (box.last() + 1).toByte()
        assertNull(PairingCrypto.open(box, nonce, key))
    }

    @Test
    fun `codes use the safe alphabet`() {
        repeat(200) {
            val code = PairingCode.generate()
            assertEquals(6, code.length)
            assertTrue(code.none { it in "0O1IL" })
        }
    }

    @Test
    fun `phone with the right code connects and talks encrypted`() {
        val phone = phone()
        val first = phone.connect(session.code)
        assertEquals(PhoneScreen.ServerAddress(), first!!.screen)
        screen = PhoneScreen.Working()
        val reply = phone.send(PhoneAction.ServerAddress("https://jellyfin.example.com"))
        assertEquals(PhoneScreen.Working(), reply!!.screen)
        assertEquals(listOf(PhoneAction.ServerAddress("https://jellyfin.example.com")), actions)
        assertEquals("redacted log", phone.send(PhoneAction.DownloadLog)!!.log)
    }

    @Test
    fun `five wrong codes make a new code`() {
        val original = session.code
        val wrong = if (original == "AAAAAA") "BBBBBB" else "AAAAAA"
        repeat(4) {
            assertNull(phone().connect(wrong))
            assertEquals(original, session.code)
        }
        assertNull(phone().connect(wrong))
        assertNotEquals(original, session.code)
        assertEquals(listOf(session.code), changedCodes)
        assertNull(phone().connect(original))
        assertNotNull(phone().connect(session.code))
    }

    @Test
    fun `wrong attempts left are reported`() {
        val p = phone()
        assertNull(p.connect("ZZZZZZ".takeIf { it != session.code } ?: "YYYYYY"))
        assertEquals(403, p.lastStatus)
        assertTrue(p.lastError!!.contains("\"attemptsLeft\":4"))
    }

    @Test
    fun `code expires after ten minutes`() {
        val original = session.code
        now += PairingSession.CODE_LIFETIME_MS
        assertNull(phone().connect(original))
        assertNotEquals(original, session.code)
    }

    @Test
    fun `only one phone at a time`() {
        assertNotNull(phone().connect(session.code))
        val second = phone()
        assertNull(second.connect(session.code))
        assertEquals(409, second.lastStatus)
        now += PairingSession.PHONE_IDLE_MS
        assertNotNull(phone().connect(session.code))
    }

    @Test
    fun `replayed messages are rejected`() {
        val p = phone()
        p.connect(session.code)
        p.send(PhoneAction.SubmitForm(1, mapOf("email" to "person@example.com")))
        assertEquals(400, p.replayLast())
        assertEquals(1, actions.size)
    }

    @Test
    fun `a replayed message in another spelling is rejected too`() {
        val p = phone()
        p.connect(session.code)
        p.send(PhoneAction.SubmitForm(1, mapOf("email" to "person@example.com")))
        // The same bytes, written without padding or with a line break as some Base64 readers allow.
        val nonce = p.lastNonce!!
        listOf(nonce.trimEnd('='), "$nonce\\n", nonce.replace('+', '-').replace('/', '_'), " $nonce").forEach {
            p.lastNonce = it
            assertEquals(400, p.replayLast())
        }
        assertEquals(1, actions.size)
    }

    @Test
    fun `a recorded first message opens no second connection`() {
        val p = phone()
        assertNotNull(p.connect(session.code))
        now += PairingSession.PHONE_IDLE_MS // the phone has left, the code is still valid
        assertEquals(400, p.replayHello())
        assertNotNull("a new visit of the same phone is fine", p.connect(session.code))
    }

    @Test
    fun `from the second round of wrong codes on there is a pause that grows`() {
        val wrong = { if (session.code == "AAAAAA") "BBBBBB" else "AAAAAA" }
        fun round() = repeat(5) { assertNull(phone().connect(wrong())) }
        round()
        round()
        val p = phone()
        assertNull(p.connect(session.code))
        assertEquals(409, p.lastStatus)
        now += PairingSession.FIRST_PAUSE_MS
        round()
        now += PairingSession.FIRST_PAUSE_MS
        assertNull("twice as long", phone().connect(session.code))
        now += PairingSession.FIRST_PAUSE_MS
        assertNotNull(phone().connect(session.code))
    }

    @Test
    fun `a connection that sends nothing is closed, and keeps nobody waiting`() {
        val slow = PairingHttpServer(loopback, { HttpResponse.text(200, "hello") }, firstPort = 18300, requestMs = 700)
        val port = slow.start()
        val silent = List(6) { Socket(loopback, port).apply { soTimeout = 6_000; getOutputStream().write("GET /".toByteArray()) } }
        try {
            Socket(loopback, port).use { socket ->
                socket.soTimeout = 500
                socket.getOutputStream().write("GET / HTTP/1.1\r\nHost: 127.0.0.1:$port\r\n\r\n".toByteArray())
                assertTrue(socket.getInputStream().bufferedReader().readLine().startsWith("HTTP/1.1 200"))
            }
            silent.forEach { assertEquals("closed by the server", -1, runCatching { it.getInputStream().read() }.getOrDefault(-1)) }
        } finally {
            silent.forEach(Socket::close)
            slow.stop()
        }
    }

    @Test
    fun `one device gets only a few connections, and stop closes them`() {
        val busy = PairingHttpServer(loopback, { HttpResponse.text(200, "hello") }, firstPort = 18400)
        val port = busy.start()
        val sockets = List(12) { Socket(loopback, port).apply { soTimeout = 6_000 } }
        fun closed(socket: Socket, waitMs: Int) = try { socket.soTimeout = waitMs; socket.getInputStream().read() == -1 } catch (_: java.net.SocketTimeoutException) { false } catch (_: java.io.IOException) { true }
        try {
            assertEquals(4, sockets.reversed().count { closed(it, 300) })
            busy.stop()
            assertTrue(sockets.all { closed(it, 6_000) })
        } finally {
            sockets.forEach(Socket::close)
        }
    }

    @Test
    fun `values are never sent in plain text`() {
        val p = phone()
        p.connect(session.code)
        p.send(PhoneAction.SubmitForm(1, mapOf("email" to "person@example.com")))
        assertTrue(!p.lastBox!!.contains("person"))
    }

    @Test
    fun `serves the page with security headers`() {
        OkHttpClient().newCall(Request.Builder().url("http://127.0.0.1:${server.port}/").build()).execute().use {
            assertEquals(200, it.code)
            assertEquals("no-store", it.header("Cache-Control"))
            assertTrue(it.header("Content-Security-Policy")!!.contains("script-src 'self'"))
        }
    }

    @Test
    fun `requests for another host name are refused`() {
        Socket(loopback, server.port).use { socket ->
            socket.getOutputStream().write("GET / HTTP/1.1\r\nHost: evil.example.com\r\n\r\n".toByteArray())
            val status = socket.getInputStream().bufferedReader().readLine()
            assertTrue(status, status.startsWith("HTTP/1.1 421"))
        }
    }

    @Test
    fun `oversized bodies are refused`() {
        Socket(loopback, server.port).use { socket ->
            socket.getOutputStream().write("POST /api/msg HTTP/1.1\r\nHost: 127.0.0.1:${server.port}\r\nContent-Length: 999999\r\n\r\n".toByteArray())
            assertTrue(socket.getInputStream().bufferedReader().readLine().startsWith("HTTP/1.1 413"))
        }
    }

    @Test
    fun `uses the next free port when 8099 is taken`() {
        ServerSocket().use { blocker ->
            blocker.bind(java.net.InetSocketAddress(loopback, 18200))
            val other = PairingHttpServer(loopback, { error("unused") }, firstPort = 18200)
            assertEquals(18201, other.start())
            other.stop()
        }
    }
}
