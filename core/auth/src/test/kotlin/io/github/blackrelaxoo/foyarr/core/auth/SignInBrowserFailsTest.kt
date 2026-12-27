package io.github.blackrelaxoo.foyarr.core.auth

import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.BrowserGoneException
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.LoginBrowser
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.PageSnapshot
import io.github.blackrelaxoo.foyarr.core.auth.signin.Problem
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInFlow
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInState
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerProbe
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A TV without a web view, or one that loses it: a message and "Try again", not a crash. */
class SignInBrowserFailsTest {
    private val proxy = FakeProxy().apply { mode = FakeProxy.Mode.CLOUDFLARE_ACCESS }
    private val crashes = CopyOnWriteArrayList<Throwable>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> crashes += e })
    private val session = MutableServerSession()
    private val cookieJar = HostBoundCookieJar(session, InMemoryCookieStorage())
    private val client = FoyarrHttpClient.create(session, cookieJar, ClientIdentity("Foyarr", "test", "TV", "dev1"), ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()

    @After fun tearDown() {
        scope.cancel()
        proxy.close()
    }

    private fun problemWith(browser: () -> LoginBrowser): Problem? = runBlocking {
        val flow = SignInFlow(scope, session, cookieJar, ServerProbe(client), browser)
        flow.start()
        assertTrue(flow.enterAddress(proxy.appUrl.toString()))
        withTimeout(20_000) { flow.state.first { it.phase == SignInState.Phase.PROBLEM } }.problem.also { assertEquals(emptyList<Throwable>(), crashes.toList()) }
    }

    @Test
    fun `no web view on the TV`() {
        assertEquals("unreachable_other", problemWith { throw UnsatisfiedLinkError("no web view") }?.code)
        assertEquals("unreachable_other", problemWith { throw RuntimeException("MissingWebViewPackageException") }?.code)
    }

    @Test
    fun `the web view ends during the sign-in`() {
        val browser = object : LoginBrowser {
            override suspend fun load(url: HttpUrl) = Unit
            override fun currentUrl(): HttpUrl? = throw BrowserGoneException()
            override suspend fun awaitPage(previous: PageSnapshot?, timeoutMs: Long): PageSnapshot? = null
            override suspend fun apply(plan: io.github.blackrelaxoo.foyarr.core.auth.proxylogin.FillPlan) = true
            override suspend fun typeText(text: String) = Unit
            override suspend fun nextField() = Unit
            override suspend fun submit() = Unit
            override fun cookieHeader(url: HttpUrl): String? = null
            override fun clearCookies() = Unit
        }
        assertEquals("unreachable_other", problemWith { browser }?.code)
    }
}
