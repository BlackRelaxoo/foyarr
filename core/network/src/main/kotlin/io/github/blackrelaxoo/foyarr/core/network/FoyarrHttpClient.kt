package io.github.blackrelaxoo.foyarr.core.network

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/**
 * Builds the one [OkHttpClient] the whole app uses: Jellyfin SDK, images, video, subtitles and
 * WebSocket. Variants for special cases (no redirects for the probe, longer read timeout for
 * video) must be derived with `client.newBuilder()`, which keeps cookies and interceptors.
 * A second client built from scratch would reach the proxy without a session and is a bug.
 */
object FoyarrHttpClient {
    fun create(
        sessions: ServerSessionSource,
        cookieJar: HostBoundCookieJar,
        identity: ClientIdentity,
        monitor: ProxySessionMonitor,
        userAgent: String,
        /** Learns from every request whether the server in use answers. */
        reachability: ServerReachability? = null,
    ): OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .addInterceptor(UserAgentInterceptor(userAgent))
        .apply { reachability?.let { addInterceptor(it.Watcher()) } }
        // Network interceptors run for every hop, so redirects are checked too. The challenge
        // check comes first, so it sees the raw response before anything else.
        .addNetworkInterceptor(ProxyChallengeInterceptor(sessions, monitor))
        .addNetworkInterceptor(ServerHeadersInterceptor(sessions, identity))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
}
