package io.github.blackrelaxoo.foyarr.core.auth.proxylogin

import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.delay
import okhttp3.HttpUrl

/**
 * A second host behind the same proxy (Jellyseerr next to Jellyfin): the proxy knows the TV's
 * browser from the sign-in, so opening the page once is enough to get that host's own session
 * cookie. Nobody types anything; if the proxy wants more than that, it gives up.
 */
class SilentSignIn(private val cookies: HostBoundCookieJar, private val timeoutMs: Long = 20_000) {

    /** True when [url]'s host was reached and its cookies are in the app's jar now. */
    suspend fun signIn(browser: LoginBrowser, url: HttpUrl): Boolean {
        browser.load(url)
        var waited = 0L
        var elsewhere = 0L
        while (waited < timeoutMs) {
            val page = browser.awaitPage(null, STEP_MS)
            val host = browser.currentUrl()?.host
            if (page != null && host != null) {
                if (host.equals(url.host, ignoreCase = true)) {
                    val header = browser.cookieHeader(url)
                    if (header != null) {
                        cookies.importFromWebView(url, header)
                        AppLog.i(TAG, "Second host signed in with the TV's session")
                        return true
                    }
                } else {
                    // Resting on the proxy's own page: it wants a person.
                    elsewhere += STEP_MS
                    if (elsewhere >= REST_MS) break
                }
            }
            delay(STEP_MS)
            waited += STEP_MS
        }
        AppLog.i(TAG, "The proxy asks for a full sign-in on the second host")
        return false
    }

    private companion object {
        const val TAG = "SilentSignIn"
        const val STEP_MS = 500L
        const val REST_MS = 5_000L
    }
}
