package io.github.blackrelaxoo.foyarr.core.auth

import io.github.blackrelaxoo.foyarr.core.auth.pairing.EncryptedReply
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingCrypto
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingSession.Companion.b64
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingSession.Companion.decode
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneReply
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** A phone, implemented in Kotlin: does what the phone page's JavaScript does. */
class TestPhone(private val base: HttpUrl, private val client: OkHttpClient = OkHttpClient()) {
    private val json = Json { classDiscriminator = "type"; ignoreUnknownKeys = true; encodeDefaults = true }
    private var key: ByteArray? = null
    var sid: String? = null
        private set
    var lastStatus = 0
        private set
    var lastError: String? = null
        private set
    var lastNonce: String? = null
    var lastBox: String? = null
    private var lastHello: String? = null

    /** Sends the recorded first message again, as somebody listening on the Wi-Fi could. */
    fun replayHello(): Int {
        post("/api/hello", lastHello!!)
        return lastStatus
    }

    fun connect(code: String, lang: String = "en"): PhoneReply? {
        val tvPub = decode(get("/api/info").let { Json.parseToJsonElement(it) as JsonObject }["pub"]!!.jsonPrimitive.content)!!
        val pair = PairingCrypto.generateKeyPair()
        val shared = PairingCrypto.sharedSecret(pair.privateKey, tvPub)!!
        val k = PairingCrypto.deriveKey(shared, tvPub, pair.publicKey, code)
        val body = encrypt(k, PhoneAction.Hello(lang))
        lastHello = """{"pub":"${b64(pair.publicKey)}","nonce":"${body.first}","box":"${body.second}"}"""
        val response = post("/api/hello", lastHello!!) ?: return null
        key = k
        return decrypt(response)
    }

    fun send(action: PhoneAction): PhoneReply? {
        val (nonce, box) = encrypt(key!!, action)
        lastNonce = nonce
        lastBox = box
        return post("/api/msg", """{"sid":"$sid","nonce":"$nonce","box":"$box"}""")?.let(::decrypt)
    }

    fun replayLast(): Int {
        post("/api/msg", """{"sid":"$sid","nonce":"$lastNonce","box":"$lastBox"}""")
        return lastStatus
    }

    private fun encrypt(k: ByteArray, action: PhoneAction): Pair<String, String> {
        val nonce = PairingCrypto.randomNonce()
        val box = PairingCrypto.seal(json.encodeToString(PhoneAction.serializer(), action).toByteArray(), nonce, k)
        return b64(nonce) to b64(box)
    }

    private fun decrypt(text: String): PhoneReply {
        val reply = json.decodeFromString(EncryptedReply.serializer(), text)
        sid = reply.sid
        val plain = PairingCrypto.open(decode(reply.box)!!, decode(reply.nonce)!!, key!!)!!
        return json.decodeFromString(PhoneReply.serializer(), plain.decodeToString())
    }

    fun get(path: String): String = client.newCall(Request.Builder().url(base.resolve(path)!!).build()).execute().use { it.body.string() }

    private fun post(path: String, body: String): String? =
        client.newCall(Request.Builder().url(base.resolve(path)!!).post(body.toRequestBody("application/json".toMediaType())).build()).execute().use {
            lastStatus = it.code
            val text = it.body.string()
            if (it.isSuccessful) text else { lastError = text; null }
        }
}
