package io.github.blackrelaxoo.foyarr.core.data.profiles

import io.github.blackrelaxoo.foyarr.core.auth.storage.EncryptedSecretStore
import io.github.blackrelaxoo.foyarr.core.auth.storage.InMemoryBlobStore
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileRepositoryTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val blobs = InMemoryBlobStore()
    private var now = 1_000L
    private var sinceBoot = 1_000L
    private fun repo() = SecretProfileRepository(EncryptedSecretStore({ key }, blobs), clock = { Moment(now, sinceBoot, boot = 1) }, hashPin = { PinHasher.hash(it, iterations = 10) })

    private fun profile(id: String, name: String) = Profile(id = id, serverId = "server", name = name)

    @Test
    fun `profiles and tokens survive a restart and are stored encrypted`() {
        repo().save(profile("u1", "Lea"), "token-lea-123")
        val again = repo()
        assertEquals(listOf("Lea"), again.profiles.value.map { it.name })
        assertEquals("token-lea-123", again.token("u1"))
        blobs.names().forEach { name ->
            val raw = blobs.read(name)!!.decodeToString(throwOnInvalidSequence = false)
            assertFalse(raw.contains("Lea"))
            assertFalse(raw.contains("token-lea-123"))
        }
    }

    @Test
    fun `each profile gets a free colour, and signing in again keeps colour and pin`() {
        val repo = repo()
        val a = repo.save(profile("u1", "A"), "t1")
        val b = repo.save(profile("u2", "B"), "t2")
        assertEquals(0, a.colorIndex)
        assertEquals(1, b.colorIndex)
        repo.setPin("u1", "1234")
        val again = repo.save(profile("u1", "A renamed").copy(imageTag = "img"), "t1-new")
        assertEquals(0, again.colorIndex)
        assertTrue(again.locked)
        assertEquals("A renamed", again.name)
        assertEquals("t1-new", repo.token("u1"))
        assertEquals(2, repo.profiles.value.size)
    }

    @Test
    fun `last used profile is remembered`() {
        val repo = repo()
        repo.save(profile("u1", "A"), "t1")
        repo.save(profile("u2", "B"), "t2")
        assertNull(repo.lastUsed())
        now = 5_000
        repo.markUsed("u2")
        now = 6_000
        repo.markUsed("u1")
        assertEquals("u1", repo().lastUsed()!!.id)
    }

    @Test
    fun `removing a profile deletes its token`() {
        val repo = repo()
        repo.save(profile("u1", "A"), "t1")
        repo.remove("u1")
        assertTrue(repo.profiles.value.isEmpty())
        assertNull(repo.token("u1"))
    }

    @Test
    fun `wrong pins lock the profile, also after a restart, and a right pin unlocks`() {
        val repo = repo()
        repo.save(profile("u1", "A"), "t1")
        repo.setPin("u1", "2468")
        repeat(4) { assertTrue(repo.checkPin("u1", "0000") is PinCheck.Wrong) }
        val fifth = repo.checkPin("u1", "0000") as PinCheck.Wrong
        assertEquals(30_000, fifth.lockedForMs)
        assertTrue(repo().checkPin("u1", "2468") is PinCheck.LockedOut)
        now += 30_000
        assertTrue("the clock alone does not end it", repo().checkPin("u1", "2468") is PinCheck.LockedOut)
        sinceBoot += 30_000
        assertEquals(PinCheck.Right, repo().checkPin("u1", "2468"))
        assertEquals(PinLock(), repo().profiles.value.single().pinLock)
    }

    @Test
    fun `removing the pin unlocks the profile`() {
        val repo = repo()
        repo.save(profile("u1", "A"), "t1")
        repo.setPin("u1", "2468")
        repo.setPin("u1", null)
        assertFalse(repo.profiles.value.single().locked)
        assertEquals(PinCheck.Right, repo.checkPin("u1", "9999"))
    }

    @Test
    fun `a token read from the storage never appears in a log`() {
        repo().save(Profile("log1", "server", "Alex"), "token-from-an-earlier-start")
        assertEquals("token-from-an-earlier-start", repo().token("log1"))
        assertEquals("with <redacted>", io.github.blackrelaxoo.foyarr.core.network.log.AppLog.redact("with token-from-an-earlier-start"))
    }
}
