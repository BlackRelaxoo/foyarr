package io.github.blackrelaxoo.foyarr.core.auth.storage

import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Small encrypted values: proxy cookies, Jellyfin tokens, custom header values. */
interface SecretStore {
    fun get(name: String): ByteArray?
    fun put(name: String, value: ByteArray)
    fun remove(name: String)

    /** Whether there is a value, without reading it. */
    fun has(name: String): Boolean = get(name) != null

    fun getString(name: String): String? = get(name)?.toString(Charsets.UTF_8)
    fun putString(name: String, value: String) = put(name, value.toByteArray(Charsets.UTF_8))
}

/** Raw storage for encrypted blobs. */
interface BlobStore {
    fun read(name: String): ByteArray?
    fun write(name: String, bytes: ByteArray)
    fun delete(name: String)
    fun exists(name: String): Boolean = read(name) != null
}

/** One file per blob, written atomically. File names are hashes, so they reveal nothing. */
class FileBlobStore(private val directory: File) : BlobStore {
    override fun read(name: String): ByteArray? = file(name).takeIf { it.exists() }?.readBytes()

    override fun exists(name: String): Boolean = file(name).exists()

    @Synchronized override fun write(name: String, bytes: ByteArray) {
        directory.mkdirs()
        val target = file(name)
        val temp = File(directory, target.name + ".tmp")
        // On the disk before it takes the old file's place: TV boxes are switched off at the plug.
        FileOutputStream(temp).use { out ->
            out.write(bytes)
            out.fd.sync()
        }
        if (!temp.renameTo(target)) {
            target.delete()
            check(temp.renameTo(target)) { "Could not store a secret" }
        }
    }

    @Synchronized override fun delete(name: String) {
        file(name).delete()
    }

