package io.github.blackrelaxoo.foyarr.core.network

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A Jellyfin server that answered on the local network. */
data class DiscoveredServer(
    /** Jellyfin's server id. */
    val id: String,
    /** The server name chosen in Jellyfin's dashboard. */
    val name: String,
    /** The address to use: after [ServerDiscovery.check], one that answered `/System/Info/Public`. */
    val address: ServerAddress,
    /**
     * Where the server may be reached, best first: the address in its answer, that host on
     * Jellyfin's port when the answer named none, and the sender's own IP on that port. A
     * published address without a port, or Docker's internal address, is common.
     */
    val candidates: List<ServerAddress> = listOf(address),
) {
    override fun toString(): String = "DiscoveredServer(id=$id)"
}

/**
 * Jellyfin's auto-discovery: a UDP datagram containing `who is JellyfinServer?` sent to port 7359;
 * every server with auto-discovery on (the default) answers with
 * `{"Address": ..., "Id": ..., "Name": ..., "EndpointAddress": ...}` (checked against Jellyfin's
 * `AutoDiscoveryHost` and `ServerDiscoveryInfo`). Nothing private is sent: the question is the
 * same for every client.
 */
class ServerDiscovery(
    /** Where the question goes: the broadcast addresses of this device's networks. */
    private val targets: () -> List<InetSocketAddress> = ::broadcastTargets,
    private val socketFactory: () -> DatagramSocket = { DatagramSocket() },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /**
     * Asks once and emits the servers found so far each time a new one answers, for [timeoutMs].
     * A server that answers twice (several networks, or a repeated reply) is listed once.
     */
    fun discover(timeoutMs: Long = DEFAULT_TIMEOUT_MS): Flow<List<DiscoveredServer>> = flow {
        val socket = try {
            socketFactory().apply { broadcast = true }
        } catch (_: IOException) {
            return@flow
        }
        socket.use {
            val question = QUESTION.toByteArray(Charsets.UTF_8)
            targets().forEach { target ->
                // One network refusing broadcasts must not stop the others.
                try {
                    socket.send(DatagramPacket(question, question.size, target))
                } catch (_: IOException) {
                } catch (_: SecurityException) {
                }
            }
            val found = LinkedHashMap<String, DiscoveredServer>()
            val buffer = ByteArray(MAX_REPLY)
            val deadline = clock() + timeoutMs
            while (true) {
                val left = deadline - clock()
                if (left <= 0) break
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.soTimeout = left.toInt().coerceAtLeast(1)
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    break
                } catch (_: IOException) {
                    break
                }
                val server = parse(String(packet.data, packet.offset, packet.length, Charsets.UTF_8), packet.address) ?: continue
                if (found.put(server.id, server) == null) emit(found.values.toList())
            }
        }
    }.flowOn(Dispatchers.IO)

    @Serializable
    private data class Reply(
        @kotlinx.serialization.SerialName("Address") val address: String? = null,
        @kotlinx.serialization.SerialName("Id") val id: String? = null,
        @kotlinx.serialization.SerialName("Name") val name: String? = null,
    )

    /**
     * The first of [server]'s candidates where Jellyfin answers `/System/Info/Public` (with the same
     * server id, when it tells one), as [DiscoveredServer.address]; null if none does, so a server
     * that cannot be reached from here is never offered.
     */
    suspend fun check(server: DiscoveredServer, probe: suspend (ServerAddress) -> ProbeResult): DiscoveredServer? {
        for (candidate in server.candidates) {
            val result = probe(candidate) as? ProbeResult.Jellyfin ?: continue
            if (result.info.id.isNotBlank() && !result.info.id.equals(server.id, ignoreCase = true)) continue
            return server.copy(address = result.address)
        }
        return null
    }

    companion object {
        const val PORT = 7359

        /** Jellyfin's default HTTP port, tried when an answer names no port or cannot be reached. */
        const val JELLYFIN_HTTP_PORT = 8096
        const val QUESTION = "who is JellyfinServer?"
        const val DEFAULT_TIMEOUT_MS = 3_000L
        private const val MAX_REPLY = 8 * 1024
        private val json = Json { ignoreUnknownKeys = true }

        /** Reads one reply from [sender]; anything that is not a usable Jellyfin answer is ignored. */
        fun parse(text: String, sender: InetAddress? = null): DiscoveredServer? {
            val reply = runCatching { json.decodeFromString(Reply.serializer(), text) }.getOrNull() ?: return null
            val id = reply.id?.takeIf { it.isNotBlank() } ?: return null
            val raw = reply.address?.trim().orEmpty()
            val stated = ServerAddress.parse(raw)?.takeIf { raw.contains("://") }
            val fromSender = sender?.takeIf { it is Inet4Address && !it.isAnyLocalAddress }?.hostAddress?.let { ServerAddress.parse("http://$it:$JELLYFIN_HTTP_PORT") }
            val candidates = buildList {
                if (stated != null) {
                    add(stated)
                    // "http://192.168.1.5": a published address without its port.
                    if (stated.baseUrl.scheme == "http" && !hasPort(raw)) {
                        ServerAddress.parse("http://${stated.host.let { if (':' in it) "[$it]" else it }}:$JELLYFIN_HTTP_PORT")?.let(::add)
                    }
                }
                fromSender?.let(::add)
            }.distinct()
            val address = candidates.firstOrNull() ?: return null
            val name = reply.name?.takeIf { it.isNotBlank() } ?: address.host
            return DiscoveredServer(id, name, address, candidates)
        }

        /** Whether [url] names its port itself ("http://host:8096"), not just a scheme's default. */
        private fun hasPort(url: String): Boolean {
            val authority = url.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }.substringAfterLast('@')
            return if (authority.startsWith("[")) authority.substringAfter(']').startsWith(":") else ':' in authority
        }

        /** The broadcast address of every IPv4 network this device is on, and the general one. */
        fun broadcastTargets(): List<InetSocketAddress> {
            val addresses = LinkedHashSet<InetAddress>()
            runCatching {
                NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                    .filter { it.isUp && !it.isLoopback }
                    .flatMap { it.interfaceAddresses }
                    .filter { it.address is Inet4Address }
                    .mapNotNullTo(addresses) { it.broadcast }
            }
            addresses += InetAddress.getByName("255.255.255.255")
            return addresses.map { InetSocketAddress(it, PORT) }
        }
    }
}
