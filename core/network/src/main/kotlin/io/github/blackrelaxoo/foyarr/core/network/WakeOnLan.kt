package io.github.blackrelaxoo.foyarr.core.network

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress

/**
 * Wake-on-LAN: the "magic packet" (6 bytes 0xFF, then the network card's address 16 times) sent
 * as a UDP broadcast on the local network. Works only where the TV and the server share a network.
 */
object WakeOnLan {
    private const val PORT = 9

    /** `00:11:22:AA:BB:CC`, with `-`, `.` or nothing between the pairs; null if it is not an address. */
    fun parseMac(text: String): ByteArray? {
        val hex = text.trim().replace(Regex("[:\\-. ]"), "")
        if (hex.length != 12 || !hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        return ByteArray(6) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    /** The address written the usual way, `00:11:22:AA:BB:CC`. */
    fun format(mac: ByteArray): String = mac.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }

    fun packet(mac: ByteArray): ByteArray {
        require(mac.size == 6)
        return ByteArray(6) { 0xFF.toByte() } + ByteArray(16 * 6) { mac[it % 6] }
    }

    /** Sends the packet to every network this device is on. False if it could not be sent at all. */
    fun send(
        mac: ByteArray,
        targets: List<InetSocketAddress> = ServerDiscovery.broadcastTargets().map { InetSocketAddress(it.address, PORT) },
        socketFactory: () -> DatagramSocket = { DatagramSocket() },
    ): Boolean {
        val bytes = packet(mac)
        return try {
            socketFactory().use { socket ->
                socket.broadcast = true
                targets.count { target -> runCatching { socket.send(DatagramPacket(bytes, bytes.size, target)) }.isSuccess } > 0
            }
        } catch (_: IOException) {
            false
        }
    }
}
