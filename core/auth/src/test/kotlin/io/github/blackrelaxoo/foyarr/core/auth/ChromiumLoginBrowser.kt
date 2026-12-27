package io.github.blackrelaxoo.foyarr.core.auth

import io.github.blackrelaxoo.foyarr.core.auth.pairing.AssetSource
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.LoginScripts
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.ScriptedLoginBrowser
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The TV's sign-in browser for JVM tests, on a real engine: runs the same `assets/login` JavaScript
 * scripts as the app's WebView, in Chromium (or WebKit) at TV size.
 */
class ChromiumLoginBrowser(engine: String) : ScriptedLoginBrowser(LoginScripts(assets)), AutoCloseable {
    private val driver = BrowserDriver(engine).also { it.call("open", "tv" to "true") }

    override suspend fun load(url: HttpUrl) {
        io { driver.call("goto", "url" to url.toString()) }
    }

    override fun currentUrl(): HttpUrl? = driver.call("location").string("url").toHttpUrlOrNull()

    override suspend fun evaluate(script: String): String? = io { driver.call("eval", "script" to script).stringOrNull("result") }

    override suspend fun isLoading(): Boolean = io { driver.call("idle"); false }

    override fun cookieHeader(url: HttpUrl): String? = driver.call("cookies", "url" to url.toString()).string("header").ifEmpty { null }

    override fun clearCookies() {
        driver.call("clearCookies")
    }

    override fun close() = driver.close()

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    companion object {
        val assets = AssetSource { name -> File("src/main/assets/$name").takeIf(File::isFile)?.readBytes() }
    }
}
