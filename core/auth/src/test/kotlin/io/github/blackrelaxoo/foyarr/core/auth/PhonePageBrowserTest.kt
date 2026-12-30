package io.github.blackrelaxoo.foyarr.core.auth

import io.github.blackrelaxoo.foyarr.core.auth.pairing.AssetSource
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingHttpServer
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingSession
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneBridge
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneScreen
import io.github.blackrelaxoo.foyarr.core.auth.pairing.RemoteKey
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhonePageEndpoint
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInFlow
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInState
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerProbe
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeNetBird
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.io.File
import java.net.InetAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * The real phone page (HTML, CSS, JS from the APK assets) in a real browser engine at phone size,
 * talking to the real TV-side pairing server, which drives the sign-in against the fake proxy.
 * Runs only when `-Pfoyarr.browsers=chromium[,webkit]` is given and Node with Playwright is
 * installed; CI runs it in its own job. Screenshots go to `build/reports/phone-page/`.
 */
@RunWith(Parameterized::class)
class PhonePageBrowserTest(private val browserType: String, private val lang: String) {

    companion object {

        @JvmStatic
        @Parameterized.Parameters(name = "{0} {1}")
        fun cases(): List<Array<String>> =
            (BrowserDriver.enabledBrowsers.ifEmpty { listOf("none") }).flatMap { b -> listOf("en", "de").map { arrayOf(b, it) } }

        /** One expected text per screen and language, so the test also checks the translation is used. */
        private val TEXT = mapOf(
            "server" to mapOf("en" to "Your Jellyfin server", "de" to "Dein Jellyfin-Server"),
            "refused" to mapOf("en" to "refused the connection", "de" to "Verbindung abgelehnt"),
            "email" to mapOf("en" to "Your email address", "de" to "Deine E-Mail-Adresse"),
            "code" to mapOf("en" to "Enter the code from the email", "de" to "Code aus der Mail eingeben"),
            "sentTo" to mapOf("en" to "We sent it to person@example.com", "de" to "Wir haben ihn an person@example.com geschickt"),
            "sixDigit" to mapOf("en" to "Six-digit code", "de" to "Sechsstelliger Code"),
            "resend" to mapOf("en" to "Send the code again", "de" to "Code noch einmal senden"),
            "connected" to mapOf("en" to "Connected to “Living room TV”", "de" to "Verbunden mit „Living room TV“"),
            "done" to mapOf("en" to "The TV does the rest", "de" to "Der Fernseher macht den Rest"),
            "wrongPairing" to mapOf("en" to "4 attempts left", "de" to "Noch 4 Versuche"),
            "busy" to mapOf("en" to "Another phone is already connected", "de" to "Ein anderes Handy ist schon mit dem Fernseher verbunden"),
            "lost" to mapOf("en" to "connection to the TV was lost", "de" to "Verbindung zum Fernseher ist weg"),
            "google" to mapOf("en" to "only allows Google sign-in", "de" to "nur die Anmeldung mit Google"),
            "remote" to mapOf("en" to "Type for the TV", "de" to "Für den Fernseher tippen"),
            "nothing" to mapOf("en" to "Nothing is playing", "de" to "Gerade läuft nichts"),
            "bye" to mapOf("en" to "Disconnected from the TV", "de" to "Vom Fernseher getrennt"),
            "nbPassword" to mapOf("en" to "The server’s password", "de" to "Das Passwort des Servers"),
            "nbPin" to mapOf("en" to "Six-digit PIN", "de" to "Sechsstellige PIN"),
            "nbWrong" to mapOf("en" to "That was not right", "de" to "Das stimmt nicht"),
            "nbRefused" to mapOf("en" to "NetBird does not let the TV in", "de" to "NetBird lässt den Fernseher nicht durch"),
            "nbHeader" to mapOf("en" to "devices in that send a header", "de" to "die einen Header mitschicken"),
            "credentials" to mapOf("en" to "Authentication required", "de" to "Authentication required"),
        )
    }

