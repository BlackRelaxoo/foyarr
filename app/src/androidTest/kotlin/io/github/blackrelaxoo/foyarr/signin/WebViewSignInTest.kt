package io.github.blackrelaxoo.foyarr.signin

import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.blackrelaxoo.foyarr.core.auth.pairing.AssetSource
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneScreen
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.LoginScripts
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInFlow
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInState
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerProbe
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The proxy sign-in in the real Android WebView, on an emulator: the fake proxy runs inside the
 * test process, the WebView loads its login pages and the app's login scripts read and fill them.
 * The phone is played by calling the sign-in flow directly (the phone page itself is covered by
 * the browser tests in core:auth). Runs in the manually started "Android TV emulator" workflow.
 */
@RunWith(AndroidJUnit4::class)
class WebViewSignInTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var proxy: FakeProxy
    private lateinit var scenario: ActivityScenario<ComponentActivity>
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val session = MutableServerSession()
    private val storage = InMemoryCookieStorage()
    private val cookieJar = HostBoundCookieJar(session, storage)
    private lateinit var client: OkHttpClient
    private lateinit var flow: SignInFlow
    private val browsers = mutableListOf<WebViewLoginBrowser>()

    @Before
    fun setUp() {
        proxy = FakeProxy()
        WebViewLoginBrowser.testTrustedCertificateSha256 = TestTls.serverCertificateSha256.joinToString("") { "%02x".format(it) }
        client = FoyarrHttpClient.create(session, cookieJar, ClientIdentity("Foyarr", "test", "TV", "dev1"), ProxySessionMonitor(), "Foyarr/test")
            .newBuilder()
            .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager)
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
    }

    @After
    fun tearDown() {
        scope.cancel()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { browsers.forEach { it.clearCookies(); it.destroy() } }
        scenario.close()
        try { proxy.close() } catch (_: Exception) { } // already closed by the unreachable-server test
        WebViewLoginBrowser.testTrustedCertificateSha256 = null
    }

    private fun startTv(knownAddress: ServerAddress? = null) {
        val scripts = LoginScripts(AssetSource { name -> runCatching { context.assets.open(name).use { it.readBytes() } }.getOrNull() })
        flow = SignInFlow(scope, session, cookieJar, ServerProbe(client), {
            // Called on the main thread: the WebView is shown in the activity like on the TV.
            WebViewLoginBrowser(context, scripts).also { browser ->
                browsers += browser
                scenario.onActivity { it.setContentView(browser.webView) }
            }
        }, knownAddress)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { flow.start() }
    }

    private fun awaitScreen(timeoutMs: Long = 30_000, predicate: (PhoneScreen) -> Boolean): PhoneScreen {
        val end = System.currentTimeMillis() + timeoutMs
        var last: PhoneScreen? = null
        while (System.currentTimeMillis() < end) {
            last = flow.screen()
            if (predicate(last)) return last
            Thread.sleep(100)
        }
        fail("Phone never showed the expected screen; last: $last, TV: ${flow.state.value}")
        error("unreachable")
    }

    private fun awaitTv(timeoutMs: Long = 30_000, predicate: (SignInState) -> Boolean): SignInState {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            flow.state.value.let { if (predicate(it)) return it }
            Thread.sleep(50)
        }
        fail("TV never reached the expected state; last: ${flow.state.value}")
        error("unreachable")
    }

    private fun answer(form: PhoneScreen.Form, vararg values: String) =
        flow.onAction(PhoneAction.SubmitForm(form.step, form.fields.map { it.id }.zip(values).toMap(), null))

    private fun apiCallWorks(): Boolean {
        session.set(session.current()!!.copy(accessToken = proxy.jellyfin.issueToken("demo")))
        return client.newCall(Request.Builder().url(proxy.appUrl.resolve("/Users/Me")!!).build()).execute().use { it.code == 200 }
    }

    private fun signInWithEmailCode(form: PhoneScreen.Form) {
        answer(form, "person@example.com")
        val code = awaitScreen { it is PhoneScreen.Form && it.purpose == "email_code" } as PhoneScreen.Form
        answer(code, proxy.sentCodes.getValue("person@example.com"))
    }

    @Test
    fun cloudflareAccess_wrongCodeThenRightCode() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        startTv()
        assertTrue(flow.enterAddress(proxy.appUrl.toString()))

        val email = awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form
        assertEquals("email", email.purpose)
        answer(email, "person@example.com")

        val code = awaitScreen { it is PhoneScreen.Form && it.purpose == "email_code" } as PhoneScreen.Form
        val right = proxy.sentCodes.getValue("person@example.com")
        answer(code, if (right == "111111") "222222" else "111111")
        val retry = awaitScreen { it is PhoneScreen.Form && it.error != null } as PhoneScreen.Form
        assertEquals("email_code", retry.purpose)
        assertTrue(!proxy.hasSessions())

        answer(retry, right)
        awaitScreen { it is PhoneScreen.Done }
        awaitTv { it.phase == SignInState.Phase.SIGNED_IN }
        assertTrue("WebView cookie imported", storage.load("localhost").any { it.name == FakeProxy.SESSION_COOKIE })
        assertTrue(apiCallWorks())
    }

    @Test
    fun cloudflareAccess_expiredSession_signInOnceMore() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        startTv()
        assertTrue(flow.enterAddress(proxy.appUrl.toString()))
        signInWithEmailCode(awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form)
        awaitTv { it.phase == SignInState.Phase.SIGNED_IN }

        proxy.expireSessions()
        startTv(knownAddress = ServerAddress.of(proxy.appUrl))
        signInWithEmailCode(awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form)
        awaitTv { it.phase == SignInState.Phase.SIGNED_IN }
        assertTrue(apiCallWorks())
    }

    @Test
    fun pangolinLike_passwordThenAuthenticatorCode() {
        proxy.mode = FakeProxy.Mode.PANGOLIN
        startTv()
        assertTrue(flow.enterAddress(proxy.appUrl.toString()))
        val credentials = awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form
        assertEquals(listOf("email", "password"), credentials.fields.map { it.kind })
        answer(credentials, "person@example.com", proxy.pangolinPassword)
        val otp = awaitScreen { it is PhoneScreen.Form && it.fields.singleOrNull()?.kind == "code" } as PhoneScreen.Form
        answer(otp, "424242")
        awaitTv { it.phase == SignInState.Phase.SIGNED_IN }
        assertTrue(apiCallWorks())
    }

    @Test
    fun netBird_pageDrawnByScripts_wrongPasswordThenTheRightOne() {
        proxy.mode = FakeProxy.Mode.NETBIRD
        startTv()
        assertTrue(flow.enterAddress(proxy.appUrl.toString()))
        val first = awaitScreen { it is PhoneScreen.Form } as PhoneScreen.Form
        assertEquals("netbird_password", first.purpose)
        answer(first, "wrong")
        val again = awaitScreen { it is PhoneScreen.Form && it.step > first.step } as PhoneScreen.Form
        assertEquals("netbird_wrong", again.error)
        answer(again, proxy.netBird.password)
        awaitTv { it.phase == SignInState.Phase.SIGNED_IN }
        assertTrue(apiCallWorks())
    }

    @Test
    fun unreachableServer_isReported() {
        val port = proxy.app.port
        proxy.close()
        startTv()
        assertTrue(flow.enterAddress("https://localhost:$port/"))
        assertEquals(SignInState.Phase.PROBLEM, awaitTv { it.phase == SignInState.Phase.PROBLEM }.phase)
    }
}
