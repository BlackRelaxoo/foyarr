package io.github.blackrelaxoo.foyarr.core.auth

import io.github.blackrelaxoo.foyarr.core.auth.storage.EncryptedCookieStorage
import io.github.blackrelaxoo.foyarr.core.auth.storage.EncryptedSecretStore
import io.github.blackrelaxoo.foyarr.core.auth.storage.FileBlobStore
import io.github.blackrelaxoo.foyarr.core.auth.storage.InMemoryBlobStore
import java.nio.file.Files
import javax.crypto.KeyGenerator
import okhttp3.Cookie
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretStoreTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun `round trip and nothing readable at rest`() {
        val dir = Files.createTempDirectory("secrets").toFile()
        val store = EncryptedSecretStore({ key }, FileBlobStore(dir))
        store.putString("token:profile-1", "super-secret-token")
        assertEquals("super-secret-token", store.getString("token:profile-1"))
        // The value and the data key it is encrypted with.
        val files = dir.listFiles()!!
        assertEquals(2, files.size)
        files.forEach { file ->
            assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains("super-secret-token"))
            assertFalse(file.name.contains("profile"))
        }
        store.remove("token:profile-1")
        assertNull(store.getString("token:profile-1"))
    }

    @Test
    fun `whether there is a value is answered without the key`() {
        val dir = Files.createTempDirectory("secrets").toFile()
        EncryptedSecretStore({ key }, FileBlobStore(dir)).putString("home-1", "rows")
        val store = EncryptedSecretStore({ error("the key was asked for") }, FileBlobStore(dir), pause = {})
        assertTrue(store.has("home-1"))
        assertFalse(store.has("home-2"))
        store.remove("home-1")
        assertFalse(store.has("home-1"))
    }

    @Test
    fun `a blob moved to another name does not decrypt`() {
        val blobs = InMemoryBlobStore()
        val store = EncryptedSecretStore({ key }, blobs)
        store.put("a", byteArrayOf(1, 2, 3))
        blobs.write("b", blobs.read("a")!!)
        assertNull(store.get("b"))
        assertArrayEquals(byteArrayOf(1, 2, 3), store.get("a"))
    }

    @Test
    fun `a different key cannot read`() {
        val blobs = InMemoryBlobStore()
        EncryptedSecretStore({ key }, blobs).putString("x", "secret")
        val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertNull(EncryptedSecretStore({ otherKey }, blobs).getString("x"))
    }

    @Test
    fun `cookies survive encryption`() {
        val storage = EncryptedCookieStorage(EncryptedSecretStore({ key }, InMemoryBlobStore()))
        val cookie = Cookie.Builder().name("CF_Authorization").value("v").hostOnlyDomain("example.com").path("/").secure().httpOnly().build()
        storage.save("example.com", listOf(cookie))
        val loaded = storage.load("example.com").single()
        assertEquals("CF_Authorization", loaded.name)
        assertTrue(loaded.secure && loaded.hostOnly && loaded.httpOnly)
        assertTrue(storage.load("other.example.com").isEmpty())

        storage.save("example.com", listOf(cookie.newBuilder().value("a-long-session-value").build()))
        assertEquals("sent <redacted>", io.github.blackrelaxoo.foyarr.core.network.log.AppLog.redact("sent a-long-session-value"))
    }

    /** Counts what reaches the disk and the key, as the Keystore would see it. */
    private class CountingBlobs : io.github.blackrelaxoo.foyarr.core.auth.storage.BlobStore {
        val inner = InMemoryBlobStore()
        var reads = 0
        var writes = 0
        override fun read(name: String): ByteArray? = inner.read(name).also { reads++ }
        override fun write(name: String, bytes: ByteArray) = inner.write(name, bytes).also { writes++ }
        override fun delete(name: String) = inner.delete(name)
    }

    @Test
    fun `a value is decrypted once, then read from memory, and unchanged writes do nothing`() {
        val blobs = CountingBlobs()
        var keyUses = 0
        EncryptedSecretStore({ key }, blobs).putString("cookies:example.com", "CF_Authorization=v")
        val store = EncryptedSecretStore({ keyUses++; key }, blobs)
        blobs.reads = 0
        repeat(50) { assertEquals("CF_Authorization=v", store.getString("cookies:example.com")) }
        assertEquals("the value and the data key", 2, blobs.reads)
        assertNull(store.getString("missing"))
        assertNull(store.getString("missing"))
        assertEquals(3, blobs.reads)
        store.putString("another", "x")
        assertEquals("x", store.getString("another"))
        assertEquals("the Keystore is asked once in a run", 1, keyUses)

        val writes = blobs.writes
        store.putString("cookies:example.com", "CF_Authorization=v")
        assertEquals(writes, blobs.writes)
        store.putString("cookies:example.com", "CF_Authorization=w")
        assertEquals(writes + 1, blobs.writes)
        assertEquals("CF_Authorization=w", store.getString("cookies:example.com"))
        // What is on the disk is the new value, readable by a fresh store.
        assertEquals("CF_Authorization=w", EncryptedSecretStore({ key }, blobs).getString("cookies:example.com"))

        store.remove("cookies:example.com")
        assertNull(store.getString("cookies:example.com"))
        assertNull(EncryptedSecretStore({ key }, blobs).getString("cookies:example.com"))
    }

    @Test
    fun `values handed out are copies, so changing one does not change the store`() {
        val store = EncryptedSecretStore({ key }, InMemoryBlobStore())
        val value = byteArrayOf(1, 2, 3)
        store.put("a", value)
        value[0] = 9
        store.get("a")!![1] = 9
        assertArrayEquals(byteArrayOf(1, 2, 3), store.get("a"))
    }

    /** As versions up to 0.4.0-alpha.3 wrote it: every value with the Keystore's key. */
    private fun oldBlob(name: String, value: String): ByteArray {
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(name.toByteArray())
        val sealed = cipher.doFinal(value.toByteArray())
        return byteArrayOf(1, cipher.iv.size.toByte()) + cipher.iv + sealed
    }

    @Test
    fun `values of earlier versions are read and rewritten, and then need the Keystore only once`() {
        val blobs = InMemoryBlobStore()
        val names = (1..8).map { "token-$it" }
        names.forEach { blobs.write(it, oldBlob(it, "value of $it")) }
        val store = EncryptedSecretStore({ key }, blobs)
        names.forEach { assertEquals("value of $it", store.getString(it)) }
        names.forEach { assertEquals("rewritten", 2, blobs.read(it)!![0].toInt()) }

        var keyUses = 0
        val next = EncryptedSecretStore({ keyUses++; key }, blobs)
        names.forEach { assertEquals("value of $it", next.getString(it)) }
        assertEquals(1, keyUses)
    }

    @Test
    fun `a Keystore that fails for a moment costs nothing, one that keeps failing deletes nothing`() {
        val blobs = InMemoryBlobStore()
        blobs.write("old", oldBlob("old", "from before"))
        EncryptedSecretStore({ key }, blobs).putString("token", "secret")
        val before = blobs.names()

        var failures = 2
        val waits = mutableListOf<Long>()
        val shaky = EncryptedSecretStore({ if (failures-- > 0) throw java.security.KeyStoreException("busy") else key }, blobs, pause = { waits += it })
        assertEquals("secret", shaky.getString("token"))
        assertEquals("two short waits", 2, waits.size)

        val broken = EncryptedSecretStore({ throw java.security.UnrecoverableKeyException("gone") }, blobs, pause = {})
        assertNull(broken.getString("token"))
        assertNull(broken.getString("old"))
        assertEquals("nothing is deleted", before, blobs.names())

        val nextStart = EncryptedSecretStore({ key }, blobs)
        assertEquals("secret", nextStart.getString("token"))
        assertEquals("from before", nextStart.getString("old"))
    }

    @Test
    fun `a value that is not genuine is deleted`() {
        val blobs = InMemoryBlobStore()
        val store = EncryptedSecretStore({ key }, blobs)
        store.putString("token", "secret")
        store.putString("cookies", "c")
        blobs.write("token", blobs.read("token")!!.also { it[it.size - 1] = (it.last() + 1).toByte() })
        blobs.write("cookies", ByteArray(0))
        val next = EncryptedSecretStore({ key }, blobs)
        assertNull(next.getString("token"))
        assertNull(next.getString("cookies"))
        assertEquals(setOf("data-key"), blobs.names())
    }

    @Test
    fun `a write that fails stays in memory and is made up for with the next one`() {
        val inner = InMemoryBlobStore()
        var full = true
        val blobs = object : io.github.blackrelaxoo.foyarr.core.auth.storage.BlobStore by inner {
            override fun write(name: String, bytes: ByteArray) = if (full) throw java.io.IOException("No space left on device") else inner.write(name, bytes)
        }
        val store = EncryptedSecretStore({ key }, blobs)
        store.putString("a", "1")
        store.putString("b", "2")
        assertEquals("1", store.getString("a"))
        assertTrue(inner.names().isEmpty())
        full = false
        store.putString("c", "3")
        val next = EncryptedSecretStore({ key }, blobs)
        assertEquals(listOf("1", "2", "3"), listOf("a", "b", "c").map(next::getString))
    }

    @Test
    fun `writing waits for nobody, and the last value and the last removal win`() {
        val blobs = InMemoryBlobStore()
        val later = java.util.concurrent.LinkedBlockingQueue<Runnable>()
        val store = EncryptedSecretStore({ key }, blobs, writer = { later += it })
        store.putString("a", "1")
        store.putString("a", "2")
        store.putString("b", "3")
        store.remove("b")
        assertEquals("2", store.getString("a"))
        assertNull(store.getString("b"))
        assertTrue("nothing written on the caller's thread", blobs.names().isEmpty())
        while (true) (later.poll() ?: break).run()
        val next = EncryptedSecretStore({ key }, blobs)
        assertEquals("2", next.getString("a"))
        assertNull(next.getString("b"))
    }

    @Test
    fun `many threads, one truth`() {
        val dir = Files.createTempDirectory("secrets").toFile()
        val writer = java.util.concurrent.Executors.newSingleThreadExecutor()
        val store = EncryptedSecretStore({ key }, FileBlobStore(dir), writer)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(8)
        repeat(400) { i -> pool.execute { store.putString("n${i % 10}", "v$i"); store.getString("n${(i + 3) % 10}") } }
        pool.shutdown()
        assertTrue(pool.awaitTermination(20, java.util.concurrent.TimeUnit.SECONDS))
        writer.shutdown()
        assertTrue(writer.awaitTermination(20, java.util.concurrent.TimeUnit.SECONDS))
        val next = EncryptedSecretStore({ key }, FileBlobStore(dir))
        (0 until 10).forEach { assertEquals(store.getString("n$it"), next.getString("n$it")) }
    }
}
