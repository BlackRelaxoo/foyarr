package io.github.blackrelaxoo.foyarr.core.data.seerr

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType

/** Reading answers field by field: one odd field must not lose the whole answer. */
internal val seerrJson = Json { ignoreUnknownKeys = true }
internal val JSON_TYPE = "application/json".toMediaType()

/** A whole library's worth of JSON would not fit a small stick's memory. */
internal const val ANSWER_LIMIT = 8L * 1024 * 1024

internal fun parseJson(text: String): JsonElement? = runCatching { seerrJson.parseToJsonElement(text) }.getOrNull()
internal fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }
internal fun JsonObject.long(name: String): Long? = (this[name] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }
internal fun JsonObject.double(name: String): Double? = (this[name] as? JsonPrimitive)?.doubleOrNull
internal fun JsonObject.bool(name: String): Boolean? = (this[name] as? JsonPrimitive)?.booleanOrNull
internal fun JsonObject.array(name: String): JsonArray? = this[name] as? JsonArray
internal fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject
internal fun JsonObject.objects(name: String): List<JsonObject> = array(name).orEmpty().mapNotNull { it as? JsonObject }

/** `2026-12-27T19:02:11Z` in milliseconds. */
internal fun instantMs(text: String?): Long? = text?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
