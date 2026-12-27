package io.github.blackrelaxoo.foyarr.core.auth.pairing

import io.github.blackrelaxoo.foyarr.core.network.log.AppLog

/** Reads a bundled phone page file, for example from the APK assets. */
fun interface AssetSource {
    fun read(name: String): ByteArray?
}

/**
 * Routes of the phone page:
 * - `GET /`, `/app.js`, `/style.css`, `/nacl.min.js`: the page, all from the APK
 * - `GET /api/info`: the TV's public key for this code (public keys are not secret)
 * - `POST /api/hello`: first encrypted message; proves the phone knows the code
 * - `POST /api/msg`: every later message; the reply always carries the current screen
 */
class PhonePageEndpoint(
    private val session: PairingSession,
    private val bridge: PhoneBridge,
    private val assets: AssetSource,
    /** The TV's name, for "Connected to …" on the phone. */
    private val tvName: String? = null,
) : HttpHandler {

    override fun handle(request: HttpRequest): HttpResponse = when (request.method to request.path) {
        "GET" to "/" -> asset("index.html", "text/html; charset=utf-8")
        "GET" to "/app.js" -> asset("app.js", "text/javascript; charset=utf-8")
        "GET" to "/nacl.min.js" -> asset("nacl.min.js", "text/javascript; charset=utf-8")
        "GET" to "/style.css" -> asset("style.css", "text/css; charset=utf-8")
        "GET" to "/api/info" -> HttpResponse.json(200, """{"version":1,"pub":"${session.tvPublicKeyBase64}"}""")
        "POST" to "/api/hello" -> hello(request)
        "POST" to "/api/msg" -> message(request)
        else -> if (request.method == "GET" || request.method == "POST") HttpResponse.text(404, "Not found") else HttpResponse.text(405, "Method not allowed")
    }

    private fun asset(name: String, type: String): HttpResponse =
        assets.read(name)?.let { HttpResponse(200, type, it) } ?: HttpResponse.text(404, "Not found")

    private fun parse(request: HttpRequest): EncryptedRequest? =
        runCatching { protocolJson.decodeFromString(EncryptedRequest.serializer(), request.body.decodeToString()) }.getOrNull()

    private fun hello(request: HttpRequest): HttpResponse {
        val body = parse(request) ?: return HttpResponse.json(400, """{"error":"invalid"}""")
        return when (val result = session.hello(body)) {
            is PairingSession.HelloResult.Accepted -> {
                val phone = PairingSession.Phone(result.phoneId, result.key, 0)
                dispatch(result.request)
                reply(phone, result.request)
            }
            is PairingSession.HelloResult.WrongCode -> HttpResponse.json(403, """{"error":"wrong_code","attemptsLeft":${result.attemptsLeft}}""")
            PairingSession.HelloResult.Busy -> HttpResponse.json(409, """{"error":"busy"}""")
            PairingSession.HelloResult.Invalid -> HttpResponse.json(400, """{"error":"invalid"}""")
        }
    }

    private fun message(request: HttpRequest): HttpResponse {
        val body = parse(request) ?: return HttpResponse.json(400, """{"error":"invalid"}""")
        return when (val result = session.message(body)) {
            is PairingSession.MessageResult.Accepted -> {
                dispatch(result.action)
                reply(result.phone, result.action)
            }
            PairingSession.MessageResult.UnknownPhone -> HttpResponse.json(401, """{"error":"session"}""")
            PairingSession.MessageResult.Invalid -> HttpResponse.json(400, """{"error":"invalid"}""")
        }
    }

    private fun dispatch(action: PhoneAction) {
        // Everything typed on the phone (emails, codes, passwords, user names) stays out of the log,
        // wherever it might show up later, for example in a page title or an error message.
        when (action) {
            is PhoneAction.SubmitForm -> action.values.values.forEach(AppLog::registerSecret)
            is PhoneAction.TypeText -> AppLog.registerSecret(action.text)
            is PhoneAction.JellyfinLogin -> { AppLog.registerSecret(action.user); AppLog.registerSecret(action.password) }
            else -> Unit
        }
        when (action) {
            is PhoneAction.Hello, PhoneAction.Poll, PhoneAction.DownloadLog -> Unit
            else -> runCatching { bridge.onAction(action) }.onFailure { AppLog.e(TAG, "Phone action failed", it) }
        }
    }

    private fun reply(phone: PairingSession.Phone, action: PhoneAction): HttpResponse {
        val log = if (action is PhoneAction.DownloadLog) bridge.exportLog() else null
        val sealed = session.seal(phone, PhoneReply(bridge.screen(), log, tvName))
        return HttpResponse.json(200, protocolJson.encodeToString(EncryptedReply.serializer(), sealed))
    }

    private companion object {
        const val TAG = "PhonePage"
    }
}
