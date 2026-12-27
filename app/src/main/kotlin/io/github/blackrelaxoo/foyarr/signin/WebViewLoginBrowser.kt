package io.github.blackrelaxoo.foyarr.signin

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import io.github.blackrelaxoo.foyarr.BuildConfig
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.BrowserGoneException
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.LoginScripts
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.ScriptedLoginBrowser
import io.github.blackrelaxoo.foyarr.core.designsystem.BackClosesKeyboard
import io.github.blackrelaxoo.foyarr.core.designsystem.closeKeyboard
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * A web page whose text fields can be left with a remote on every TV, like the app's own: Back closes
 * the keyboard first. On Fire TV it arrives as "Previous", see [BackClosesKeyboard]; the page would
 * look for a field before this one and leave the keyboard open.
 */
internal class RemoteWebView(context: Context) : WebView(context) {
    private val back = BackClosesKeyboard(this)

    override fun dispatchKeyEventPreIme(event: KeyEvent): Boolean = back.onKey(event) || super.dispatchKeyEventPreIme(event)

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? = super.onCreateInputConnection(outAttrs)?.let(::leavable)

    internal fun leavable(connection: InputConnection): InputConnection = object : InputConnectionWrapper(connection, false) {
        override fun performEditorAction(editorAction: Int): Boolean {
            if (editorAction != EditorInfo.IME_ACTION_PREVIOUS) return super.performEditorAction(editorAction)
            // A web view hears its keyboard on a thread of its own.
            post { closeKeyboard() }
            return true
        }
    }
}

/**
 * The TV's sign-in browser: an Android WebView that the proxy's login pages load in. Hidden
 * while the phone answers the forms; shown full screen for "Enter with the remote". All WebView
 * calls happen on the main thread.
 */
class WebViewLoginBrowser(context: Context, scripts: LoginScripts) : ScriptedLoginBrowser(scripts) {

    @SuppressLint("SetJavaScriptEnabled")
    val webView: WebView = RemoteWebView(context.applicationContext).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        isFocusable = true
        isFocusableInTouchMode = true
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mediaPlaybackRequiresUserGesture = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        webViewClient = Client()
    }

    @Volatile private var loading = false
    @Volatile private var url: HttpUrl? = null

    init {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
    }

    /** The web view's process ended; this browser is of no use any more. */
    @Volatile private var gone = false
    private val waiting = mutableSetOf<CancellableContinuation<String?>>()

    override suspend fun load(url: HttpUrl) = main {
        if (gone) throw BrowserGoneException()
        loading = true
        this.url = url
        webView.loadUrl(url.toString())
    }

    override fun currentUrl(): HttpUrl? = if (gone) throw BrowserGoneException() else url

    override suspend fun isLoading(): Boolean = loading

    override suspend fun evaluate(script: String): String? = main {
        if (gone) throw BrowserGoneException()
        suspendCancellableCoroutine { continuation ->
            waiting += continuation
            webView.evaluateJavascript(script) { result ->
                waiting -= continuation
                if (continuation.isActive) continuation.resume(LoginScripts.unquote(result))
            }
        }
    }

    override fun cookieHeader(url: HttpUrl): String? = CookieManager.getInstance().getCookie(url.toString())

    override fun clearCookies() {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }

    /** Frees the WebView. Call when the sign-in screen goes away. */
    fun destroy() {
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.stopLoading()
        webView.destroy()
    }

    private suspend fun <T> main(block: suspend () -> T): T = withContext(Dispatchers.Main.immediate) { block() }

    private inner class Client : WebViewClient() {
        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            loading = true
            this@WebViewLoginBrowser.url = url.toHttpUrlOrNull()
        }

        override fun onPageFinished(view: WebView, url: String) {
            loading = false
            this@WebViewLoginBrowser.url = url.toHttpUrlOrNull()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            this@WebViewLoginBrowser.url = url.toHttpUrlOrNull()
        }

        /** Short of memory, Android ends the web view's own process, and the app with it unless it says it copes. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            AppLog.w(TAG, "The web view ended, ${if (Build.VERSION.SDK_INT >= 26 && detail.didCrash()) "crashed" else "out of memory"}")
            gone = true
            waiting.toList().forEach { if (it.isActive) it.resumeWithException(BrowserGoneException()) }
            waiting.clear()
            (view.parent as? ViewGroup)?.removeView(view)
            return true
        }

        /** Only web pages; no intent:, file: or app links out of the sign-in. */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val scheme = request.url.scheme?.lowercase()
            return scheme != "https" && scheme != "http"
        }

        @SuppressLint("WebViewClientOnReceivedSslError") // proceeds only for the pinned test certificate
        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            val pin = testTrustedCertificateSha256
            if (pin != null && certificateSha256(error) == pin) {
                handler.proceed()
            } else {
                AppLog.w(TAG, "Certificate error ${error.primaryError} on the sign-in page")
                handler.cancel()
            }
        }
    }

    private fun certificateSha256(error: SslError): String? {
        val der = if (Build.VERSION.SDK_INT >= 29) {
            error.certificate.x509Certificate?.encoded
        } else {
            val bytes = android.net.http.SslCertificate.saveState(error.certificate)?.getByteArray("x509-certificate")
            bytes?.let { CertificateFactory.getInstance("X.509").generateCertificate(it.inputStream()).encoded }
        } ?: return null
        return MessageDigest.getInstance("SHA-256").digest(der).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val TAG = "WebViewLogin"

        /** "Remove server": no cookie, stored data or cached picture of a login page stays. On the main thread. */
        fun forgetEverything(context: Context, open: (Context) -> WebView = ::WebView) {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            // The cache belongs to the whole app, but only a web view can clear it.
            open(context).run {
                clearCache(true)
                destroy()
            }
        }

        /**
         * Instrumented tests only: the SHA-256 of the fake proxy's certificate, which the WebView
         * then accepts. A release build ignores it, whoever sets it.
         */
        @Volatile var testTrustedCertificateSha256: String? = null
            get() = if (BuildConfig.DEBUG) field else null
    }
}
