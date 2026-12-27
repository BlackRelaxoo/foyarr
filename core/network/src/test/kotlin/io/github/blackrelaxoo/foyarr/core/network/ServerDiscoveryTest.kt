package io.github.blackrelaxoo.foyarr.core.network

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerDiscoveryTest {
    private val responders = mutableListOf<DatagramSocket>()

    @After
    fun stop() = responders.forEach { it.close() }

    /** A fake Jellyfin on localhost that answers the question [times] times with [reply]. */
    private fun responder(reply: String, times: Int = 1, question: String = ServerDiscovery.QUESTION): InetSocketAddress {
        val socket = DatagramSocket(0, InetAddress.getLoopbackAddress())
        responders += socket
        thread(isDaemon = true) {
            val buffer = ByteArray(1024)
            runCatching {
                while (true) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val text = String(packet.data, 0, packet.length)
                    if (!text.contains(question, ignoreCase = true)) continue
                    val bytes = reply.toByteArray()
                    repeat(times) { socket.send(DatagramPacket(bytes, bytes.size, packet.socketAddress)) }
                }
            }
        }
        return InetSocketAddress(InetAddress.getLoopbackAddress(), socket.localPort)
    }

    private fun reply(id: String, name: String, address: String = "http://192.0.2.10:8096") =
        """{"Address":"$address","Id":"$id","Name":"$name","EndpointAddress":null}"""

    private fun discover(targets: List<InetSocketAddress>, timeoutMs: Long = 600) =
        runBlocking { ServerDiscovery(targets = { targets }).discover(timeoutMs).toList() }

    @Test
    fun `nobody answers - nothing is emitted and the search ends after the timeout`() {
        val silent = DatagramSocket(0, InetAddress.getLoopbackAddress()).also { responders += it }
        val started = System.currentTimeMillis()
        val results = discover(listOf(InetSocketAddress(InetAddress.getLoopbackAddress(), silent.localPort)), timeoutMs = 300)
        assertEquals(emptyList<List<DiscoveredServer>>(), results)
        assertTrue(System.currentTimeMillis() - started in 250..2_000)
    }

    @Test
    fun `one server answers`() {
        val results = discover(listOf(responder(reply("a1", "Living room"))))
        assertEquals(1, results.size)
        val server = results.single().single()
        assertEquals("a1", server.id)
        assertEquals("Living room", server.name)
        assertEquals("http://192.0.2.10:8096/", server.address.toString())
    }

    @Test
    fun `two servers answer - each new one is emitted with the ones before`() {
        val results = discover(
            listOf(
                responder(reply("a1", "Living room")),
                responder(reply("b2", "Cellar", "https://media.example.com/jellyfin")),
            ),
        )
        assertEquals(2, results.size)
        assertEquals(1, results[0].size)
        assertEquals(setOf("a1", "b2"), results[1].map { it.id }.toSet())
        assertEquals("https://media.example.com/jellyfin", results[1].first { it.id == "b2" }.address.toString())
    }

    @Test
    fun `a server that answers twice is listed once`() {
        val results = discover(listOf(responder(reply("a1", "Living room"), times = 2), responder(reply("a1", "Living room"))))
        assertEquals(1, results.size)
        assertEquals(listOf("a1"), results.single().map { it.id })
    }

    @Test
    fun `the question is the one Jellyfin listens for, and odd replies are ignored`() {
        val results = discover(
            listOf(
                responder("not json"),
                responder("""{"Name":"x","Address":"http://192.0.2.10:8096"}"""),
                responder(reply("", "No id")),
                responder(reply("c3", "Right")),
            ),
        )
        assertEquals(listOf("c3"), results.last().map { it.id })
    }

    @Test
    fun `a reply without a name uses the host`() {
        val server = ServerDiscovery.parse("""{"Address":"http://192.0.2.7:8096","Id":"d4","Name":""}""")
        assertEquals("192.0.2.7", server?.name)
    }

    private val sender: InetAddress = InetAddress.getByAddress(byteArrayOf(192.toByte(), 0, 2, 10))
    private fun info(id: String) = ServerInfo(id, "Living room", "12.4.0")

    @Test
    fun `an answer without a port - that host on 8096 and the sender's IP are tried too`() {
        val server = ServerDiscovery.parse(reply("a1", "Living room", "http://192.0.2.10"), sender)!!
        assertEquals(listOf("http://192.0.2.10/", "http://192.0.2.10:8096/"), server.candidates.map { it.toString() })
        val other = ServerDiscovery.parse(reply("a1", "Living room", "http://198.51.100.7"), sender)!!
        assertEquals(listOf("http://198.51.100.7/", "http://198.51.100.7:8096/", "http://192.0.2.10:8096/"), other.candidates.map { it.toString() })
    }

    @Test
    fun `Docker's internal address - the sender's IP on 8096 comes second`() {
        val server = ServerDiscovery.parse(reply("a1", "Living room", "http://172.17.0.2:8096"), sender)!!
        assertEquals(listOf("http://172.17.0.2:8096/", "http://192.0.2.10:8096/"), server.candidates.map { it.toString() })
    }

    @Test
    fun `an https address keeps its own port and no address at all still has the sender`() {
        val proxied = ServerDiscovery.parse(reply("a1", "Living room", "https://media.example.com"), sender)!!
        assertEquals(listOf("https://media.example.com/", "http://192.0.2.10:8096/"), proxied.candidates.map { it.toString() })
        val bare = ServerDiscovery.parse("""{"Id":"a1","Name":"Living room"}""", sender)!!
        assertEquals("http://192.0.2.10:8096/", bare.address.toString())
    }

    @Test
    fun `only an address where Jellyfin answers is offered, and it is the one shown`() = runBlocking {
        val discovery = ServerDiscovery(targets = { emptyList() })
        val server = ServerDiscovery.parse(reply("a1", "Living room", "http://172.17.0.2:8096"), sender)!!
        val tried = mutableListOf<String>()
        val found = discovery.check(server) { address ->
            tried += address.toString()
            if (address.host == "192.0.2.10") ProbeResult.Jellyfin(address, info("a1")) else ProbeResult.Unreachable(address, UnreachableReason.CONNECTION_REFUSED)
        }
        assertEquals("http://192.0.2.10:8096/", found!!.address.toString())
        assertEquals(listOf("http://172.17.0.2:8096/", "http://192.0.2.10:8096/"), tried)

        assertEquals(null, discovery.check(server) { ProbeResult.Unreachable(it, UnreachableReason.TIMEOUT) })
        // Another Jellyfin at that address is not the one that answered.
        assertEquals(null, discovery.check(server) { ProbeResult.Jellyfin(it, info("someone-else")) })
    }
}
