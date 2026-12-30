package io.github.blackrelaxoo.foyarr.core.auth

import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneScreen
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.ProxyLogin
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.SilentSignIn
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.StepTwoHint
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.UnsupportedReason
import io.github.blackrelaxoo.foyarr.core.auth.signin.Problem
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInState
import io.github.blackrelaxoo.foyarr.core.network.CustomHeader
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallenge
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallengeException
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeNetBird
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeNetBird.Method
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeNetBird.Provider
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * The main case of milestone 6: Jellyfin behind NetBird's reverse proxy, with each way to sign in.
 * With `-Pfoyarr.browsers=chromium` the TV's own login scripts work on a page drawn and sent by a
 * script, as NetBird's is; the providers that need scripts run only there.
 */
@RunWith(Parameterized::class)
class NetBirdSignInTest(engine: String) : SignInSetup(engine) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun engines(): List<String> = listOf("jsoup") + BrowserDriver.enabledBrowsers
    }

    private val netBird get() = proxy.netBird
    private val scripts get() = engine != "jsoup"

    @Before
    fun behindNetBird() {
        proxy.mode = FakeProxy.Mode.NETBIRD
    }

    private fun form(purpose: String? = null, after: Int = 0) =
        awaitScreen { it is PhoneScreen.Form && it.step > after && (purpose == null || it.purpose == purpose) } as PhoneScreen.Form

    private fun done() {
        awaitScreen { it is PhoneScreen.Done }
        val state = awaitTv { it.phase == SignInState.Phase.SIGNED_IN }
        assertEquals(ProxyLogin.Kind.NETBIRD, state.proxyKind)
        val cookie = storage.load("localhost").single { it.name == FakeNetBird.SESSION_COOKIE }
        assertTrue(apiCallWorks())
        assertFalse("the session is never in the log", AppLog.export().contains(cookie.value))
        assertFalse(AppLog.export().contains(netBird.password))
        assertFalse(AppLog.export().contains(netBird.userPassword))
    }

    private fun unsupported(reason: UnsupportedReason) {
        assertEquals(PhoneScreen.Unsupported(reason.code), awaitScreen { it is PhoneScreen.Unsupported })
        assertEquals(Problem.Unsupported(reason), awaitTv { it.phase == SignInState.Phase.PROBLEM }.problem)
    }

    @Test
    fun `password - on NetBird's page on the server's own address`() {
        startTv()
        connectAndEnterAddress()
        val form = form("netbird_password")
        assertEquals("password", form.fields.single().kind)
        assertEquals("netbird_sign_in", form.buttons.single().label)
        assertEquals(StepTwoHint.PASSWORD, flow.state.value.stepTwoHint)
        answer(form, netBird.password, button = form.buttons.single().id)
        done()
    }

    @Test
    fun `password - wrong twice, each time the phone asks again and says why`() {
        startTv()
        connectAndEnterAddress()
        val first = form("netbird_password")
        assertNull(first.error)
        answer(first, "wrong")
        val second = form("netbird_password", after = first.step)
        assertEquals("netbird_wrong", second.error)
        val asked = System.currentTimeMillis()
        answer(second, "wrong again")
        val third = form("netbird_password", after = second.step)
        assertEquals("netbird_wrong", third.error)
        assertTrue("the same error again is noticed at once", System.currentTimeMillis() - asked < 8_000)
        answer(third, netBird.password)
        done()
    }

    @Test
    fun `password - too many attempts, with the time to wait`() {
        assumeTrue(scripts)
        startTv()
        connectAndEnterAddress()
        var form = form("netbird_password")
        repeat(6) {
            answer(form, "wrong $it")
            form = form("netbird_password", after = form.step)
        }
        assertEquals("netbird_wait:30", form.error)
        netBird.forgetFailures()
        answer(form, netBird.password)
        done()
    }

    @Test
    fun `PIN - one field on the phone, six on the page`() {
        netBird.methods = setOf(Method.PIN)
        startTv()
        connectAndEnterAddress()
        val form = form("netbird_pin")
        assertEquals(6, form.fields.single().length)
        assertEquals("code", form.fields.single().kind)
        assertEquals(StepTwoHint.PIN, flow.state.value.stepTwoHint)

        answer(form, "123")
        val short = form("netbird_pin", after = form.step)
        assertEquals("netbird_pin_length", short.error)
        answer(short, "111111")
        val wrong = form("netbird_pin", after = short.step)
        assertEquals("netbird_wrong", wrong.error)
        answer(wrong, "135 790")
        done()
        assertEquals("a PIN is sent once, not twice", 2, proxy.appRequests.count { it.method == "POST" && it.url.encodedPath == "/System/Info/Public" })
    }

    @Test
    fun `password, PIN and single sign-on - the phone offers all three`() {
        assumeTrue(scripts)
        netBird.methods = setOf(Method.PASSWORD, Method.PIN, Method.OIDC)
        startTv()
        connectAndEnterAddress()
        val password = form("netbird_password")
        assertEquals(listOf("netbird_sign_in", "netbird_use_pin", "netbird_use_sso"), password.buttons.map { it.label })
        phone.send(PhoneAction.SubmitForm(password.step, emptyMap(), password.buttons[1].id))
        val pin = form("netbird_pin")
        assertEquals(listOf("netbird_sign_in", "netbird_use_password", "netbird_use_sso"), pin.buttons.map { it.label })
        phone.send(PhoneAction.SubmitForm(pin.step, emptyMap(), pin.buttons[2].id))
        val provider = form(null, after = pin.step)
        answer(provider, netBird.user, netBird.userPassword)
        done()
    }

    @Test
    fun `single sign-on with NetBird's own provider - the only connector is chosen, a wrong password explained`() {
        netBird.methods = setOf(Method.OIDC)
        startTv()
        connectAndEnterAddress()
        val form = form()
        assertEquals(2, form.fields.size)
        answer(form, netBird.user, "wrong")
        val again = form(after = form.step)
        assertEquals("Invalid username or password.", again.error)
        answer(again, netBird.user, netBird.userPassword)
        done()
    }

    @Test
    fun `single sign-on - an authenticator app is set up with the QR code on the TV`() {
        netBird.methods = setOf(Method.OIDC)
        netBird.enrolsAuthenticator = true
        startTv()
        connectAndEnterAddress()
        answer(form(), netBird.user, netBird.userPassword)
        awaitTv { it.showBrowser }
        awaitScreen { it is PhoneScreen.RemoteKeyboard }
        phone.send(PhoneAction.TypeText(netBird.code))
        phone.send(PhoneAction.Submit)
        done()
        assertFalse(flow.state.value.showBrowser)
    }

    @Test
    fun `single sign-on with Google alone - said clearly`() {
        netBird.methods = setOf(Method.OIDC)
        netBird.connectors = listOf("Google")
        startTv()
        connectAndEnterAddress()
        unsupported(UnsupportedReason.NETBIRD_GOOGLE)
    }

    @Test
    fun `single sign-on with Google besides others - the others are offered`() {
        netBird.methods = setOf(Method.OIDC)
        netBird.connectors = listOf("Email", "Google", "Company")
        startTv()
        connectAndEnterAddress()
        val choice = form("choose")
        assertEquals(listOf("Continue with Email", "Continue with Company"), choice.buttons.map { it.label })
        phone.send(PhoneAction.SubmitForm(choice.step, emptyMap(), choice.buttons.first().id))
        answer(form(after = choice.step), netBird.user, netBird.userPassword)
        done()
    }

    @Test
    fun `Keycloak - user and password, then a code, each with its error`() {
        netBird.methods = setOf(Method.OIDC)
        netBird.provider = Provider.KEYCLOAK
        startTv()
        connectAndEnterAddress()
        val login = form()
        answer(login, netBird.user, "wrong")
        val again = form(after = login.step)
        assertEquals("Invalid username or password.", again.error)
        answer(again, netBird.user, netBird.userPassword)
        val code = form(after = again.step)
        assertEquals("code", code.fields.single().kind)
        answer(code, "000000")
        val codeAgain = form(after = code.step)
        assertEquals("Invalid code", codeAgain.error)
        answer(codeAgain, netBird.code)
        done()
    }

    @Test
    fun `Zitadel - login name and password on two pages`() {
        netBird.methods = setOf(Method.OIDC)
        netBird.provider = Provider.ZITADEL
        startTv()
        connectAndEnterAddress()
        val name = form()
        assertEquals(1, name.fields.size)
        answer(name, "nobody")
        val again = form(after = name.step)
        assertEquals("User could not be found", again.error)
        answer(again, netBird.user)
        val password = form(after = again.step)
        assertEquals("password", password.fields.single().kind)
        answer(password, netBird.userPassword)
        done()
    }

    @Test
    fun `Authentik - questions inside a component's shadow tree`() {
        assumeTrue(scripts)
        netBird.methods = setOf(Method.OIDC)
        netBird.provider = Provider.AUTHENTIK
        startTv()
        connectAndEnterAddress()
        val name = form()
        assertEquals("Email or username", name.fields.single().label)
        answer(name, netBird.user)
        val password = form(after = name.step)
        answer(password, "wrong")
        val again = form(after = password.step)
        assertEquals("Invalid password", again.error)
        answer(again, netBird.userPassword)
        done()
    }

    @Test
    fun `Microsoft - the number shows on the TV, and approving it in the app moves on`() {
        assumeTrue(scripts)
        netBird.methods = setOf(Method.OIDC)
        netBird.provider = Provider.MICROSOFT
        startTv()
        connectAndEnterAddress()
        val name = form()
        assertEquals("the hidden password field is not asked for", 1, name.fields.size)
        answer(name, netBird.user)
        answer(form(after = name.step), netBird.userPassword)
        awaitTv { it.showBrowser }
        netBird.approved = true
        val stay = form("choose")
        assertFalse(flow.state.value.showBrowser)
        assertEquals("Stay signed in?", stay.title)
        phone.send(PhoneAction.SubmitForm(stay.step, emptyMap(), stay.buttons.single { it.label == "Yes" }.id))
        done()
    }

    @Test
    fun `signed in but not allowed - the reason, and the next try starts with another person`() {
        netBird.methods = setOf(Method.OIDC)
        netBird.denied = "You are not authorized to access this service"
        startTv()
        connectAndEnterAddress()
        answer(form(), netBird.user, netBird.userPassword)
        unsupported(UnsupportedReason.NETBIRD_DENIED)
        netBird.denied = "Your account is pending approval by an administrator"
        phone.send(PhoneAction.ServerAddress(proxy.appUrl.toString()))
        flow.enterAddress(proxy.appUrl.toString())
        answer(form(), netBird.user, netBird.userPassword)
        awaitTv { it.problem == Problem.Unsupported(UnsupportedReason.NETBIRD_PENDING) }
    }

    @Test
    fun `the session ends after a day - asked once more, and with single sign-on often nothing to type`() {
        netBird.methods = setOf(Method.OIDC)
        startTv()
        connectAndEnterAddress()
        answer(form(), netBird.user, netBird.userPassword)
        done()
        netBird.expireSessions()
        try {
            client.newCall(Request.Builder().url(proxy.appUrl.resolve("/Users/Me")!!).build()).execute().close()
            fail("An expired session must not look like Jellyfin")
        } catch (e: ProxyChallengeException) {
            assertEquals(ProxyChallenge.NetBird.Kind.REDIRECT, (e.challenge as ProxyChallenge.NetBird).kind)
        }
        // The identity provider still knows the TV's browser.
        val known = browser
        flow = io.github.blackrelaxoo.foyarr.core.auth.signin.SignInFlow(scope, session, cookieJar, probe, { known }, ServerAddress.of(proxy.appUrl))
        flow.start()
        awaitTv { it.phase == SignInState.Phase.SIGNED_IN }
        assertTrue(apiCallWorks())
    }

    @Test
    fun `the session ends after a day - with a password the phone asks for it again`() {
        startTv()
        connectAndEnterAddress()
        answer(form(), netBird.password)
        done()
        netBird.expireSessions()
        server.stop()
        startTv(knownAddress = ServerAddress.of(proxy.appUrl))
        phone.connect(pairing.code)
        answer(form("netbird_password"), netBird.password)
        done()
    }

    @Test
    fun `with the remote - NetBird's page stays on the TV until it is answered`() {
        startTv()
        flow.useRemote()
        connectAndEnterAddress()
        awaitTv { it.showBrowser }
        Thread.sleep(2_000)
        assertTrue("the page on the server's address is not taken for the server", flow.state.value.showBrowser)
        phone.send(PhoneAction.TypeText(netBird.password))
        phone.send(PhoneAction.Submit)
        done()
    }

    // --- Header authentication ---------------------------------------------------------------------

    private fun startWithHeader(vararg headers: CustomHeader) {
        this.headers = headers.toList()
        startTv()
        connectAndEnterAddress()
    }

    @Test
    fun `header - no sign-in page, and Jellyfin's own sign-in still works`() {
        netBird.methods = setOf(Method.HEADER)
        val arrived = java.util.concurrent.CopyOnWriteArrayList<String?>()
        proxy.upstream = { request -> arrived += request.headers[netBird.headerName]; proxy.jellyfin.handle(request) }
        startWithHeader(CustomHeader(netBird.headerName, netBird.headerValues.first()))
        awaitScreen { it is PhoneScreen.Done }
        assertTrue(apiCallWorks())
        assertTrue("NetBird takes the header away", arrived.isNotEmpty() && arrived.all { it == null })
        assertFalse(AppLog.export().contains(netBird.headerValues.first()))
    }

    @Test
    fun `header - none entered, a wrong one, and one of another name are explained`() {
        netBird.methods = setOf(Method.HEADER)
        startWithHeader()
        unsupported(UnsupportedReason.NETBIRD_HEADER)
        headers = listOf(CustomHeader(netBird.headerName, "wrong"))
        flow.enterAddress(proxy.appUrl.toString())
        awaitTv { it.problem == Problem.Unsupported(UnsupportedReason.NETBIRD_HEADER_WRONG) }
        headers = listOf(CustomHeader("X-Other", netBird.headerValues.first()))
        flow.enterAddress(proxy.appUrl.toString())
        awaitTv { it.phase == SignInState.Phase.CHECKING_SERVER || it.problem == Problem.Unsupported(UnsupportedReason.NETBIRD_HEADER_WRONG) }
        awaitTv { it.problem == Problem.Unsupported(UnsupportedReason.NETBIRD_HEADER_WRONG) }
        assertTrue(browsers.isEmpty() || !flow.state.value.showBrowser)
    }

    @Test
    fun `header - Basic Auth in NetBird collides with Jellyfin's own header and is explained`() {
        netBird.methods = setOf(Method.HEADER)
        netBird.headerName = "Authorization"
        startWithHeader()
        unsupported(UnsupportedReason.NETBIRD_AUTHORIZATION)
    }

    @Test
    fun `header - too many wrong ones block for a while`() {
        netBird.methods = setOf(Method.HEADER)
        startWithHeader(CustomHeader(netBird.headerName, "wrong"))
        awaitTv { it.problem != null }
        repeat(6) { probe.probeBlocking(ServerAddress.of(proxy.appUrl)) }
        flow.enterAddress(proxy.appUrl.toString())
        awaitTv { it.problem == Problem.Unsupported(UnsupportedReason.NETBIRD_TOO_MANY) }
    }

    // --- Not reachable for this TV --------------------------------------------------------------

    @Test
    fun `NetBird-Only and address rules - no sign-in is offered that cannot work`() {
        netBird.netBirdOnly = true
        startTv()
        connectAndEnterAddress()
        unsupported(UnsupportedReason.NETBIRD_NOT_FOUND)
        netBird.netBirdOnly = false
        netBird.forbidden = true
        flow.enterAddress(proxy.appUrl.toString())
        awaitTv { it.problem == Problem.Unsupported(UnsupportedReason.NETBIRD_FORBIDDEN) }
    }

    // --- Seerr next to Jellyfin ------------------------------------------------------------------

    @Test
    fun `a second address behind NetBird - in without typing with single sign-on, never with its sign-in page`() {
        val target = proxy.appUrl
        session.setSaved(listOf(ServerSession(ServerAddress.of(target))))
        browser = if (engine == "jsoup") JsoupBrowser() else ChromiumLoginBrowser(engine).also { browsers += it }
        assertFalse("a page that asks for a password is not signed in", runBlocking { SilentSignIn(cookieJar).signIn(browser, target) })
        assertTrue(storage.load("localhost").isEmpty())

        // Signed in to Jellyfin before: the identity provider knows this browser.
        netBird.methods = setOf(Method.OIDC, Method.HEADER)
        startTv()
        connectAndEnterAddress()
        answer(form(), netBird.user, netBird.userPassword)
        done()
        netBird.expireSessions()
        storage.save("localhost", emptyList())
        assertTrue(runBlocking { SilentSignIn(cookieJar).signIn(browser, target) })
        assertTrue(netBird.hasSessions())
    }
}
