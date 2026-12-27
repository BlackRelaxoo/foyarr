package io.github.blackrelaxoo.foyarr.core.auth.proxylogin

import okhttp3.HttpUrl

/** The browser ended in the middle of a sign-in, for example because the TV ran out of memory. */
class BrowserGoneException : Exception("The sign-in browser ended")

/**
 * The browser that performs the proxy sign-in. In the app this is an Android WebView
 * ([WebViewLoginBrowser]); tests use a browser built on OkHttp and jsoup.
 */
interface LoginBrowser {
    suspend fun load(url: HttpUrl)

    /** The URL shown now, or null before the first page. */
    fun currentUrl(): HttpUrl?

    /**
     * Waits until a page is loaded and differs from [previous] (new page, new error, new fields),
     * then returns it. Returns the unchanged page after [timeoutMs].
     */
    suspend fun awaitPage(previous: PageSnapshot?, timeoutMs: Long): PageSnapshot?

    suspend fun apply(plan: FillPlan): Boolean

    /** Remote-keyboard mode: types into the focused field. */
    suspend fun typeText(text: String)
    suspend fun nextField()
    suspend fun submit()

    /** The `Cookie` header the browser would send to [url]. */
    fun cookieHeader(url: HttpUrl): String?

    fun clearCookies()
}
