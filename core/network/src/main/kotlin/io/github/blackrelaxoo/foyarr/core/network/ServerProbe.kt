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
enum class UnreachableReason { TLS, HOST_NOT_FOUND, TIMEOUT, CONNECTION_REFUSED, OTHER }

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
class ServerProbe(client: OkHttpClient) {
    private val client = client.newBuilder().followRedirects(false).followSslRedirects(false).build()

    suspend fun probe(address: ServerAddress): ProbeResult = runInterruptible(Dispatchers.IO) { probeBlocking(address) }

    fun probeBlocking(address: ServerAddress): ProbeResult {
        var current = address
        var url = address.resolve(INFO_PATH)
        repeat(MAX_SAME_HOST_REDIRECTS + 1) {
            try {
                client.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { response ->
                    ProxyChallengeDetector.detect(response)?.let { return ProbeResult.ProxySignInRequired(current, it) }
                    if (response.isRedirect) {
                        val location = response.header("Location")?.let(url::resolve)
                            ?: return ProbeResult.NotJellyfin(current, response.code)
                        url = location
                        current = baseFor(location) ?: current
                        return@repeat
                    }
                    if (ServerReachability.isServerDown(response.code)) return ProbeResult.Unreachable(current, UnreachableReason.OTHER)
                    if (!response.isSuccessful) return ProbeResult.NotJellyfin(current, response.code)
                    val info = parse(response.body.text()) ?: return ProbeResult.NotJellyfin(current, response.code)
                    return if (isSupported(info.version)) {
                        ProbeResult.Jellyfin(current, info)
                    } else {
                        ProbeResult.UnsupportedVersion(current, info.version)
                    }
                }
            } catch (e: IOException) {
                e.findProxyChallenge()?.let { return ProbeResult.ProxySignInRequired(current, it) }
                return ProbeResult.Unreachable(current, reasonFor(e))
            }
        }
        return ProbeResult.NotJellyfin(current, 310)
    }

    /** `https://example.com/jf/System/Info/Public` -> `https://example.com/jf`. */
    private fun baseFor(location: HttpUrl): ServerAddress? {
        val path = location.encodedPath
        if (!path.endsWith("/$INFO_PATH", ignoreCase = true)) return null
        val base = location.newBuilder().encodedPath(path.dropLast(INFO_PATH.length)).query(null).build()
        return ServerAddress.parse(base.toString())
    }

    private fun parse(body: String): ServerInfo? = try {
        val dto = json.decodeFromString<PublicSystemInfoDto>(body)
        val version = dto.version
        val id = dto.id
        if (version.isNullOrBlank() || id.isNullOrBlank()) null else ServerInfo(id, dto.serverName.orEmpty(), version)
    } catch (_: Exception) {
        null
    }

    @Serializable
    private data class PublicSystemInfoDto(
        @SerialName("Id") val id: String? = null,
        @SerialName("ServerName") val serverName: String? = null,
        @SerialName("Version") val version: String? = null,
        @SerialName("ProductName") val productName: String? = null,
    )

    companion object {
        const val INFO_PATH = "System/Info/Public"
        private const val MAX_SAME_HOST_REDIRECTS = 5
        private val json = Json { ignoreUnknownKeys = true }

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
