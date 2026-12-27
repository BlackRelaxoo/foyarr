package io.github.blackrelaxoo.foyarr.core.network

import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.Response

/** Something in front of the Jellyfin server wants the person to sign in. */
sealed interface ProxyChallenge {
    /** Where the proxy sends the person to sign in, if it said so. */
    val loginUrl: HttpUrl?

    data class CloudflareAccess(override val loginUrl: HttpUrl?) : ProxyChallenge

    /** Pangolin or another proxy. */
    data class OtherProxy(override val loginUrl: HttpUrl?, val kind: Kind) : ProxyChallenge {
        enum class Kind {
            /** Redirect to a different host, usually the proxy's login page. */
            REDIRECT,

            /** An HTML page where Jellyfin would answer with JSON or media. */
            LOGIN_PAGE,

            /** HTTP basic auth. Not usable, because Jellyfin needs the Authorization header itself. */
            BASIC_AUTH,
        }
    }
}

/** Thrown for a server request that the proxy intercepted, so it is never mistaken for a Jellyfin error. */
class ProxyChallengeException(val challenge: ProxyChallenge) :
    IOException("The proxy in front of the server asks for a sign-in (${challenge::class.simpleName})")

/** Finds a [ProxyChallengeException] anywhere in a cause chain, for errors wrapped by the Jellyfin SDK. */
fun Throwable.findProxyChallenge(): ProxyChallenge? =
    generateSequence(this) { it.cause }.filterIsInstance<ProxyChallengeException>().firstOrNull()?.challenge

/**
 * The single check every server response runs through, the first probe as much as later API,
 * image and video requests.
 */
object ProxyChallengeDetector {
    private const val CLOUDFLARE_ACCESS_DOMAIN = "cloudflareaccess.com"
    private const val CLOUDFLARE_ACCESS_PATH = "/cdn-cgi/access/"

    /** Returns the challenge if [response] (not followed if it is a redirect) comes from a proxy. */
    fun detect(response: Response): ProxyChallenge? {
        val requestUrl = response.request.url
        if (response.isRedirect) {
            val location = response.header("Location")?.let(requestUrl::resolve) ?: return null
            if (isCloudflareAccess(location)) return ProxyChallenge.CloudflareAccess(location)
            if (!location.host.equals(requestUrl.host, ignoreCase = true)) {
                return ProxyChallenge.OtherProxy(location, ProxyChallenge.OtherProxy.Kind.REDIRECT)
            }
            return null
        }
        if (response.code == 401 && response.header("WWW-Authenticate")?.startsWith("Basic", ignoreCase = true) == true) {
            return ProxyChallenge.OtherProxy(null, ProxyChallenge.OtherProxy.Kind.BASIC_AUTH)
        }
        // nginx, Cloudflare and others say in HTML that the server behind them is down; no login page.
        if (response.code >= 500) return null
        if (isHtml(response) && !isJellyfinWebPath(requestUrl)) {
            if (isCloudflareAccess(requestUrl) || response.header("CF-Access-Domain") != null) {
                return ProxyChallenge.CloudflareAccess(requestUrl)
            }
            return ProxyChallenge.OtherProxy(requestUrl, ProxyChallenge.OtherProxy.Kind.LOGIN_PAGE)
        }
        return null
    }

    fun isCloudflareAccess(url: HttpUrl): Boolean {
        val host = url.host.lowercase()
        return host == CLOUDFLARE_ACCESS_DOMAIN ||
            host.endsWith(".$CLOUDFLARE_ACCESS_DOMAIN") ||
            url.encodedPath.startsWith(CLOUDFLARE_ACCESS_PATH)
    }

    private fun isHtml(response: Response): Boolean =
        response.header("Content-Type")?.trim()?.startsWith("text/html", ignoreCase = true) == true

    /** The Jellyfin web client is legitimately HTML. The app never loads it, but do not misreport it. */
    private fun isJellyfinWebPath(url: HttpUrl): Boolean = url.pathSegments.any { it.equals("web", ignoreCase = true) }
}
