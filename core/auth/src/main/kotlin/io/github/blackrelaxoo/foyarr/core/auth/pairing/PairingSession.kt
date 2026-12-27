package io.github.blackrelaxoo.foyarr.core.auth.pairing

import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.security.SecureRandom
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okio.ByteString
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString

/**
 * One sign-in screen's pairing state: the code shown on the TV, the TV's ephemeral key pair and
 * the phone that is connected. Rules from the brief:
 * - the code is valid for 10 minutes,
 * - one phone at a time,
 * - after 5 wrong attempts there is a new code; from the second such round on, with a pause that doubles.
 *
 * Nothing recorded on the Wi-Fi can be sent again: a phone's key is good for one connection, and
 * each message's nonce for one message, compared by their bytes, not by how they are written.
 */
class PairingSession(
    private val clock: () -> Long = System::currentTimeMillis,
    private val onCodeChanged: (String) -> Unit = {},
    /** How long a silent phone keeps its place; a phone used as a remote sleeps between presses. */
    private val phoneIdleMs: Long = PHONE_IDLE_MS,
) {
    data class Phone(val id: String, val key: ByteArray, var lastSeen: Long, internal val usedNonces: MutableSet<ByteString> = mutableSetOf())

    sealed interface HelloResult {
        data class Accepted(val phoneId: String, val key: ByteArray, val request: PhoneAction) : HelloResult
        data class WrongCode(val attemptsLeft: Int) : HelloResult
        data object Busy : HelloResult
        data object Invalid : HelloResult
    }

    sealed interface MessageResult {
        data class Accepted(val phone: Phone, val action: PhoneAction) : MessageResult
        data object UnknownPhone : MessageResult
        data object Invalid : MessageResult
    }

    var code: String = PairingCode.generate()
        private set
    var keyPair: PairingCrypto.KeyPair = PairingCrypto.generateKeyPair()
        private set
    private var createdAt = clock()
    private var wrongAttempts = 0
    private var phone: Phone? = null

    /** Phones that connected with the current code; each makes a new key pair every time it connects. */
    private val usedPhoneKeys = mutableSetOf<ByteString>()
    private var wrongRounds = 0
    private var pausedUntil = 0L

    init {
        AppLog.registerSecret(code)
    }

    val tvPublicKeyBase64: String get() = synchronized(this) { b64(keyPair.publicKey) }

    /** Replaces an expired code. Call regularly, for example once a second from the screen. */
    @Synchronized
    fun refreshIfExpired(): Boolean {
        if (clock() - createdAt < CODE_LIFETIME_MS) return false
        regenerate("expired")
        return true
    }

    @Synchronized
    fun hello(request: EncryptedRequest): HelloResult {
        refreshIfExpired()
        phone?.let { if (clock() - it.lastSeen < phoneIdleMs) return HelloResult.Busy else phone = null }
        if (clock() < pausedUntil) return HelloResult.Busy
        val phonePublic = decode(request.pub) ?: return HelloResult.Invalid
        val nonce = decode(request.nonce) ?: return HelloResult.Invalid
        val box = decode(request.box) ?: return HelloResult.Invalid
        if (phonePublic.toByteString() in usedPhoneKeys) return HelloResult.Invalid // recorded and sent again
        val shared = PairingCrypto.sharedSecret(keyPair.privateKey, phonePublic) ?: return HelloResult.Invalid
        val key = PairingCrypto.deriveKey(shared, keyPair.publicKey, phonePublic, code)
        val plain = PairingCrypto.open(box, nonce, key)
        if (plain == null) {
            wrongAttempts++
            val left = MAX_WRONG_ATTEMPTS - wrongAttempts
            AppLog.w(TAG, "Wrong pairing code, $left attempts left")
            if (left <= 0) {
                wrongRounds++
                if (wrongRounds > 1) pausedUntil = clock() + (FIRST_PAUSE_MS shl (wrongRounds - 2).coerceAtMost(5)).coerceAtMost(LONGEST_PAUSE_MS)
                regenerate("too many wrong attempts")
            }
            return HelloResult.WrongCode(left.coerceAtLeast(0))
        }
        val action = runCatching { protocolJson.decodeFromString<PhoneAction>(plain.decodeToString()) }.getOrNull()
            ?: return HelloResult.Invalid
        val id = randomId()
        val connected = Phone(id, key, clock())
        connected.usedNonces += nonce.toByteString()
        usedPhoneKeys += phonePublic.toByteString()
        phone = connected
        wrongAttempts = 0
        wrongRounds = 0
        AppLog.i(TAG, "Phone connected")
        return HelloResult.Accepted(id, key, action)
    }

    @Synchronized
    fun message(request: EncryptedRequest): MessageResult {
        val current = phone?.takeIf { it.id == request.sid && clock() - it.lastSeen < phoneIdleMs } ?: return MessageResult.UnknownPhone
        val nonce = decode(request.nonce) ?: return MessageResult.Invalid
        if (nonce.toByteString() in current.usedNonces) return MessageResult.Invalid // replay
        val box = decode(request.box) ?: return MessageResult.Invalid
        val plain = PairingCrypto.open(box, nonce, current.key) ?: return MessageResult.Invalid
        // Remembered only now: others on the network cannot fill the memory with made-up ones.
        current.usedNonces += nonce.toByteString()
        if (current.usedNonces.size > MAX_MESSAGES) phone = null
        val action = runCatching { protocolJson.decodeFromString<PhoneAction>(plain.decodeToString()) }.getOrNull()
            ?: return MessageResult.Invalid
        current.lastSeen = clock()
        return MessageResult.Accepted(current, action)
    }

    fun seal(phone: Phone, reply: PhoneReply): EncryptedReply {
        val nonce = PairingCrypto.randomNonce()
        val box = PairingCrypto.seal(protocolJson.encodeToString(PhoneReply.serializer(), reply).toByteArray(), nonce, phone.key)
        return EncryptedReply(sid = phone.id, nonce = b64(nonce), box = b64(box))
    }

    @Synchronized
    fun disconnectPhone() {
        phone = null
    }

    @Synchronized
    fun hasPhone(): Boolean = phone?.let { clock() - it.lastSeen < phoneIdleMs } ?: false

    private fun regenerate(reason: String) {
        code = PairingCode.generate()
        AppLog.registerSecret(code)
        keyPair = PairingCrypto.generateKeyPair()
        createdAt = clock()
        wrongAttempts = 0
        usedPhoneKeys.clear()
        AppLog.i(TAG, "New pairing code ($reason)")
        onCodeChanged(code)
    }

    companion object {
        const val CODE_LIFETIME_MS = 10 * 60 * 1000L
        const val PHONE_IDLE_MS = 2 * 60 * 1000L
        const val MAX_WRONG_ATTEMPTS = 5
        const val FIRST_PAUSE_MS = 15_000L
        const val LONGEST_PAUSE_MS = 5 * 60 * 1000L

        /** Then the phone connects again; about 14 hours of the page asking once a second. */
        private const val MAX_MESSAGES = 50_000
        private const val TAG = "Pairing"
        private val random = SecureRandom()

        fun b64(bytes: ByteArray): String = bytes.toByteString().base64()
        fun decode(text: String?): ByteArray? = text?.decodeBase64()?.toByteArray()
        private fun randomId(): String = ByteArray(16).also(random::nextBytes).let(::b64)
    }
}

@Serializable
data class EncryptedRequest(
    @SerialName("sid") val sid: String? = null,
    @SerialName("pub") val pub: String? = null,
    @SerialName("nonce") val nonce: String,
    @SerialName("box") val box: String,
)

@Serializable
data class EncryptedReply(val sid: String, val nonce: String, val box: String)
