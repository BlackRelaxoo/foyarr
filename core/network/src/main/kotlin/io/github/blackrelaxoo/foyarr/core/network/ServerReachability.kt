package io.github.blackrelaxoo.foyarr.core.network

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Whether the server in use answers, learnt from the app's own requests: any answer means it is
 * online; a request that cannot reach it (no connection, timeout) or a proxy reporting it down
 * (502, 503, 504) means it is not, unless another request got an answer in the last
 * [GRACE_MS]. So one slow picture does not flip the status.
 */
class ServerReachability(
    private val sessions: ServerSessionSource,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** [reachable] for the server in use; [lastOnlineAt] 0 when not known. */
    data class Status(val host: String? = null, val reachable: Boolean = true, val lastOnlineAt: Long = 0)

    private val lastSuccess = ConcurrentHashMap<String, Long>()
    private val mutableStatus = MutableStateFlow(Status())
    val status: StateFlow<Status> = mutableStatus.asStateFlow()

    /** Counts up each time the server in use answers again after it could not be reached. */
    private val mutableBack = MutableStateFlow(0)
    val back: StateFlow<Int> = mutableBack.asStateFlow()

    /** When a server was online last, from storage, for servers that have not answered yet in this run. */
    fun remember(host: String, lastOnlineAt: Long) {
        if (lastOnlineAt > 0) lastSuccess.merge(host.lowercase(), lastOnlineAt, ::maxOf)
    }

    fun lastOnlineAt(host: String): Long = lastSuccess[host.lowercase()] ?: 0

    fun success(host: String) {
        val key = host.lowercase()
        lastSuccess[key] = clock()
        if (isCurrent(key)) publish(Status(key, reachable = true, lastOnlineAt = lastSuccess[key] ?: 0))
    }

    fun failure(host: String) {
        val key = host.lowercase()
        if (!isCurrent(key)) return
        val last = lastSuccess[key] ?: 0
        if (clock() - last < GRACE_MS) return
        publish(Status(key, reachable = false, lastOnlineAt = last))
    }

    /** The server in use changed: its own status counts from now on, starting as reachable. */
    fun serverChanged() {
        val host = sessions.current()?.address?.host?.lowercase()
        publish(Status(host, reachable = true, lastOnlineAt = host?.let { lastSuccess[it] } ?: 0))
    }

    private fun isCurrent(host: String) = sessions.current()?.address?.host?.lowercase() == host

    @Synchronized
    private fun publish(next: Status) {
        val old = mutableStatus.value
        if (old.host == next.host && old.reachable == next.reachable) return
        mutableStatus.value = next
        if (old.host == next.host && !old.reachable && next.reachable) mutableBack.value++
    }

    /** Watches every request of the app's client; added by [FoyarrHttpClient]. */
    internal inner class Watcher : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val host = chain.request().url.host
            val response = try {
                chain.proceed(chain.request())
            } catch (e: IOException) {
                // The proxy asking for a sign-in answered, so the server is there. A request the
                // app cancelled itself (left the screen) says nothing about the server.
                if (e is ProxyChallengeException) success(host) else if (!chain.call().isCanceled()) failure(host)
                throw e
            }
            if (isServerDown(response.code)) failure(host) else success(host)
            return response
        }
    }

    companion object {
        const val GRACE_MS = 10_000L

        /** What a proxy answers while the server behind it does not; 52x and 530 are Cloudflare's own. */
        fun isServerDown(code: Int): Boolean = code in 502..504 || code in 520..527 || code == 530
    }
}
