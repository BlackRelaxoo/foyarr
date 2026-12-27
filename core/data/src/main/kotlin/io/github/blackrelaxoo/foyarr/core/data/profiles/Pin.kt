package io.github.blackrelaxoo.foyarr.core.data.profiles

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString

/** A stored PIN: only a salted, slow hash (PBKDF2-HMAC-SHA256), never the digits. */
@Serializable
data class PinHash(val salt: String, val hash: String, val iterations: Int) {
    override fun toString(): String = "PinHash(<redacted>)"
}

/**
 * Hashes 4-digit PINs. `PBKDF2WithHmacSHA256` from `SecretKeyFactory` only exists from Android 8,
 * and Foyarr supports Android 7.1, so PBKDF2 (RFC 8018) is written out here over `HmacSHA256`,
 * which every Android version has.
 */
object PinHasher {
    const val ITERATIONS = 60_000
    private const val SALT_BYTES = 16
    private const val HASH_BYTES = 32
    private val random = SecureRandom()

    fun isValidPin(pin: String) = pin.length == 4 && pin.all { it in '0'..'9' }

    fun hash(pin: String, iterations: Int = ITERATIONS): PinHash {
        require(isValidPin(pin)) { "A PIN has 4 digits" }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        return PinHash(salt.b64(), pbkdf2(pin.toByteArray(), salt, iterations, HASH_BYTES).b64(), iterations)
    }

    fun matches(pin: String, stored: PinHash): Boolean {
        if (!isValidPin(pin)) return false
        val expected = stored.hash.unb64()
        val actual = pbkdf2(pin.toByteArray(), stored.salt.unb64(), stored.iterations, expected.size)
        return MessageDigest.isEqual(expected, actual)
    }

    /** PBKDF2 with HMAC-SHA256 as the PRF. */
    fun pbkdf2(password: ByteArray, salt: ByteArray, iterations: Int, length: Int): ByteArray {
        require(iterations > 0 && length > 0 && password.isNotEmpty())
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(password, "HmacSHA256")) }
        val blockSize = mac.macLength
        val out = ByteArray(length)
        var block = 1
        var offset = 0
        while (offset < length) {
            mac.update(salt)
            mac.update(byteArrayOf((block ushr 24).toByte(), (block ushr 16).toByte(), (block ushr 8).toByte(), block.toByte()))
            var u = mac.doFinal()
            val t = u.copyOf()
            repeat(iterations - 1) {
                u = mac.doFinal(u)
                for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
            }
            t.copyInto(out, offset, 0, minOf(blockSize, length - offset))
            offset += blockSize
            block++
        }
        return out
    }

    // okio, not java.util.Base64: that needs Android 8.
    private fun ByteArray.b64(): String = toByteString().base64()
    private fun String.unb64(): ByteArray = requireNotNull(decodeBase64()) { "Not Base64" }.toByteArray()
}

/**
 * Now, twice: by the TV's clock, which anyone can change in Android's settings, and by the time
 * since the TV started, which nobody can. [boot] counts the starts; null when Android does not say.
 */
data class Moment(val clock: Long, val sinceBoot: Long = 0, val boot: Int? = null) {
    companion object {
        fun now(context: Context) = Moment(
            clock = System.currentTimeMillis(),
            sinceBoot = SystemClock.elapsedRealtime(),
            boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1).takeIf { it >= 0 },
        )
    }
}

/**
 * Wrong-PIN lockout: after 5 wrong tries wait 30 seconds, and each further wrong try doubles the
 * wait, up to 30 minutes. A right PIN resets it. Stored with the profile, so restarting the app
 * does not reset it, and neither does changing the TV's clock (docs/AUDIT.md, L7). Only after the
 * TV itself was started again does its clock count.
 */
@Serializable
data class PinLock(
    val failures: Int = 0,
    val lockedUntil: Long = 0,
    /** The same moment by the time since start number [boot]. */
    val lockedUntilSinceBoot: Long = 0,
    val boot: Int? = null,
) {

    fun remainingMs(now: Moment): Long {
        val left = if (boot != null && boot == now.boot) lockedUntilSinceBoot - now.sinceBoot else lockedUntil - now.clock
        // A clock set backwards must not lock someone out for longer than the policy allows.
        return left.coerceIn(0, MAX_LOCK_MS)
    }

    fun afterFailure(now: Moment): PinLock {
        val count = failures + 1
        if (count < FREE_TRIES) return PinLock(count)
        val doublings = (count - FREE_TRIES).coerceAtMost(10)
        val wait = (FIRST_LOCK_MS shl doublings).coerceAtMost(MAX_LOCK_MS)
        return PinLock(count, now.clock + wait, now.sinceBoot + wait, now.boot)
    }

    fun triesBeforeLock(): Int = (FREE_TRIES - failures).coerceAtLeast(0)

    companion object {
        const val FREE_TRIES = 5
        const val FIRST_LOCK_MS = 30_000L
        const val MAX_LOCK_MS = 30 * 60_000L
    }
}
