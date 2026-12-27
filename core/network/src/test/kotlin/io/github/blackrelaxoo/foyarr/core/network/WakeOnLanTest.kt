package io.github.blackrelaxoo.foyarr.core.network

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeOnLanTest {
    private val mac = byteArrayOf(0x00, 0x11, 0x22, 0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte())

    @Test
    fun `addresses in the usual ways are understood, anything else is not`() {
        listOf("00:11:22:aa:bb:cc", "00-11-22-AA-BB-CC", "0011.22aa.bbcc", "001122AABBCC", " 00:11:22:AA:BB:CC ").forEach {
            assertArrayEquals(it, mac, WakeOnLan.parseMac(it))
        }
        listOf("", "00:11:22:aa:bb", "00:11:22:aa:bb:cc:dd", "00:11:22:aa:bb:zz", "example.com").forEach { assertNull(it, WakeOnLan.parseMac(it)) }
        assertEquals("00:11:22:AA:BB:CC", WakeOnLan.format(mac))
    }

    @Test
    fun `the magic packet is six 0xFF bytes and the address sixteen times`() {
        val packet = WakeOnLan.packet(mac)
        assertEquals(102, packet.size)
        assertTrue(packet.take(6).all { it == 0xFF.toByte() })
        (0 until 16).forEach { i -> assertArrayEquals(mac, packet.copyOfRange(6 + i * 6, 12 + i * 6)) }
    }

    @Test
    fun `the packet arrives`() {
        DatagramSocket(0, InetAddress.getLoopbackAddress()).use { receiver ->
            receiver.soTimeout = 2_000
            assertTrue(WakeOnLan.send(mac, listOf(InetSocketAddress(InetAddress.getLoopbackAddress(), receiver.localPort))))
            val packet = DatagramPacket(ByteArray(200), 200)
            receiver.receive(packet)
            assertArrayEquals(WakeOnLan.packet(mac), packet.data.copyOf(packet.length))
        }
    }
}
