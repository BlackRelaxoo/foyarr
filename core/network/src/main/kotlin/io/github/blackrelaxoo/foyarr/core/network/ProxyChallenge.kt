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

    /**
     * NetBird's reverse proxy. Unlike the others it shows its sign-in page on the server's own
     * address, and with a header there is no page at all, only an answer in plain text.
     */
    data class NetBird(override val loginUrl: HttpUrl?, val kind: Kind, val methods: Set<Method> = emptySet()) : ProxyChallenge {
        enum class Kind {
            /** Only single sign-on: straight to the identity provider. */
            REDIRECT,

            /** NetBird's own page, with the [methods] it offers. */
            LOGIN_PAGE,

            /**
             * A header came that is not right. Without one of our own it was `Authorization`, which
             * NetBird was told to check and which Jellyfin needs itself.
             */
            HEADER_REJECTED,

            /** Too many wrong headers, passwords or PINs; NetBird does not check any more for some minutes. */
            TOO_MANY_ATTEMPTS,

            /** Signed in, but not allowed to use this service. */
            ACCESS_DENIED,

            /** NetBird has nothing for this TV here: a wrong address, or one for devices inside NetBird only. */
            NOT_FOUND,

            /** A rule for addresses or countries keeps this TV out. */
            FORBIDDEN,
        }

        enum class Method { PASSWORD, PIN, OIDC, HEADER }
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
            if (NetBirdPages.isSingleSignOn(location)) return ProxyChallenge.NetBird(location, ProxyChallenge.NetBird.Kind.REDIRECT)
            if (!location.host.equals(requestUrl.host, ignoreCase = true)) {
                return ProxyChallenge.OtherProxy(location, ProxyChallenge.OtherProxy.Kind.REDIRECT)
            }
            return null
        }
        if (response.code == 401 && response.header("WWW-Authenticate")?.startsWith("Basic", ignoreCase = true) == true) {
            return ProxyChallenge.OtherProxy(null, ProxyChallenge.OtherProxy.Kind.BASIC_AUTH)
        }
        NetBirdPages.plainRefusal(response)?.let { return ProxyChallenge.NetBird(null, it) }
        // nginx, Cloudflare and others say in HTML that the server behind them is down; no login page.
        if (response.code >= 500) return null
        if (isHtml(response) && !isJellyfinWebPath(requestUrl)) {
            if (isCloudflareAccess(requestUrl) || response.header("CF-Access-Domain") != null) {
                return ProxyChallenge.CloudflareAccess(requestUrl)
            }
            NetBirdPages.page(response)?.let { return it }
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
