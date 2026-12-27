package io.github.blackrelaxoo.foyarr.core.network

import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * Sends a text document to the person's own Jellyfin server (`POST /ClientLog/Document`), where it
 * lands in the server's log folder. Used for the playback capabilities report and crash reports.
 * Nothing goes anywhere else. Jellyfin answers 403 when the server does not take client logs
 * ("Allow client log upload" in the dashboard) and 413 above 1,000,000 bytes.
 */
class ClientLogUploader(private val http: OkHttpClient, private val identity: ClientIdentity) {
    sealed interface Result {
        /** Saved on the server under this file name. */
        data class Sent(val fileName: String) : Result

        /** The server does not take documents from apps. */
        data object NotAllowed : Result

        data object Failed : Result
    }

    suspend fun upload(address: ServerAddress, token: String, text: String): Result = withContext(Dispatchers.IO) {
        val body = text.take(MAX_CHARS).toRequestBody(TEXT)
        val request = Request.Builder()
            .url(address.resolve("ClientLog/Document"))
            .header(JellyfinAuthorization.HEADER, JellyfinAuthorization.headerValue(identity, token))
            .post(body)
            .build()
        try {
            http.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> Result.Sent(fileName(response.body.text()))
                    response.code == FORBIDDEN -> Result.NotAllowed
                    else -> {
                        AppLog.w(TAG, "Document refused: HTTP ${response.code}")
                        Result.Failed
                    }
                }
            }
        } catch (e: IOException) {
            AppLog.w(TAG, "Document not sent", e)
            Result.Failed
        }
    }

    private fun fileName(json: String): String =
        runCatching { Json.parseToJsonElement(json).jsonObject["FileName"]?.jsonPrimitive?.content }.getOrNull().orEmpty()

    private companion object {
        const val TAG = "ClientLog"
        const val FORBIDDEN = 403

        /** Jellyfin takes at most 1,000,000 bytes; characters can be up to 3 bytes in UTF-8. */
        const val MAX_CHARS = 300_000
        val TEXT = "text/plain; charset=utf-8".toMediaType()
    }
}
