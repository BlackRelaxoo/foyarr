package io.github.blackrelaxoo.foyarr.core.auth.pairing

import java.security.MessageDigest
import java.security.SecureRandom
import org.bouncycastle.crypto.engines.XSalsa20Engine
import org.bouncycastle.crypto.macs.Poly1305
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import org.bouncycastle.math.ec.rfc7748.X25519

/**
 * The phone page runs on plain HTTP, where `crypto.subtle` does not exist. Both sides therefore
 * use the NaCl constructions that the bundled, audited tweetnacl-js provides:
 *
 * - X25519 with an ephemeral key pair on each side,
 * - key = first 32 bytes of SHA-512("foyarr-pair-v1" || shared || tvPublic || phonePublic || code),
 *   so only someone who knows the code shown on the TV can derive it,
 * - XSalsa20-Poly1305 (`nacl.secretbox`) with a random 24-byte nonce per message.
 *
 * This protects against passive listening on the network, not against an attacker who can change
 * traffic (see docs/SECURITY.md).
 */
object PairingCrypto {
    const val KEY_BYTES = 32
    const val NONCE_BYTES = 24
    const val TAG_BYTES = 16
    private const val CONTEXT = "foyarr-pair-v1"

    class KeyPair(val privateKey: ByteArray, val publicKey: ByteArray)

    private val random = SecureRandom()

    fun generateKeyPair(): KeyPair {
        val privateKey = ByteArray(X25519.SCALAR_SIZE).also { X25519.generatePrivateKey(random, it) }
        return keyPairFrom(privateKey)
    }

    fun keyPairFrom(privateKey: ByteArray): KeyPair {
        val publicKey = ByteArray(X25519.POINT_SIZE)
        X25519.generatePublicKey(privateKey, 0, publicKey, 0)
        return KeyPair(privateKey.copyOf(), publicKey)
    }

    /** Returns null for an invalid public key (all-zero shared secret). */
    fun sharedSecret(privateKey: ByteArray, peerPublicKey: ByteArray): ByteArray? {
        if (peerPublicKey.size != X25519.POINT_SIZE) return null
        val shared = ByteArray(X25519.POINT_SIZE)
        return if (X25519.calculateAgreement(privateKey, 0, peerPublicKey, 0, shared, 0)) shared else null
    }

    fun deriveKey(shared: ByteArray, tvPublic: ByteArray, phonePublic: ByteArray, code: String): ByteArray {
        val digest = MessageDigest.getInstance("SHA-512")
        digest.update(CONTEXT.toByteArray(Charsets.UTF_8))
        digest.update(shared)
        digest.update(tvPublic)
        digest.update(phonePublic)
        digest.update(code.toByteArray(Charsets.UTF_8))
        return digest.digest().copyOf(KEY_BYTES)
    }

    fun randomNonce(): ByteArray = ByteArray(NONCE_BYTES).also(random::nextBytes)

    /** `nacl.secretbox`: 16-byte Poly1305 tag followed by the ciphertext. */
    fun seal(message: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray {
        require(nonce.size == NONCE_BYTES && key.size == KEY_BYTES)
        val engine = XSalsa20Engine().apply { init(true, ParametersWithIV(KeyParameter(key), nonce)) }
        val polyKey = ByteArray(32).also { engine.processBytes(ByteArray(32), 0, 32, it, 0) }
        val ciphertext = ByteArray(message.size).also { engine.processBytes(message, 0, message.size, it, 0) }
        return mac(polyKey, ciphertext) + ciphertext
    }

    /** `nacl.secretbox.open`. Returns null if the box was forged, altered or made with another key. */
    fun open(box: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray? {
        if (box.size < TAG_BYTES || nonce.size != NONCE_BYTES || key.size != KEY_BYTES) return null
        val engine = XSalsa20Engine().apply { init(false, ParametersWithIV(KeyParameter(key), nonce)) }
        val polyKey = ByteArray(32).also { engine.processBytes(ByteArray(32), 0, 32, it, 0) }
        val ciphertext = box.copyOfRange(TAG_BYTES, box.size)
        if (!MessageDigest.isEqual(mac(polyKey, ciphertext), box.copyOf(TAG_BYTES))) return null
        return ByteArray(ciphertext.size).also { engine.processBytes(ciphertext, 0, ciphertext.size, it, 0) }
    }

    private fun mac(polyKey: ByteArray, data: ByteArray): ByteArray {
        val poly = Poly1305().apply { init(KeyParameter(polyKey)) }
        poly.update(data, 0, data.size)
        return ByteArray(TAG_BYTES).also { poly.doFinal(it, 0) }
    }
}
