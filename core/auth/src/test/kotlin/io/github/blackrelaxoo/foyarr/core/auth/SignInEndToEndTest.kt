package io.github.blackrelaxoo.foyarr.core.auth

import io.github.blackrelaxoo.foyarr.core.auth.pairing.AssetSource
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingHttpServer
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingSession
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhonePageEndpoint
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneReply
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneScreen
import io.github.blackrelaxoo.foyarr.core.auth.invite.Invitation
import io.github.blackrelaxoo.foyarr.core.auth.invite.InvitationLink
import io.github.blackrelaxoo.foyarr.core.auth.invite.ProxyHint
import io.github.blackrelaxoo.foyarr.core.auth.signin.Problem
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInFlow
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInState
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProbeResult
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallengeException
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerProbe
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.network.UnreachableReason
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSeerr
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.InetAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.LoginBrowser

/**
 * The phase 1 acceptance test, end to end on real sockets: a phone (Kotlin version of the phone
 * page) pairs with the TV's phone page server, enters the server address, and answers the proxy's
 * sign-in forms that the TV reads in its browser. The TV's browser is [JsoupBrowser] and, with
 * `-Pfoyarr.browsers=chromium`, also Chromium running the app's own login scripts; the
 * proxy and Jellyfin are fakes. Covers: no proxy, email plus code, wrong code, expired session,
 * unreachable server, Pangolin-like login, Google-only and passkey-only pages, unreadable pages.
 */