    private lateinit var proxy: FakeProxy
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val session = MutableServerSession()
    private val cookieJar = HostBoundCookieJar(session, InMemoryCookieStorage())
    private lateinit var probe: ServerProbe
    private lateinit var server: PairingHttpServer
    private lateinit var pairing: PairingSession
    private lateinit var flow: SignInFlow
    private val drivers = mutableListOf<BrowserDriver>()
    private val shots = File("build/reports/phone-page/$browserType/$lang")

    @Before
    fun setUp() {
        assumeTrue("Browser tests are off; run with -Pfoyarr.browsers=chromium", browserType != "none")
        proxy = FakeProxy()
        val client = FoyarrHttpClient.create(session, cookieJar, ClientIdentity("Foyarr", "test", "TV", "dev1"), ProxySessionMonitor(), "Foyarr/test")
            .newBuilder()
            .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager)
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(2, TimeUnit.SECONDS)
            .build()
        probe = ServerProbe(client)
    }

    @After
    fun tearDown() {
        drivers.forEach(BrowserDriver::close)
        if (::server.isInitialized) server.stop()
        scope.cancel()
        if (::proxy.isInitialized) proxy.close()
    }

    private fun startTv() {
        val browser = JsoupBrowser()
        flow = SignInFlow(scope, session, cookieJar, probe, { browser }, null)
        pairing = PairingSession()
        val assets = AssetSource { name -> File("src/main/assets/phone/$name").takeIf(File::isFile)?.readBytes() }
        server = PairingHttpServer(InetAddress.getByName("127.0.0.1"), PhonePageEndpoint(pairing, flow, assets, tvName = "Living room TV"), firstPort = 18400)
        server.start()
        flow.start()
    }

    private val pageUrl get() = "http://127.0.0.1:${server.port}/"

    private fun phone(hash: String? = pairing.code): BrowserDriver = BrowserDriver(browserType).also {
        drivers += it
        it.call("open", "url" to pageUrl + (hash?.let { h -> "#$h" } ?: ""), "locale" to if (lang == "de") "de-DE" else "en-US")
    }

    private fun BrowserDriver.see(key: String) = call("waitText", "text" to TEXT.getValue(key).getValue(lang))

    /** Screenshot plus the checks every screen must pass at phone size. */
    private fun BrowserDriver.shot(name: String) {
        val layout = call("layout")
        assertFalse("$name scrolls sideways at phone width", layout.getValue("overflowX").jsonPrimitive.boolean)
        assertEquals("$name has touch targets below 44 px", 0, layout.getValue("smallTargets").jsonPrimitive.int)
        call("screenshot", "path" to File(shots, "$name.png").absolutePath)
    }

    @Test
    fun `cloudflare sign-in with unreachable server, wrong code and log download`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        startTv()
        val page = phone()
        page.see("server")
        assertEquals("server", page.call("focused").string("id"))
        page.shot("server-address")

        val closed = java.net.ServerSocket(0).use { it.localPort }
        page.call("fill", "sel" to "#server", "value" to "https://127.0.0.1:$closed")
        page.call("click", "sel" to "button.primary")
        page.see("refused")
        page.shot("server-unreachable")

        page.call("fill", "sel" to "#server", "value" to proxy.appUrl.toString())
        page.call("click", "sel" to "button.primary")
        page.see("email")
        assertEquals("email", page.call("attr", "sel" to "input", "name" to "autocomplete").string("value"))
        assertEquals("email", page.call("attr", "sel" to "input", "name" to "type").string("value"))
        page.shot("proxy-email")

        page.call("fill", "sel" to "input", "value" to "person@example.com")
        page.call("click", "sel" to "button.primary")
        page.see("code")
        page.see("sentTo")
        page.see("sixDigit")
        page.see("connected")
        page.see("resend")
        assertEquals("000000", page.call("attr", "sel" to "input", "name" to "placeholder").string("value"))
        assertEquals("6", page.call("attr", "sel" to "input", "name" to "maxlength").string("value"))
        assertEquals("one-time-code", page.call("attr", "sel" to "input", "name" to "autocomplete").string("value"))
        assertEquals("numeric", page.call("attr", "sel" to "input", "name" to "inputmode").string("value"))
        page.shot("proxy-code")

        val right = proxy.sentCodes.getValue("person@example.com")
        page.call("fill", "sel" to "input", "value" to if (right == "111111") "222222" else "111111")
        page.call("click", "sel" to "button.primary")
        page.call("waitText", "text" to "That code is not valid")
        page.shot("proxy-wrong-code")

        page.call("fill", "sel" to "input", "value" to right)
        page.call("click", "sel" to "button.primary")
        page.see("done")
        page.shot("done")
        assertEquals(SignInState.Phase.SIGNED_IN, flow.state.value.phase)

        AppLog.i("Test", "Signed in as person@example.com with code $right on ${proxy.appUrl.host}")
        val log = page.call("download", "sel" to "#log")
        assertEquals("foyarr-log.txt", log.string("name"))
        val text = log.string("text")
        assertTrue("log has content", text.isNotBlank())
        assertFalse("log contains the email", text.contains("person@example.com"))
        assertFalse("log contains the pairing code", text.contains(pairing.code))
        assertFalse("log contains the proxy code", text.contains(right))
        assertFalse("the code stays in the address bar", page.call("location").string("url").contains(pairing.code))
    }

    @Test
    fun `wrong pairing code, then the right one`() {
        startTv()
        val wrong = generateSequence { io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingCode.generate() }.first { it != pairing.code }
        val page = phone(wrong)
        page.see("wrongPairing")
        page.shot("pairing-wrong-code")
        page.call("fill", "sel" to "#code", "value" to pairing.code.lowercase().chunked(3).joinToString(" "))
        page.call("click", "sel" to "button.primary")
        page.see("server")
    }

    @Test
    fun `no code in the link asks for it`() {
        startTv()
        val page = phone(hash = null)
        page.call("waitSelector", "sel" to "#code")
        page.shot("pairing-enter-code")
        page.call("fill", "sel" to "#code", "value" to pairing.code)
        page.call("click", "sel" to "button.primary")
        page.see("server")
    }

    @Test
    fun `second phone is refused, lost connection is explained`() {
        startTv()
        val first = phone()
        first.see("server")
        val second = phone()
        second.see("busy")
        second.shot("pairing-busy")
        pairing.disconnectPhone()
        first.see("lost")
        first.shot("connection-lost")
    }

    @Test
    fun `google only proxy is explained`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        proxy.cloudflareProviders = listOf("google")
        startTv()
        val page = phone()
        page.see("server")
        page.call("fill", "sel" to "#server", "value" to proxy.appUrl.toString())
        page.call("click", "sel" to "button.primary")
        page.see("google")
        page.shot("unsupported-google")
    }

    /** Password, an error, the PIN and a refusal: Foyarr's own words in both languages. */
    @Test
    fun `NetBird - password, PIN and what it refuses`() {
        proxy.mode = FakeProxy.Mode.NETBIRD
        startTv()
        val page = phone()
        page.see("server")
        page.call("fill", "sel" to "#server", "value" to proxy.appUrl.toString())
        page.call("click", "sel" to "button.primary")
        page.see("nbPassword")
        assertEquals("password", page.call("attr", "sel" to "input", "name" to "type").string("value"))
        page.shot("netbird-password")
        page.call("fill", "sel" to "input", "value" to "wrong")
        page.call("click", "sel" to "button.primary")
        page.see("nbWrong")
        page.shot("netbird-wrong")
        page.call("fill", "sel" to "input", "value" to proxy.netBird.password)
        page.call("click", "sel" to "button.primary")
        page.see("done")
        proxy.expireSessions()
        flow.cancel()
        server.stop()

        proxy.netBird.methods = setOf(FakeNetBird.Method.PIN)
        startTv()
        val pin = phone()
        pin.see("server")
        pin.call("fill", "sel" to "#server", "value" to proxy.appUrl.toString())
        pin.call("click", "sel" to "button.primary")
        pin.see("nbPin")
        assertEquals("6", pin.call("attr", "sel" to "input", "name" to "maxlength").string("value"))
        pin.shot("netbird-pin")
        pin.call("fill", "sel" to "input", "value" to proxy.netBird.pin)
        pin.call("click", "sel" to "button.primary")
        pin.see("done")
        proxy.expireSessions()
        flow.cancel()
        server.stop()

        proxy.netBird.methods = setOf(FakeNetBird.Method.HEADER)
        startTv()
        val refused = phone()
        refused.see("server")
        refused.call("fill", "sel" to "#server", "value" to proxy.appUrl.toString())
        refused.call("click", "sel" to "button.primary")
        refused.see("nbRefused")
        refused.see("nbHeader")
        refused.shot("netbird-header")
    }

    @Test
    fun `pangolin credentials and remote keyboard`() {
        proxy.mode = FakeProxy.Mode.PANGOLIN
        startTv()
        val page = phone()
        page.see("server")
        page.call("fill", "sel" to "#server", "value" to proxy.appUrl.toString())
        page.call("click", "sel" to "button.primary")
        page.call("waitSelector", "sel" to "input[type=password]")
        page.see("credentials")
        assertEquals("current-password", page.call("attr", "sel" to "input[type=password]", "name" to "autocomplete").string("value"))
        page.shot("proxy-credentials")

        flow.useRemote()
        page.see("remote")
        page.shot("remote-keyboard")
        page.call("fill", "sel" to "#text", "value" to "person@example.com")
        page.call("click", "sel" to "button.primary")
        assertEquals("", page.call("value", "sel" to "#text").string("value"))
    }

    @Test
    fun `the phone as a remote control`() {
        val actions = java.util.concurrent.CopyOnWriteArrayList<PhoneAction>()
        val screen = java.util.concurrent.atomic.AtomicReference<PhoneScreen>(PhoneScreen.Remote())
        val bridge = object : PhoneBridge {
            override fun screen() = screen.get()
            override fun onAction(action: PhoneAction) { actions += action }
            override fun exportLog() = ""
        }
        pairing = PairingSession()
        val assets = AssetSource { name -> File("src/main/assets/phone/$name").takeIf(File::isFile)?.readBytes() }
        server = PairingHttpServer(InetAddress.getByName("127.0.0.1"), PhonePageEndpoint(pairing, bridge, assets, tvName = "Living room TV"), firstPort = 18400)
        server.start()
        val page = phone()
        page.see("nothing")
        page.shot("remote-control")

        page.call("click", "sel" to "#rc-up")
        page.call("click", "sel" to "#rc-ok")
        page.call("click", "sel" to "#rc-hold")
        page.call("fill", "sel" to "#text", "value" to "peri")
        // An update from the TV must not touch the text being typed.
        screen.set(PhoneScreen.Remote("Perihel", playing = true, positionMs = 60_000, durationMs = 5_400_000))
        page.call("waitText", "text" to "1:00 / 1:30:00")
        assertEquals("peri", page.call("value", "sel" to "#text").string("value"))
        page.shot("remote-control-playing")
        page.call("click", "sel" to "button[type=submit]")
        page.call("click", "sel" to "#rc-play_pause")
        page.call("click", "sel" to "#rc-subtitles")
        page.call("click", "sel" to "#rc-bye")
        page.see("bye")
        assertEquals(
            listOf(PhoneAction.Key(RemoteKey.UP), PhoneAction.Key(RemoteKey.OK), PhoneAction.Key(RemoteKey.HOLD), PhoneAction.TypeText("peri"), PhoneAction.Key(RemoteKey.PLAY_PAUSE), PhoneAction.Key(RemoteKey.SUBTITLES), PhoneAction.Bye),
            actions.toList(),
        )
        page.shot("remote-control-bye")
    }
}