    private fun file(name: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(name.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(directory, "$hash.bin")
    }
}

class InMemoryBlobStore : BlobStore {
    private val blobs = mutableMapOf<String, ByteArray>()
    @Synchronized override fun read(name: String) = blobs[name]?.copyOf()
    @Synchronized fun names(): Set<String> = blobs.keys.toSet()
    @Synchronized override fun write(name: String, bytes: ByteArray) {
        blobs[name] = bytes.copyOf()
    }
    @Synchronized override fun delete(name: String) {
        blobs.remove(name)
    }
}

/**
 * AES-256-GCM. The blob name is authenticated as associated data, so a blob cannot be swapped for
 * another one. Format: version byte, IV length, IV, ciphertext with tag.
 *
 * Two keys: [key] comes from the Android Keystore in the app and never leaves it; it encrypts only
 * the data key, a random AES key in a blob of its own ([DATA_KEY]), which encrypts everything else.
 * On cheap TV boxes every Keystore operation goes to the secure hardware and takes tens of
 * milliseconds; this way a start needs one instead of ten. Values written before (version 1) were
 * encrypted with the Keystore key directly; they are read as before and rewritten.
 *
 * Each value is decrypted once and then kept in memory while the app runs; writing a value that is
 * already stored does nothing. The proxy cookies are read for every request, every poster included.
 * Writing happens on [writer], in order; readers see the new value at once. A write that fails
 * (Keystore busy, disk full) never reaches the caller: the value stays in memory and is written
 * with the next one.
 *
 * Reading deletes a value only when it is certainly of no use: a wrong format, or not genuine. If
 * the Keystore fails, the file stays, and the next start finds everything again.
 */
class EncryptedSecretStore(
    private val key: () -> SecretKey,
    private val blobs: BlobStore,
    private val writer: Executor = Executor(Runnable::run),
    private val pause: (Long) -> Unit = Thread::sleep,
) : SecretStore {

    /** Values read or written so far; [Missing] when there is none. Copies go in and out. */
    private val cache = ConcurrentHashMap<String, Cached>()

    /** Names whose value in [cache] is not on the disk yet, oldest first. */
    private val unwritten = LinkedHashSet<String>()

    override fun get(name: String): ByteArray? {
        when (val cached = cache[name]) {
            is Value -> return cached.bytes.copyOf()
            Missing -> return null
            null -> Unit
        }
        val read = read(name)
        if (read == Unavailable) return null
        // A write in the meantime wins: its value is newer than the one just read.
        cache.putIfAbsent(name, read as Cached)
        return (cache[name] as? Value)?.bytes?.copyOf()
    }

    override fun has(name: String): Boolean = when (cache[name]) {
        is Value -> true
        Missing -> false
        null -> blobs.exists(name)
    }

    override fun put(name: String, value: ByteArray) {
        val same = synchronized(unwritten) {
            val cached = cache[name]
            (cached is Value && cached.bytes.contentEquals(value)).also { if (!it) cache[name] = Value(value.copyOf()) }
        }
        if (!same) store(name)
    }

    override fun remove(name: String) {
        cache[name] = Missing
        store(name)
    }

    private fun store(name: String) {
        synchronized(unwritten) { unwritten += name }
        writer.execute(::writeAll)
    }

    /** Brings the disk up to date with [cache]. */
    private fun writeAll() = synchronized(blobs) {
        while (true) {
            // Taken off first: a value that changes while this one is written is written again.
            val name = synchronized(unwritten) { unwritten.firstOrNull()?.also { unwritten -= it } } ?: break
            try {
                when (val value = cache[name]) {
                    is Value -> blobs.write(name, seal(VERSION, dataKey(create = true) ?: error("no key"), name, value.bytes))
                    else -> blobs.delete(name)
                }
            } catch (e: Exception) {
                AppLog.w(TAG, "Not stored yet: ${e::class.simpleName}")
                synchronized(unwritten) { unwritten += name }
                break
            }
        }
    }

    private fun read(name: String): Read {
        val blob = try {
            blobs.read(name) ?: return Missing
        } catch (e: Exception) {
            AppLog.w(TAG, "A stored value could not be read: ${e::class.simpleName}")
            return Unavailable
        }
        val opened = when (blob.firstOrNull()) {
            VERSION -> {
                val data = try {
                    dataKey(create = false)
                } catch (_: KeystoreUnavailable) {
                    return Unavailable
                }
                data?.let { open(it, name, blob) }
            }
            KEYSTORE_VERSION -> try {
                withKeystore { open(it, name, blob) }?.also { store(name, it) }
            } catch (_: KeystoreUnavailable) {
                return Unavailable
            }
            else -> null
        }
        // Not genuine or a foreign format: treated as missing, the person signs in again.
        if (opened == null) blobs.delete(name)
        return opened?.let(::Value) ?: Missing
    }

    /** Rewrites a value of an earlier version with the data key. */
    private fun store(name: String, value: ByteArray) {
        if (cache.putIfAbsent(name, Value(value)) == null) store(name)
    }

    @Volatile private var dataKey: SecretKey? = null

    /** The data key; null when there is none (or no longer) and [create] is false. */
    private fun dataKey(create: Boolean): SecretKey? = dataKey ?: synchronized(this) {
        dataKey?.let { return it }
        val stored = blobs.read(DATA_KEY)
        val opened = stored?.let { blob -> withKeystore { open(it, DATA_KEY, blob) } }
        val found = opened?.let { SecretKeySpec(it, "AES") }
        if (found == null && create) {
            val new = KeyGenerator.getInstance("AES").apply { init(KEY_BITS) }.generateKey()
            blobs.write(DATA_KEY, withKeystore { seal(KEYSTORE_VERSION, it, DATA_KEY, new.encoded) })
            new.also { dataKey = it }
        } else {
            found?.also { dataKey = it }
        }
    }

    /**
     * Runs [use] with the Keystore's key and tries again after a moment: on cheap boxes the Keystore
     * can be busy or restarting, above all right after the box or an update started.
     */
    private fun <T> withKeystore(use: (SecretKey) -> T): T {
        var last: Exception? = null
        for (wait in RETRY_MS) {
            if (wait > 0) pause(wait)
            try {
                return use(key())
            } catch (e: Exception) {
                last = e
            }
        }
        AppLog.w(TAG, "The Keystore does not answer: ${last?.let { it::class.simpleName }}")
        throw KeystoreUnavailable()
    }

    private fun seal(version: Byte, key: SecretKey, name: String, value: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(name.toByteArray())
        val sealed = cipher.doFinal(value)
        return byteArrayOf(version, cipher.iv.size.toByte()) + cipher.iv + sealed
    }

    /** Null when [blob] is not genuine; any other failure is the key's and is thrown. */
    private fun open(key: SecretKey, name: String, blob: ByteArray): ByteArray? {
        val ivLength = blob.getOrNull(1)?.toInt() ?: return null
        if (ivLength !in 12..16 || blob.size < 2 + ivLength + TAG_BITS / 8) return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, blob, 2, ivLength))
        cipher.updateAAD(name.toByteArray())
        return try {
            cipher.doFinal(blob, 2 + ivLength, blob.size - 2 - ivLength)
        } catch (_: AEADBadTagException) {
            null
        }
    }

    private class KeystoreUnavailable : Exception()

    private sealed interface Read
    private sealed interface Cached : Read
    private class Value(val bytes: ByteArray) : Cached
    private data object Missing : Cached

    /** There is a value, but it cannot be read now. */
    private data object Unavailable : Read

    private companion object {
        const val TAG = "Storage"
        const val DATA_KEY = "data-key"

        /** Encrypted with the Keystore's key: every value of versions up to 0.4.0-alpha.2, and the data key. */
        const val KEYSTORE_VERSION: Byte = 1

        /** Encrypted with the data key. */
        const val VERSION: Byte = 2
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val KEY_BITS = 256
        val RETRY_MS = longArrayOf(0, 100, 400)
    }
}
