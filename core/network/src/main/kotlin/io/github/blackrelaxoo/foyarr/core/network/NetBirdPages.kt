package io.github.blackrelaxoo.foyarr.core.network

import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Response
import okio.Buffer
import okio.GzipSource
import okio.buffer

/**
 * How NetBird's reverse proxy answers a request it does not let through. Written after its public
 * documentation and after reading its open source (AGPL-3.0, nothing is copied).
 */
internal object NetBirdPages {
    /** Where an identity provider sends the person back to, on NetBird's own host. */
    private const val CALLBACK = "/api/reverse-proxy/callback"

    /** Every page of NetBird loads its files from here, on the address of the service itself. */
    private const val FILES = "/__netbird__/"
    private const val PAGE_BYTES = 32L * 1024
    private const val TEXT_BYTES = 128L
    private val METHODS = Regex(""""methods"\s*:\s*\{([^}]*)\}""")
    private val METHOD = Regex(""""(password|pin|oidc|header)"\s*:""")

    fun isSingleSignOn(location: HttpUrl): Boolean =
        location.queryParameter("redirect_uri")?.toHttpUrlOrNull()?.encodedPath?.endsWith(CALLBACK) == true

    /** The challenge if [response], an HTML page, is one of NetBird's own. */
    fun page(response: Response): ProxyChallenge.NetBird? {
        val html = peek(response, PAGE_BYTES)
        if (!html.contains(FILES)) return null
        val url = response.request.url
        return when (response.code) {
            403 -> ProxyChallenge.NetBird(url, ProxyChallenge.NetBird.Kind.ACCESS_DENIED)
            404 -> ProxyChallenge.NetBird(url, ProxyChallenge.NetBird.Kind.NOT_FOUND)
            else -> ProxyChallenge.NetBird(url, ProxyChallenge.NetBird.Kind.LOGIN_PAGE, methods(html))
        }
    }

    /** Answers in plain text: a header that is not right, or too many of them. Jellyfin's own 401 has another body. */
    fun plainRefusal(response: Response): ProxyChallenge.NetBird.Kind? = when (response.code) {
        401 -> ProxyChallenge.NetBird.Kind.HEADER_REJECTED.takeIf { isPlain(response, "Unauthorized") }
        429 -> ProxyChallenge.NetBird.Kind.TOO_MANY_ATTEMPTS.takeIf {
            response.header("Retry-After") != null && isPlain(response, "too many authentication attempts; try again later")
        }
        else -> null
    }

    /** Asked for the server itself only: one blocked path among many must not look like a sign-out. */
    fun isForbidden(response: Response): Boolean = response.code == 403 && isPlain(response, "Forbidden")

    private fun methods(html: String): Set<ProxyChallenge.NetBird.Method> {
        val listed = METHODS.find(html)?.groupValues?.get(1) ?: return emptySet()
        return METHOD.findAll(listed).map { ProxyChallenge.NetBird.Method.valueOf(it.groupValues[1].uppercase()) }.toSet()
    }

    private fun isPlain(response: Response, text: String): Boolean =
        response.header("Content-Type")?.startsWith("text/plain", ignoreCase = true) == true &&
            response.header("X-Content-Type-Options").equals("nosniff", ignoreCase = true) &&
            peek(response, TEXT_BYTES).trim() == text

    /** The beginning of the body, which stays unread. A network interceptor still sees it compressed. */
    private fun peek(response: Response, bytes: Long): String = try {
        val raw = Buffer().write(response.peekBody(bytes).bytes())
        if (response.header("Content-Encoding").equals("gzip", ignoreCase = true)) {
            val plain = Buffer()
            GzipSource(raw).buffer().use { source ->
                try {
                    while (plain.size < bytes && source.read(plain, bytes - plain.size) >= 0) Unit
                } catch (_: IOException) {
                    // Cut off in the middle; the beginning is enough.
                }
            }
            plain.readUtf8()
        } else {
            raw.readUtf8()
        }
    } catch (_: IOException) {
        ""
    }
}
