package io.github.blackrelaxoo.foyarr.core.auth.storage

import io.github.blackrelaxoo.foyarr.core.network.CookieStorage
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.Cookie

/** Proxy cookies, encrypted, one entry per server host. */
class EncryptedCookieStorage(private val store: SecretStore) : CookieStorage {

    override fun load(host: String): List<Cookie> {
        val text = store.getString(key(host)) ?: return emptyList()
        return runCatching { json.decodeFromString(serializer, text) }.getOrDefault(emptyList()).map { it.toCookie(host) }.also(::hide)
    }

    override fun save(host: String, cookies: List<Cookie>) {
        if (cookies.isEmpty()) {
            clear(host)
        } else {
            hide(cookies)
            store.putString(key(host), json.encodeToString(serializer, cookies.map(StoredCookie::from)))
        }
    }

    override fun clear(host: String) = store.remove(key(host))

    /** Session cookies never appear in a log; short values are flags, not sessions. */
    private fun hide(cookies: List<Cookie>) = cookies.forEach { if (it.value.length >= 8) AppLog.registerSecret(it.value) }

    private fun key(host: String) = "cookies:${host.lowercase()}"

    @Serializable
    private data class StoredCookie(
        val name: String,
        val value: String,
        val expiresAt: Long,
        val path: String,
        val httpOnly: Boolean,
        val persistent: Boolean,
    ) {
        fun toCookie(host: String): Cookie = Cookie.Builder()
            .name(name)
            .value(value)
            .hostOnlyDomain(host)
            .path(path)
            .secure()
            .apply {
                if (persistent) expiresAt(expiresAt)
                if (httpOnly) httpOnly()
            }
            .build()

        companion object {
            fun from(cookie: Cookie) = StoredCookie(cookie.name, cookie.value, cookie.expiresAt, cookie.path, cookie.httpOnly, cookie.persistent)
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        val serializer = ListSerializer(StoredCookie.serializer())
    }
}
