package io.github.blackrelaxoo.foyarr.signin

import android.content.Context
import android.net.ConnectivityManager
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * The TV's IPv4 address on the home network, where the phone page is served. Never an address the
 * internet can reach (docs/AUDIT.md, L2): a TV that has only such a one offers no phone page.
 */
object LanAddress {
    fun find(context: Context): InetAddress? = fromConnectivity(context) ?: fromInterfaces()

    private fun fromConnectivity(context: Context): InetAddress? {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val network = manager.activeNetwork ?: return null
        return manager.getLinkProperties(network)?.linkAddresses?.map { it.address }?.firstOrNull(::usable)
    }

    private fun fromInterfaces(): InetAddress? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull(::usable)
    }.getOrNull()

    /** 10.x, 172.16.x to 172.31.x, 192.168.x, and 100.64.x to 100.127.x (a provider's or a VPN's own network). */
    internal fun usable(address: InetAddress): Boolean {
        if (address !is Inet4Address) return false
        val (first, second) = address.address.map { it.toInt() and 0xff }
        return address.isSiteLocalAddress || (first == 100 && second in 64..127)
    }
}
