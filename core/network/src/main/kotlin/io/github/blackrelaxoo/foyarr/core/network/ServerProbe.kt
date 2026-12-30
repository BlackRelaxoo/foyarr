package io.github.blackrelaxoo.foyarr.core.network

import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Public facts about a Jellyfin server, from `/System/Info/Public`. */
data class ServerInfo(val id: String, val name: String, val version: String)

/** Why a server could not be reached, most telling first. Each gets its own message in the UI. */
enum class UnreachableReason {
    TLS,
    HOST_NOT_FOUND,
    TIMEOUT,
    CONNECTION_REFUSED,
    OTHER,

    /** The address only works inside a private network such as NetBird's, and this TV is not in it. */
    PRIVATE_NETWORK,
}

/** What sits at a server address. */
sealed interface ProbeResult {
    /** Jellyfin answered directly; the session (if any) is valid. */
    data class Jellyfin(val address: ServerAddress, val info: ServerInfo) : ProbeResult

    /** Jellyfin answered but is older than [MINIMUM_MAJOR_VERSION]. */
    data class UnsupportedVersion(val address: ServerAddress, val version: String) : ProbeResult

    /** A proxy wants a sign-in first. */
    data class ProxySignInRequired(val address: ServerAddress, val challenge: ProxyChallenge) : ProbeResult

    data class Unreachable(val address: ServerAddress, val reason: UnreachableReason) : ProbeResult

    /** Something answered, but it is neither Jellyfin nor a recognised proxy. */
    data class NotJellyfin(val address: ServerAddress, val httpCode: Int) : ProbeResult

    companion object {
        const val MINIMUM_MAJOR_VERSION = 12
    }
}

/**
 * Asks `/System/Info/Public` without following redirects to another host, and classifies the
 * answer. Same-host redirects (for example http to https, or a missing trailing slash) are followed.
 */