@RunWith(Parameterized::class)
class SignInEndToEndTest(private val engine: String) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun engines(): List<String> = listOf("jsoup") + BrowserDriver.enabledBrowsers
    }

    private lateinit var proxy: FakeProxy
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val session = MutableServerSession()
    private val storage = InMemoryCookieStorage()
    private val cookieJar = HostBoundCookieJar(session, storage)
    private val monitor = ProxySessionMonitor()
    private lateinit var client: OkHttpClient
    private lateinit var probe: ServerProbe
    private lateinit var server: PairingHttpServer
    private lateinit var pairing: PairingSession
    private lateinit var flow: SignInFlow
    private lateinit var phone: TestPhone
    private lateinit var browser: LoginBrowser
    private val browsers = mutableListOf<AutoCloseable>()

    @Before
    fun setUp() {
        proxy = FakeProxy()
        client = FoyarrHttpClient.create(session, cookieJar, ClientIdentity("Foyarr", "test", "TV", "dev1"), monitor, "Foyarr/test")
            .newBuilder()
            .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager)
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        probe = ServerProbe(client)
    }

    @After
    fun tearDown() {
        if (::server.isInitialized) server.stop()
        scope.cancel()
        browsers.forEach(AutoCloseable::close)
        proxy.close()
    }

    private fun startTv(knownAddress: ServerAddress? = null, today: java.time.LocalDate = java.time.LocalDate.now()) {
        browser = if (engine == "jsoup") JsoupBrowser() else ChromiumLoginBrowser(engine).also { browsers += it }
        flow = SignInFlow(scope, session, cookieJar, probe, { browser }, knownAddress, today = { today })
        pairing = PairingSession()
        server = PairingHttpServer(InetAddress.getByName("127.0.0.1"), PhonePageEndpoint(pairing, flow, AssetSource { null }), firstPort = 18300)
        server.start()
        phone = TestPhone("http://127.0.0.1:${server.port}/".toHttpUrl())
        flow.start()
    }

    /** Polls like the phone page does until [predicate] matches. */
    private fun awaitScreen(timeoutMs: Long = 30_000, predicate: (PhoneScreen) -> Boolean): PhoneScreen {
        val end = System.currentTimeMillis() + timeoutMs
        var last: PhoneReply? = null
        while (System.currentTimeMillis() < end) {
            last = phone.send(PhoneAction.Poll)
            if (last != null && predicate(last.screen)) return last.screen
            Thread.sleep(50)
        }
        fail("Phone never showed the expected screen; last: ${last?.screen}, TV: ${flow.state.value}")
        error("unreachable")
    }

    private fun awaitTv(timeoutMs: Long = 30_000, predicate: (SignInState) -> Boolean): SignInState {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            flow.state.value.let { if (predicate(it)) return it }
            Thread.sleep(20)
        }
        fail("TV never reached the expected state; last: ${flow.state.value}")
        error("unreachable")
    }

    private fun connectAndEnterAddress(address: String = proxy.appUrl.toString()) {
        assertEquals(PhoneScreen.ServerAddress(), phone.connect(pairing.code)!!.screen)
        phone.send(PhoneAction.ServerAddress(address))
    }

    private fun answer(form: PhoneScreen.Form, vararg values: String, button: String? = null) {
        phone.send(PhoneAction.SubmitForm(form.step, form.fields.map { it.id }.zip(values).toMap(), button))
    }

    private fun apiCallWorks(): Boolean {
        val token = proxy.jellyfin.issueToken("demo")
        session.set(session.current()!!.copy(accessToken = token))
        return client.newCall(Request.Builder().url(proxy.appUrl.resolve("/Users/Me")!!).build()).execute().use { it.code == 200 }
    }

    // --- Acceptance cases --------------------------------------------------------------------------

    @Test
    fun `no proxy - signed in right after the address`() {
        startTv()
        connectAndEnterAddress()
        assertTrue(awaitScreen { it is PhoneScreen.Done } is PhoneScreen.Done)
        assertEquals("12.4.0", awaitTv { it.phase == SignInState.Phase.SIGNED_IN }.server!!.version)
        assertTrue(apiCallWorks())
    }

    @Test
    fun `cloudflare access - email plus code`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        startTv()
        connectAndEnterAddress()

        val emailForm = awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form
        assertEquals("email", emailForm.purpose)
        assertEquals("email", emailForm.fields.single().kind)
        assertEquals(1, emailForm.step)
        answer(emailForm, "person@example.com")

        val codeForm = awaitScreen { it is PhoneScreen.Form && it.purpose == "email_code" } as PhoneScreen.Form
        assertEquals("code", codeForm.fields.single().kind)
        answer(codeForm, proxy.sentCodes.getValue("person@example.com"))

        awaitScreen { it is PhoneScreen.Done }
        awaitTv { it.phase == SignInState.Phase.SIGNED_IN }
        assertTrue(storage.load("localhost").any { it.name == FakeProxy.SESSION_COOKIE })
        assertTrue(probe.probeBlocking(ServerAddress.of(proxy.appUrl)) is ProbeResult.Jellyfin)
        assertTrue(apiCallWorks())
    }

    /** A Seerr connected directly may stand behind a proxy of its own (IDEAS, "The connection without the plugin"). */
    private fun startAtSeerr(session: MutableServerSession = MutableServerSession(), upstream: ((FakeSeerr) -> (mockwebserver3.RecordedRequest) -> mockwebserver3.MockResponse) = { it::handle }): FakeSeerr {
        val seerr = FakeSeerr()
        proxy.upstream = upstream(seerr)
        val address = ServerAddress.of(proxy.appUrl)
        // As in the app: Jellyfin is the server in use, Seerr is only allowed to keep cookies.
        this.session.set(ServerSession(ServerAddress.parse("https://jellyfin.example.com")!!, "jellyfin-token"))
        this.session.setSaved(listOf(ServerSession(address)))
        browser = if (engine == "jsoup") JsoupBrowser() else ChromiumLoginBrowser(engine).also { browsers += it }
        flow = SignInFlow(scope, session, cookieJar, ServerProbe.ofSeerr(client), { browser }, address, seerr = true)
        pairing = PairingSession()
        server = PairingHttpServer(InetAddress.getByName("127.0.0.1"), PhonePageEndpoint(pairing, flow, AssetSource { null }), firstPort = 18300)
        server.start()
        phone = TestPhone("http://127.0.0.1:${server.port}/".toHttpUrl())
        flow.start()
        return seerr
    }

    @Test
    fun `Seerr behind a proxy of its own - signed in, and Jellyfin stays the server in use`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        val seerr = startAtSeerr()
        phone.connect(pairing.code)
        answer(awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form, "person@example.com")
        answer(awaitScreen { it is PhoneScreen.Form && it.purpose == "email_code" } as PhoneScreen.Form, proxy.sentCodes.getValue("person@example.com"))
        awaitScreen { it is PhoneScreen.Done }
        assertEquals("Seerr", awaitTv { it.phase == SignInState.Phase.SIGNED_IN }.server!!.name)
        assertEquals("jellyfin.example.com", session.current()!!.address.host)
        assertTrue(ServerProbe.ofSeerr(client).probeBlocking(ServerAddress.of(proxy.appUrl)) is ProbeResult.Jellyfin)
        assertTrue("nothing of Jellyfin's goes to Seerr", seerr.received.none { it.headers["Authorization"] != null })
    }

    @Test
    fun `Seerr's address answers with something else - both screens say so`() {
        startAtSeerr(upstream = { proxy.jellyfin::handle })
        phone.connect(pairing.code)
        awaitTv { it.problem == Problem.NotSeerr }
        assertEquals("not_seerr", Problem.NotSeerr.code)
    }

    @Test
    fun `cloudflare access - wrong code shows the proxy's error, then the right code works`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        startTv()
        connectAndEnterAddress()
        answer(awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form, "person@example.com")
        val codeForm = awaitScreen { it is PhoneScreen.Form && it.purpose == "email_code" } as PhoneScreen.Form
        val right = proxy.sentCodes.getValue("person@example.com")
        answer(codeForm, if (right == "111111") "222222" else "111111")

        val retry = awaitScreen { it is PhoneScreen.Form && it.error != null } as PhoneScreen.Form
        assertEquals("email_code", retry.purpose)
        assertTrue(retry.error!!.contains("not valid"))
        assertTrue(retry.step > codeForm.step)
        assertEquals(SignInState.Phase.PROXY_SIGN_IN, flow.state.value.phase)
        assertTrue(!proxy.hasSessions())

        answer(retry, right)
        awaitScreen { it is PhoneScreen.Done }
        assertTrue(apiCallWorks())
    }

    @Test
    fun `cloudflare access - send the code again, then the new code works`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        startTv()
        connectAndEnterAddress()
        answer(awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form, "person@example.com")
        val codeForm = awaitScreen { it is PhoneScreen.Form && it.purpose == "email_code" } as PhoneScreen.Form
        assertEquals(6, codeForm.fields.single().length)
        val resend = codeForm.buttons.single { !it.primary }
        assertEquals("Send the code again", resend.label)
        val sentBefore = proxy.loginRequests.count { it.url.encodedPath == "/cdn-cgi/access/email" }
        phone.send(PhoneAction.SubmitForm(codeForm.step, emptyMap(), resend.id))

        val again = awaitScreen { it is PhoneScreen.Form && it.purpose == "email_code" && it.step > codeForm.step } as PhoneScreen.Form
        assertEquals(sentBefore + 1, proxy.loginRequests.count { it.url.encodedPath == "/cdn-cgi/access/email" })
        answer(again, proxy.sentCodes.getValue("person@example.com"))
        awaitScreen { it is PhoneScreen.Done }
        assertTrue(apiCallWorks())
    }

    @Test
    fun `cloudflare access - several methods, email code is chosen automatically`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        proxy.cloudflareProviders = listOf("google", "otp")
        startTv()
        connectAndEnterAddress()
        val form = awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form
        assertEquals("email", form.purpose)
    }

    @Test
    fun `cloudflare access - google only is reported, not failing silently`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        proxy.cloudflareProviders = listOf("google")
        startTv()
        connectAndEnterAddress()
        assertEquals(PhoneScreen.Unsupported("google"), awaitScreen { it is PhoneScreen.Unsupported })
        assertEquals(Problem.Unsupported(io.github.blackrelaxoo.foyarr.core.auth.proxylogin.UnsupportedReason.GOOGLE), awaitTv { it.phase == SignInState.Phase.PROBLEM }.problem)
    }

    @Test
    fun `passkey only is reported`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        proxy.passkeyOnly = true
        startTv()
        connectAndEnterAddress()
        assertEquals(PhoneScreen.Unsupported("passkey"), awaitScreen { it is PhoneScreen.Unsupported })
    }

    @Test
    fun `expired session - sign in once more, then api calls work again`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        startTv()
        connectAndEnterAddress()
        answer(awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form, "person@example.com")
        answer(awaitScreen { it is PhoneScreen.Form && it.purpose == "email_code" } as PhoneScreen.Form, proxy.sentCodes.getValue("person@example.com"))
        awaitScreen { it is PhoneScreen.Done }
        assertTrue(apiCallWorks())

        proxy.expireSessions()
        try {
            client.newCall(Request.Builder().url(proxy.appUrl.resolve("/Users/Me")!!).build()).execute().close()
            fail("An expired proxy session must fail as a proxy challenge")
        } catch (e: ProxyChallengeException) {
            assertNotNull(e.challenge)
        }

        // "Sign in once more": the address is known, the phone goes straight to the proxy form.
        server.stop()
        startTv(knownAddress = ServerAddress.of(proxy.appUrl))
        assertTrue(phone.connect(pairing.code)!!.screen is PhoneScreen.Working)
        val form = awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form
        answer(form, "person@example.com")
        answer(awaitScreen { it is PhoneScreen.Form && it.purpose == "email_code" } as PhoneScreen.Form, proxy.sentCodes.getValue("person@example.com"))
        awaitScreen { it is PhoneScreen.Done }
        assertTrue(apiCallWorks())
    }

    @Test
    fun `unreachable server is explained and the address can be corrected`() {
        startTv()
        val closed = java.net.ServerSocket(0).use { it.localPort }
        connectAndEnterAddress("https://127.0.0.1:$closed")
        val screen = awaitScreen { it is PhoneScreen.ServerAddress && it.error != null } as PhoneScreen.ServerAddress
        assertEquals("unreachable_connection_refused", screen.error)
        assertEquals(Problem.Unreachable(UnreachableReason.CONNECTION_REFUSED), flow.state.value.problem)

        phone.send(PhoneAction.ServerAddress(proxy.appUrl.toString()))
        awaitScreen { it is PhoneScreen.Done }
    }

    @Test
    fun `invitation link - the proxy changed since, the TV still finds it`() {
        // Invited when there was no proxy; now Cloudflare Access is in front. The hint is only a
        // hint: the TV probes and follows what it meets.
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        startTv()
        val link = InvitationLink.create(
            "https://example.com/invite/",
            Invitation(ServerAddress.of(proxy.appUrl), serverName = "Home", proxy = ProxyHint.NONE, expires = java.time.LocalDate.now().plusDays(7)),
        )
        connectAndEnterAddress(link)
        val emailForm = awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form
        assertEquals("email", emailForm.purpose)
        answer(emailForm, "person@example.com")
        val codeForm = awaitScreen { it is PhoneScreen.Form && it.purpose == "email_code" } as PhoneScreen.Form
        answer(codeForm, proxy.sentCodes.getValue("person@example.com"))
        awaitScreen { it is PhoneScreen.Done }
        awaitTv { it.phase == SignInState.Phase.SIGNED_IN }
        assertEquals(ServerAddress.of(proxy.appUrl), flow.address)
    }

    @Test
    fun `expired invitation is explained and a plain address still works`() {
        startTv(today = java.time.LocalDate.of(2026, 3, 9))
        val link = InvitationLink.create(
            "https://example.com/invite/",
            Invitation(ServerAddress.of(proxy.appUrl), expires = java.time.LocalDate.of(2026, 3, 8)),
        )
        connectAndEnterAddress(link)
        val screen = awaitScreen { it is PhoneScreen.ServerAddress && it.error != null } as PhoneScreen.ServerAddress
        assertEquals("invitation_expired:2026-03-08", screen.error)
        assertEquals(Problem.InvitationExpired(java.time.LocalDate.of(2026, 3, 8)), flow.state.value.problem)

        phone.send(PhoneAction.ServerAddress(proxy.appUrl.toString()))
        awaitScreen { it is PhoneScreen.Done }
    }

    @Test
    fun `invitation link on its last day still works`() {
        startTv(today = java.time.LocalDate.of(2026, 3, 8))
        connectAndEnterAddress(
            InvitationLink.create("https://example.com/invite/", Invitation(ServerAddress.of(proxy.appUrl), expires = java.time.LocalDate.of(2026, 3, 8))),
        )
        awaitScreen { it is PhoneScreen.Done }
    }

    @Test
    fun `invalid address is refused on the phone`() {
        startTv()
        connectAndEnterAddress("not a url")
        assertEquals("invalid_address", (awaitScreen { it is PhoneScreen.ServerAddress && it.error != null } as PhoneScreen.ServerAddress).error)
    }

    @Test
    fun `old jellyfin is explained`() {
        proxy.jellyfin.version = "10.10.7"
        startTv()
        connectAndEnterAddress()
        assertEquals("old_server:10.10.7", (awaitScreen { it is PhoneScreen.ServerAddress && it.error != null } as PhoneScreen.ServerAddress).error)
    }

    @Test
    fun `pangolin-like proxy - email and password, then authenticator code`() {
        proxy.mode = FakeProxy.Mode.PANGOLIN
        startTv()
        connectAndEnterAddress()
        val credentials = awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form
        assertEquals(listOf("email", "password"), credentials.fields.map { it.kind })
        assertEquals(listOf("Email", "Password"), credentials.fields.map { it.label })
        answer(credentials, "person@example.com", "wrong")
        val again = awaitScreen { it is PhoneScreen.Form && it.error != null } as PhoneScreen.Form
        assertEquals("Incorrect email or password", again.error)
        answer(again, "person@example.com", proxy.pangolinPassword)
        val otp = awaitScreen { it is PhoneScreen.Form && it.fields.singleOrNull()?.kind == "code" } as PhoneScreen.Form
        assertEquals("Authenticator code", otp.fields.single().label)
        answer(otp, "424242")
        awaitScreen { it is PhoneScreen.Done }
        assertTrue(apiCallWorks())
    }

    @Test
    fun `remote keyboard fallback for a page that cannot be read`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        startTv()
        connectAndEnterAddress()
        awaitScreen { it is PhoneScreen.Form }
        flow.useRemote()
        assertEquals(PhoneScreen.RemoteKeyboard("remote"), awaitScreen { it is PhoneScreen.RemoteKeyboard })
        assertTrue(flow.state.value.showBrowser)
        phone.send(PhoneAction.TypeText("person@"))
        phone.send(PhoneAction.TypeText("example.com"))
        phone.send(PhoneAction.Submit)
        // Generous waits: CI machines run several test tasks at once.
        val end = System.currentTimeMillis() + 20_000
        while (!proxy.sentCodes.containsKey("person@example.com") && System.currentTimeMillis() < end) Thread.sleep(20)
        assertTrue("typed email reached the proxy", proxy.sentCodes.containsKey("person@example.com"))
        // A person types only once the code page shows; wait for it like they would.
        val until = System.currentTimeMillis() + 20_000
        while (browser.currentUrl()?.encodedPath != "/cdn-cgi/access/email" && System.currentTimeMillis() < until) Thread.sleep(50)
        Thread.sleep(500)
        phone.send(PhoneAction.TypeText(proxy.sentCodes.getValue("person@example.com")))
        phone.send(PhoneAction.Submit)
        awaitScreen { it is PhoneScreen.Done }
    }

    @Test
    fun `remote only - address typed on the tv, sign-in page shown full screen`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        startTv()
        flow.useRemote()
        assertTrue(!flow.enterAddress("not a url"))
        assertEquals(Problem.InvalidAddress, flow.state.value.problem)
        assertTrue(flow.enterAddress(proxy.appUrl.toString()))
        val tv = awaitTv { it.phase == SignInState.Phase.REMOTE_KEYBOARD }
        assertTrue(tv.showBrowser)
    }

    @Test
    fun `basic auth proxy is reported as unsupported`() {
        proxy.mode = FakeProxy.Mode.BASIC_AUTH
        startTv()
        connectAndEnterAddress()
        assertEquals(PhoneScreen.Unsupported("basic_auth"), awaitScreen { it is PhoneScreen.Unsupported })
    }
}
