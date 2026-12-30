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
 * A TV and a phone for one sign-in on real sockets, with [FakeProxy] in front of a fake Jellyfin. [engine]:
 * the TV's browser, [JsoupBrowser] ("jsoup") or a real one that runs the app's login scripts.
 */
abstract class SignInSetup(protected val engine: String) {
    protected lateinit var proxy: FakeProxy
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    protected val session = MutableServerSession()
    protected val storage = InMemoryCookieStorage()
    protected val cookieJar = HostBoundCookieJar(session, storage)
    protected val monitor = ProxySessionMonitor()
    protected lateinit var client: OkHttpClient
    protected lateinit var probe: ServerProbe
    protected lateinit var server: PairingHttpServer
    protected lateinit var pairing: PairingSession
    protected lateinit var flow: SignInFlow
    protected lateinit var phone: TestPhone
    protected lateinit var browser: LoginBrowser

    /** What the person entered under "Advanced". */
    protected var headers: List<io.github.blackrelaxoo.foyarr.core.network.CustomHeader> = emptyList()
    protected val browsers = mutableListOf<AutoCloseable>()

    @Before
    fun setUpSignIn() {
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
    fun tearDownSignIn() {
        if (::server.isInitialized) server.stop()
        scope.cancel()
        browsers.forEach(AutoCloseable::close)
        proxy.close()
    }

    protected fun startTv(knownAddress: ServerAddress? = null, today: java.time.LocalDate = java.time.LocalDate.now()) {
        browser = if (engine == "jsoup") JsoupBrowser() else ChromiumLoginBrowser(engine).also { browsers += it }
        flow = SignInFlow(scope, session, cookieJar, probe, { browser }, knownAddress, customHeaders = { headers }, today = { today })
        pairing = PairingSession()
        server = PairingHttpServer(InetAddress.getByName("127.0.0.1"), PhonePageEndpoint(pairing, flow, AssetSource { null }), firstPort = 18300)
        server.start()
        phone = TestPhone("http://127.0.0.1:${server.port}/".toHttpUrl())
        flow.start()
    }

    /** Polls like the phone page does until [predicate] matches. */
    protected fun awaitScreen(timeoutMs: Long = 30_000, predicate: (PhoneScreen) -> Boolean): PhoneScreen {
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

    protected fun awaitTv(timeoutMs: Long = 30_000, predicate: (SignInState) -> Boolean): SignInState {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            flow.state.value.let { if (predicate(it)) return it }
            Thread.sleep(20)
        }
        fail("TV never reached the expected state; last: ${flow.state.value}")
        error("unreachable")
    }

    protected fun connectAndEnterAddress(address: String = proxy.appUrl.toString()) {
        assertEquals(PhoneScreen.ServerAddress(), phone.connect(pairing.code)!!.screen)
        phone.send(PhoneAction.ServerAddress(address))
    }

    protected fun answer(form: PhoneScreen.Form, vararg values: String, button: String? = null) {
        phone.send(PhoneAction.SubmitForm(form.step, form.fields.map { it.id }.zip(values).toMap(), button))
    }

    protected fun apiCallWorks(): Boolean {
        val token = proxy.jellyfin.issueToken("demo")
        session.set(session.current()!!.copy(accessToken = token))
        return client.newCall(Request.Builder().url(proxy.appUrl.resolve("/Users/Me")!!).build()).execute().use { it.code == 200 }
    }
}