class ServerProbe(
    client: OkHttpClient,
    private val path: String = INFO_PATH,
    private val read: (String) -> ServerInfo? = ::jellyfin,
    private val supported: (String) -> Boolean = ::isSupported,
    /** Whether Jellyfin's Authorization header, which names this TV, belongs to the question. */
    private val forJellyfin: Boolean = true,
) {
    private val client = client.newBuilder().followRedirects(false).followSslRedirects(false).build()

    suspend fun probe(address: ServerAddress): ProbeResult = runInterruptible(Dispatchers.IO) { probeBlocking(address) }

    fun probeBlocking(address: ServerAddress): ProbeResult {
        var current = address
        var url = address.resolve(path)
        repeat(MAX_SAME_HOST_REDIRECTS + 1) {
            try {
                client.newCall(Request.Builder().url(url).header("Accept", "application/json").apply { if (!forJellyfin) tag(NoJellyfinAuthorization::class.java, NoJellyfinAuthorization) }.build()).execute().use { response ->
                    ProxyChallengeDetector.detect(response)?.let { return ProbeResult.ProxySignInRequired(current, it) }
                    if (NetBirdPages.isForbidden(response)) {
                        return ProbeResult.ProxySignInRequired(current, ProxyChallenge.NetBird(null, ProxyChallenge.NetBird.Kind.FORBIDDEN))
                    }
                    if (response.isRedirect) {
                        val location = response.header("Location")?.let(url::resolve)
                            ?: return ProbeResult.NotJellyfin(current, response.code)
                        url = location
                        current = baseFor(location) ?: current
                        return@repeat
                    }
                    if (ServerReachability.isServerDown(response.code)) return ProbeResult.Unreachable(current, UnreachableReason.OTHER)
                    if (!response.isSuccessful) return ProbeResult.NotJellyfin(current, response.code)
                    val info = read(response.body.text()) ?: return ProbeResult.NotJellyfin(current, response.code)
                    return if (supported(info.version)) {
                        ProbeResult.Jellyfin(current, info)
                    } else {
                        ProbeResult.UnsupportedVersion(current, info.version)
                    }
                }
            } catch (e: IOException) {
                e.findProxyChallenge()?.let { return ProbeResult.ProxySignInRequired(current, it) }
                val reason = reasonFor(e)
                val private = reason != UnreachableReason.TLS && PrivateNetwork.isInside(current.host, client.dns)
                return ProbeResult.Unreachable(current, if (private) UnreachableReason.PRIVATE_NETWORK else reason)
            }
        }
        return ProbeResult.NotJellyfin(current, 310)
    }

    /** `https://example.com/jf/System/Info/Public` -> `https://example.com/jf`. */
    private fun baseFor(location: HttpUrl): ServerAddress? {
        val whole = location.encodedPath
        if (!whole.endsWith("/$path", ignoreCase = true)) return null
        val base = location.newBuilder().encodedPath(whole.dropLast(path.length)).query(null).build()
        return ServerAddress.parse(base.toString())
    }

    @Serializable
    private data class PublicSystemInfoDto(
        @SerialName("Id") val id: String? = null,
        @SerialName("ServerName") val serverName: String? = null,
        @SerialName("Version") val version: String? = null,
        @SerialName("ProductName") val productName: String? = null,
        @SerialName("version") val seerrVersion: String? = null,
    )

    companion object {
        const val INFO_PATH = "System/Info/Public"
        private const val SEERR_PATH = "api/v1/status"
        private const val MAX_SAME_HOST_REDIRECTS = 5
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * The same questions for a Seerr behind a proxy of its own (IDEAS, connection without the
         * plugin): its address answers `/api/v1/status` with a version. An answer reads as [ProbeResult.Jellyfin].
         */
        fun ofSeerr(client: OkHttpClient) = ServerProbe(client, SEERR_PATH, ::seerr, supported = { true }, forJellyfin = false)

        private fun jellyfin(body: String): ServerInfo? = dto(body)?.let { dto ->
            val version = dto.version
            val id = dto.id
            if (version.isNullOrBlank() || id.isNullOrBlank()) null else ServerInfo(id, dto.serverName.orEmpty(), version)
        }

        private fun seerr(body: String): ServerInfo? = dto(body)?.seerrVersion?.takeIf { it.isNotBlank() }?.let { ServerInfo("seerr", "Seerr", it) }

        private fun dto(body: String): PublicSystemInfoDto? = try {
            json.decodeFromString<PublicSystemInfoDto>(body)
        } catch (_: Exception) {
            null
        }

        fun isSupported(version: String): Boolean =
            version.substringBefore('.').toIntOrNull()?.let { it >= ProbeResult.MINIMUM_MAJOR_VERSION } ?: false

        /**
         * Picks the most telling reason. OkHttp tries every address of a host and attaches earlier
         * failures as suppressed exceptions, so a TLS error on IPv4 can arrive as "connection
         * refused" on IPv6. A TLS problem or a missing host matters more than a refused fallback.
         */
        fun reasonFor(e: IOException): UnreachableReason =
            allFailures(e).map(::directReason).minByOrNull { it.ordinal } ?: UnreachableReason.OTHER

        private fun directReason(e: Throwable): UnreachableReason = when (e) {
            is SSLException -> UnreachableReason.TLS
            is UnknownHostException -> UnreachableReason.HOST_NOT_FOUND
            is SocketTimeoutException, is InterruptedIOException -> UnreachableReason.TIMEOUT
            is ConnectException, is NoRouteToHostException -> UnreachableReason.CONNECTION_REFUSED
            else -> UnreachableReason.OTHER
        }

        private fun allFailures(root: Throwable): List<Throwable> {
            val seen = LinkedHashSet<Throwable>()
            fun visit(t: Throwable) {
                if (!seen.add(t)) return
                t.cause?.let(::visit)
                t.suppressed.forEach(::visit)
            }
            visit(root)
            return seen.toList()
        }
    }
}
