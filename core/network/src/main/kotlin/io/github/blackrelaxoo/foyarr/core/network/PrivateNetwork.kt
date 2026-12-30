package io.github.blackrelaxoo.foyarr.core.network

import java.net.Inet4Address
import java.net.InetAddress
import okhttp3.Dns

/**
 * Addresses that only devices inside a network such as NetBird's (or Tailscale's) can reach. Asked
 * after a connection failed, so the person hears why instead of "check for typos".
 */
object PrivateNetwork {
    /** Names NetBird gives its devices, known to nobody outside. */
    private val NAMES = listOf(".netbird.cloud", ".netbird.selfhosted")

    fun isInside(host: String, dns: Dns = Dns.SYSTEM): Boolean =
        NAMES.any { host.endsWith(it, ignoreCase = true) } || lookup(host, dns).any(::isOverlay)

    /** 100.64.0.0/10, the range these networks give their devices. */
    private fun isOverlay(address: InetAddress): Boolean {
        val bytes = (address as? Inet4Address)?.address ?: return false
        return bytes[0].toInt() == 100 && bytes[1].toInt() and 0xC0 == 64
    }

    private fun lookup(host: String, dns: Dns): List<InetAddress> = try {
        dns.lookup(host)
    } catch (_: Exception) {
        emptyList()
    }
}
