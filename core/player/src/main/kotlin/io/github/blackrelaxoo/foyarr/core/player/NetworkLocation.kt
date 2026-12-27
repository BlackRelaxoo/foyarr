package io.github.blackrelaxoo.foyarr.core.player

import java.net.Inet6Address
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Home or away, for the quality limit: the server counts as "home" when its name leads to an
 * address of the local network (192.168.x, 10.x, 172.16–31.x, fc00::/7, link-local, `.local`).
 * A server behind a proxy or a public name counts as away, which is the careful choice.
 * Lookups go to the system resolver; the host is never logged.
 */
object NetworkLocation {
    suspend fun isLocal(host: String): Boolean = withContext(Dispatchers.IO) {
        if (host.endsWith(".local", ignoreCase = true) || host.equals("localhost", ignoreCase = true)) return@withContext true
        val addresses = runCatching { InetAddress.getAllByName(host).toList() }.getOrDefault(emptyList())
        addresses.isNotEmpty() && addresses.all(::isPrivate)
    }

    fun isPrivate(address: InetAddress): Boolean = when {
        address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress -> true
        // Unique local IPv6 addresses (fc00::/7) are the IPv6 home network.
        address is Inet6Address -> (address.address[0].toInt() and 0xFE) == 0xFC
        else -> false
    }
}
