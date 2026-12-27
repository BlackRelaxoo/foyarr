package io.github.blackrelaxoo.foyarr.core.auth.proxylogin

import io.github.blackrelaxoo.foyarr.core.auth.pairing.AssetSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The scripts a real browser runs inside the sign-in page (`assets/login/`), and the parsing of
 * their results. Shared by the Android WebView and the Chromium test browser, so both run the
 * exact same code.
 */
class LoginScripts(assets: AssetSource) {
    private val snapshot = read(assets, "snapshot.js")
    private val fill = read(assets, "fill.js")
    private val keyboard = read(assets, "keyboard.js")

    fun snapshot(): String = snapshot

    fun fill(plan: FillPlan): String = fill.replace("FOYARR_PLAN", json.encodeToString(FillPlan.serializer(), plan))

    fun keyboard(op: String, text: String = ""): String =
        keyboard.replace("FOYARR_COMMAND", buildJsonObject { put("op", op); put("text", text) }.toString())

    /** snapshot.js returns a JSON string; a browser hands it back as that string, unquoted. */
    fun parseSnapshot(result: String?): PageSnapshot? =
        result?.takeIf { it.startsWith("{") }?.let { runCatching { json.decodeFromString(PageSnapshot.serializer(), it) }.getOrNull() }

    companion object {
        // encodeDefaults: fill.js expects every key, including an empty list of values.
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        private fun read(assets: AssetSource, name: String): String =
            requireNotNull(assets.read("login/$name")) { "Missing asset login/$name" }.decodeToString()

        /** Android's evaluateJavascript returns results JSON-encoded: a string comes back quoted. */
        fun unquote(result: String?): String? = when {
            result == null || result == "null" -> null
            result.startsWith("\"") -> runCatching { Json.decodeFromString(JsonPrimitive.serializer(), result).content }.getOrNull()
            else -> result
        }
    }
}
