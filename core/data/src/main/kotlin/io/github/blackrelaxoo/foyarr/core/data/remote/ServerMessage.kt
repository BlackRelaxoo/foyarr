package io.github.blackrelaxoo.foyarr.core.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * One message of the server's WebSocket. Read leniently and by hand: the SDK's own types fail on a
 * name they do not know, and one new command of a newer server must not end the connection.
 */
class ServerMessage(val type: String, val data: JsonElement) {
    companion object {
        const val FORCE_KEEP_ALIVE = "ForceKeepAlive"
        const val KEEP_ALIVE = """{"MessageType":"KeepAlive"}"""

        fun parse(text: String): ServerMessage? {
            val message = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            return ServerMessage(message.text("MessageType") ?: return null, message["Data"] ?: JsonNull)
        }
    }
}

internal fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

/** A number, also written as text: the arguments of a command all are. */
internal fun JsonObject.number(name: String): Long? = (this[name] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.trim()?.toDoubleOrNull()?.toLong() }

/** An item's id as the app writes it: without dashes. */
internal fun JsonObject.id(name: String): String? = text(name)?.asId()

internal fun JsonObject.ids(name: String): List<String> = (this[name] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.asId() }

private fun String.asId(): String? = replace("-", "").lowercase().takeIf { id -> id.length == 32 && id.any { it != '0' } }
