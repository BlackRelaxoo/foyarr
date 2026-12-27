package io.github.blackrelaxoo.foyarr.core.network

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/** Persists proxy cookies. The Android implementation encrypts them with a Keystore key. */
interface CookieStorage {
    fun load(host: String): List<Cookie>
    fun save(host: String, cookies: List<Cookie>)
    fun clear(host: String)
}

class InMemoryCookieStorage : CookieStorage {
    private val cookies = mutableMapOf<String, List<Cookie>>()

    @Synchronized override fun load(host: String): List<Cookie> = cookies[host].orEmpty()

    @Synchronized override fun save(host: String, cookies: List<Cookie>) {
        this.cookies[host] = cookies
    }

    @Synchronized override fun clear(host: String) {
        cookies.remove(host)
    }
}

/**
 * Keeps proxy session cookies for each saved server's exact host, over HTTPS only. Cookies set by
 * any other host (the proxy's login domain, an image CDN) are dropped, and no cookie is ever sent
 * to another host, even on a redirect.
 */
class HostBoundCookieJar(
    private val sessions: ServerSessionSource,
    private val storage: CookieStorage,
    private val clock: () -> Long = System::currentTimeMillis,
) : CookieJar {

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val host = allowedHost(url) ?: return
        if (cookies.isEmpty()) return
        synchronized(this) {
            val incoming = cookies.map { it.boundTo(host) }
            val kept = storage.load(host).filterNot { old -> incoming.any { it.sameIdentity(old) } }
            val now = clock()
            storage.save(host, (kept + incoming).filter { it.expiresAt > now })
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val host = allowedHost(url) ?: return emptyList()
        val now = clock()
        return synchronized(this) { storage.load(host) }.filter { it.expiresAt > now && it.matches(url) }
    }

    /**
     * Imports cookies read from the WebView's `CookieManager` after a proxy sign-in. The WebView
     * only reports `name=value` pairs, so they are stored as host-only, secure session cookies.
     */
    fun importFromWebView(url: HttpUrl, cookieHeader: String?) {
        if (cookieHeader.isNullOrBlank()) return
        val cookies = cookieHeader.split(';').mapNotNull { part ->
            val index = part.indexOf('=')
            if (index <= 0) return@mapNotNull null
            Cookie.Builder()
                .name(part.substring(0, index).trim())
                .value(part.substring(index + 1).trim())
                .hostOnlyDomain(url.host)
                .path("/")
                .secure()
                .httpOnly()
                .build()
        }
        saveFromResponse(url, cookies)
    }

    fun clear(host: String) = synchronized(this) { storage.clear(host) }

    private fun allowedHost(url: HttpUrl): String? {
        if (!url.isHttps) return null
        return sessions.forHost(url.host)?.address?.host
    }

    private fun Cookie.boundTo(host: String): Cookie = Cookie.Builder()
        .name(name)
        .value(value)
        .hostOnlyDomain(host)
        .path(path)
        .apply {
            if (persistent) expiresAt(expiresAt)
            secure()
            if (httpOnly) httpOnly()
        }
        .build()

    private fun Cookie.sameIdentity(other: Cookie) = name == other.name && path == other.path
}
