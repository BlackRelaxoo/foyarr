package io.github.blackrelaxoo.foyarr.core.auth

import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.FillPlan
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.LoginBrowser
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.PageSnapshot
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.SilentSignIn
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SilentSignInTest {
    private val target = "https://requests.example.com/".toHttpUrl()
    private val login = "https://team.cloudflareaccess.com/cdn-cgi/access/login".toHttpUrl()
    private val session = MutableServerSession().apply { setSaved(listOf(ServerSession(ServerAddress.parse(target.toString())!!))) }
    private val jar = HostBoundCookieJar(session, InMemoryCookieStorage())

    /** Shows [pages] one after the other, then stays on the last. */
    private inner class Pages(private vararg val pages: HttpUrl) : LoginBrowser {
        private var index = -1
        override suspend fun load(url: HttpUrl) = Unit
        override fun currentUrl(): HttpUrl? = pages.getOrNull(index)
        override suspend fun awaitPage(previous: PageSnapshot?, timeoutMs: Long): PageSnapshot? {
            if (index < pages.size - 1) index++
            return PageSnapshot(url = pages[index].toString())
        }
        override suspend fun apply(plan: FillPlan) = error("nothing is filled in")
        override suspend fun typeText(text: String) = error("nothing is typed")
        override suspend fun nextField() = Unit
        override suspend fun submit() = Unit
        // The browser may hold an old cookie of the target already; it counts only once the page is there.
        override fun cookieHeader(url: HttpUrl): String? = "CF_Authorization=${if (currentUrl()?.host == target.host) "fresh" else "old"}".takeIf { url == target }
        override fun clearCookies() = Unit
    }

    @Test
    fun `the proxy lets the known browser through`() = runTest {
        assertTrue(SilentSignIn(jar).signIn(Pages(login, login, target), target))
        assertEquals("fresh", jar.loadForRequest(target).single().value)
    }

    @Test
    fun `a login page that stays is not waited out, and nothing is taken from it`() = runTest {
        assertFalse(SilentSignIn(jar).signIn(Pages(login), target))
        assertTrue(testScheduler.currentTime < 20_000)
        assertTrue(jar.loadForRequest(target).isEmpty())
    }
}
