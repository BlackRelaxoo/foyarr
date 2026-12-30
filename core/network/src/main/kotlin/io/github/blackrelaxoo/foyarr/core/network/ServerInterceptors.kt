package io.github.blackrelaxoo.foyarr.core.network

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

/** Reports proxy challenges seen on any request, so the UI can ask for a new sign-in. */
class ProxySessionMonitor {
    private val events = MutableSharedFlow<ProxyChallenge>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val challenges: SharedFlow<ProxyChallenge> = events.asSharedFlow()

    internal fun report(challenge: ProxyChallenge) {
        events.tryEmit(challenge)
    }
}

/** Tags a request to another service that may share the Jellyfin server's host: no Jellyfin token for it. */
object NoJellyfinAuthorization

/**
 * Tags a question nobody waits for, such as whether a plugin is installed: if a proxy answers it, the
 * request fails like any other, but the app does not ask to sign in once more because of it.
 */
object QuietProxyChallenge

/**
 * Runs as a network interceptor, so it sees every hop of a redirect chain. On a saved server's
 * exact host it adds the Jellyfin authorization and that server's custom headers (the token only
 * for the server in use); on any other host it removes them, together with cookies, so nothing
 * sensitive leaves the server host. The same goes for plain HTTP to a server saved with HTTPS: a
 * redirect must not make the app send its token in the open.
 */
class ServerHeadersInterceptor(
    private val sessions: ServerSessionSource,
    private val identity: ClientIdentity,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val session = sessions.forHost(request.url.host)?.takeIf { request.url.isHttps || !it.address.baseUrl.isHttps }
        val builder = request.newBuilder()
        if (session != null) {
            if (request.tag(NoJellyfinAuthorization::class.java) == null && request.header(JellyfinAuthorization.HEADER) == null) {
                builder.header(JellyfinAuthorization.HEADER, JellyfinAuthorization.headerValue(identity, session.accessToken))
            }
            session.customHeaders.forEach { if (it.sendable) builder.header(it.name, it.value) }
        } else {
            builder.removeHeader(JellyfinAuthorization.HEADER)
            builder.removeHeader("Cookie")
            sessions.all().forEach { known -> known.customHeaders.forEach { builder.removeHeader(it.name) } }
            SENSITIVE_HEADERS.forEach { builder.removeHeader(it) }
        }
        return chain.proceed(builder.build())
    }

    companion object {
        /** Preset header names that must never reach another host, even if no session uses them yet. */
        val SENSITIVE_HEADERS = listOf(
            "X-Emby-Authorization",
            "X-Emby-Token",
            "X-MediaBrowser-Token",
            "CF-Access-Client-Id",
            "CF-Access-Client-Secret",
            "P-Access-Token-Id",
            "P-Access-Token",
            "X-Foyarr-Token",
        )
    }
}

/**
 * Runs as a network interceptor: a response from the server host that comes from a proxy instead
 * of Jellyfin fails the call with [ProxyChallengeException] before any redirect is followed.
 */
class ProxyChallengeInterceptor(
    private val sessions: ServerSessionSource,
    private val monitor: ProxySessionMonitor,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val url = response.request.url
        sessions.forHost(url.host) ?: return response
        val challenge = ProxyChallengeDetector.detect(response) ?: return response
        response.close()
        // Only the server in use asks for "Sign in once more"; another saved server's expired
        // session shows when it is chosen.
        val quiet = response.request.tag(QuietProxyChallenge::class.java) != null
        if (!quiet && sessions.current()?.let { isServerHost(url, it) } == true) monitor.report(challenge)
        throw ProxyChallengeException(challenge)
    }
}

/** Sets the app's User-Agent on every request. */
class UserAgentInterceptor(private val userAgent: String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response =
        chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
}

internal fun isServerHost(url: HttpUrl, session: ServerSession): Boolean =
    url.host.equals(session.address.host, ignoreCase = true)
