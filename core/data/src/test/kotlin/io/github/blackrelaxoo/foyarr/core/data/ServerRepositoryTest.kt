package io.github.blackrelaxoo.foyarr.core.data

import io.github.blackrelaxoo.foyarr.core.auth.storage.EncryptedSecretStore
import io.github.blackrelaxoo.foyarr.core.auth.storage.InMemoryBlobStore
import io.github.blackrelaxoo.foyarr.core.network.CustomHeader
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerRepositoryTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val blobs = InMemoryBlobStore()
    private fun store() = EncryptedSecretStore({ key }, blobs)
    private var keys = 0
    private fun repository() = SecretServerRepository(store(), newKey = { "k${++keys}" })
    private fun address(host: String) = ServerAddress.parse("https://$host")!!

    @Test
    fun `server and headers survive a restart and are stored encrypted`() {
        val config = ServerConfig(address("jellyfin.example.com"), listOf(CustomHeader("CF-Access-Client-Secret", "s3cr3t-value")), "Home", "12.4.0", wakeMac = "00:11:22:33:44:55")
        val saved = repository().save(config)

        assertEquals(config.copy(key = saved.key), repository().server.value)
        val raw = blobs.read("servers")!!.decodeToString()
        assertFalse(raw.contains("s3cr3t-value"))
        assertFalse(raw.contains("jellyfin.example.com"))
        assertFalse(raw.contains("00:11:22"))
        assertFalse(config.toString().contains("jellyfin.example.com"))
    }

    @Test
    fun `the server stored before milestone 3 becomes the only one in the list and keeps its key`() {
        store().putString("server", """{"address":"https://jellyfin.example.com","name":"Home","proxy":"CLOUDFLARE_ACCESS"}""")
        val first = repository()
        val migrated = first.server.value!!
        assertEquals("Home", migrated.name)
        assertEquals(listOf(migrated), first.servers.value)
        assertNull(blobs.read("server"))
        assertEquals(migrated.key, repository().server.value?.key)
    }

    @Test
    fun `several servers - the last saved is in use, select switches, order and current survive a restart`() {
        val repo = repository()
        val home = repo.save(ServerConfig(address("home.example.com"), id = "h"))
        val friend = repo.save(ServerConfig(address("friend.example.com"), id = "f"))
        assertEquals(friend.key, repo.server.value?.key)
        repo.select(home.key)
        assertEquals(home.key, repo.server.value?.key)
        repo.move(friend.key, -1)
        val again = repository()
        assertEquals(listOf(friend.key, home.key), again.servers.value.map { it.key })
        assertEquals(home.key, again.server.value?.key)
    }

    @Test
    fun `saving the same server again updates it - by key, by jellyfin id or by address - and keeps its label`() {
        val repo = repository()
        val home = repo.save(ServerConfig(address("home.example.com"), id = "h"))
        repo.update(home.key) { it.copy(label = "Our films") }
        // Same Jellyfin server, reached at another address: one entry, new address.
        repo.save(ServerConfig(address("lan.example.com"), id = "h", name = "Home", version = "12.4.0"))
        val one = repo.servers.value.single()
        assertEquals("lan.example.com", one.address.host)
        assertEquals("Our films", one.displayName)
        assertEquals(home.key, one.key)
    }

    @Test
    fun `remove forgets one server and the next one is in use`() {
        val repo = repository()
        val home = repo.save(ServerConfig(address("home.example.com")))
        val friend = repo.save(ServerConfig(address("friend.example.com")))
        repo.remove(friend.key)
        assertEquals(home.key, repo.server.value?.key)
        repo.remove(home.key)
        assertNull(repo.server.value)
        assertNull(repository().server.value)
        assertTrue(repo.servers.value.isEmpty())
    }

    @Test
    fun `display name - label, then jellyfin name, then host`() {
        val base = ServerConfig(address("home.example.com"))
        assertEquals("home.example.com", base.displayName)
        assertEquals("Home", base.copy(name = "Home").displayName)
        assertEquals("Ours", base.copy(name = "Home", label = "Ours").displayName)
    }

    @Test
    fun `profiles find their server by jellyfin id, old servers without id by being the only one`() {
        val repo = repository()
        val old = repo.save(ServerConfig(address("home.example.com")))
        assertEquals(old.key, repo.forProfile("any")?.key)
        val friend = repo.save(ServerConfig(address("friend.example.com"), id = "f"))
        assertEquals(friend.key, repo.forProfile("f")?.key)
        assertEquals(old.key, repo.forProfile("h")?.key)
    }

    @Test
    fun `every saved host is kept out of the log`() {
        repository().save(ServerConfig(address("private-host.example.com")))
        assertFalse(AppLog.redact("GET https://private-host.example.com/Items").contains("private-host"))
    }

    @Test
    fun `presets name the headers of both proxies`() {
        assertEquals(listOf("P-Access-Token-Id", "P-Access-Token"), HeaderPreset.PANGOLIN.headerNames)
        assertEquals(listOf("CF-Access-Client-Id", "CF-Access-Client-Secret"), HeaderPreset.CLOUDFLARE.headerNames)
    }
}
