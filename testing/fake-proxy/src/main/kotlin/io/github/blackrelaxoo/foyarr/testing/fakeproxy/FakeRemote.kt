package io.github.blackrelaxoo.foyarr.testing.fakeproxy

import java.io.IOException
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.internal.ws.RealWebSocket

/**
 * The server's WebSocket and what goes over it, as Jellyfin 12 does it: only for a signed-in user,
 * a ForceKeepAlive first, and messages of the form Data, MessageId, MessageType. The functions
 * below send what the dashboard ("Playback" on a device, "Send message") and other apps ("Play on")
 * lead to.
 */
class FakeRemote {
    /** Called when a user's last connection is gone; Jellyfin ends the session then. */
    @Volatile internal var onGone: (userId: String) -> Unit = {}

    /** One open connection. */
    inner class Connection(val userId: String, val request: RecordedRequest) {
        @Volatile internal var socket: WebSocket? = null
            set(value) {
                val before = field
                field = value
                if (before != null && value == null && open(userId) == null) onGone(userId)
            }

        /** Everything the app sent, as text. */
        val received = CopyOnWriteArrayList<String>()
        val open: Boolean get() = socket != null

        /** Breaks the connection without a goodbye, as when the server or the network goes away. */
        fun breakOff() {
            // The server's side of a WebSocket has no call to cancel; this drops the connection under it.
            (socket as? RealWebSocket)?.failWebSocket(IOException("gone"), null)
            socket = null
        }

        /** Closes it properly, as when the server shuts down. */
        fun close() {
            socket?.close(1001, null)
            socket = null
        }
    }

    /** Every connection there was, the newest last. */
    val connections = CopyOnWriteArrayList<Connection>()

    /** So long after accepting a connection the server knows whose it is; what it sends that person before is lost. */
    @Volatile var slowToKnowMs = 0L

    /** Capabilities as posted: the user and the body. */
    val capabilities = CopyOnWriteArrayList<Pair<String, String>>()

    /** What the server asks for: a sign of life within this many seconds. */
    @Volatile var keepAliveSeconds = 60

    /** Like a proxy that passes no WebSockets on: an answer with this status instead. */
    @Volatile var refuseWith: Int? = null

    fun open(userId: String): Connection? = connections.lastOrNull { it.userId == userId && it.open }

    internal fun upgrade(request: RecordedRequest, userId: String?): MockResponse {
        refuseWith?.let { return MockResponse.Builder().code(it).addHeader("Content-Type", "text/html").body("<html><h1>Upgrade not supported</h1></html>").build() }
        if (userId == null) return MockResponse.Builder().code(401).build()
        if (!request.headers["Upgrade"].equals("websocket", ignoreCase = true)) return MockResponse.Builder().code(400).build()
        val connection = Connection(userId, request)
        connections += connection
        return MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Thread.sleep(slowToKnowMs)
                connection.socket = webSocket
                webSocket.send(message("ForceKeepAlive", JsonPrimitive(keepAliveSeconds)))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                connection.received += text
                if (text.contains("\"KeepAlive\"")) webSocket.send(message("KeepAlive", JsonNull))
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                connection.socket = null
                webSocket.close(1000, null)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                connection.socket = null
            }
        }).build()
    }

    private fun message(type: String, data: JsonElement) = buildJsonObject {
        put("Data", data)
        put("MessageId", UUID.randomUUID().toString().replace("-", ""))
        put("MessageType", type)
    }.toString()

    /** Sends any message to [userId]'s TV; false when it is not connected. */
    fun send(userId: String, type: String, data: JsonElement): Boolean = open(userId)?.socket?.send(message(type, data)) == true

    fun sendRaw(userId: String, text: String): Boolean = open(userId)?.socket?.send(text) == true

    /** "Stop", "Pause", "Unpause", "PlayPause", "NextTrack", "PreviousTrack", "Rewind", "FastForward"; "Seek" with [seekTicks]. */
    fun playstate(userId: String, command: String, seekTicks: Long? = null): Boolean = send(userId, "Playstate", buildJsonObject {
        put("Command", command)
        if (seekTicks != null) put("SeekPositionTicks", seekTicks)
        put("ControllingUserId", CONTROLLER)
    })

    fun play(
        userId: String,
        ids: List<String>,
        command: String = "PlayNow",
        startTicks: Long? = null,
        startIndex: Int? = null,
        audioIndex: Int? = null,
        subtitleIndex: Int? = null,
    ): Boolean = send(userId, "Play", buildJsonObject {
        putJsonArray("ItemIds") { ids.forEach { add(JsonPrimitive(it)) } }
        put("PlayCommand", command)
        put("ControllingUserId", CONTROLLER)
        if (startTicks != null) put("StartPositionTicks", startTicks)
        if (startIndex != null) put("StartIndex", startIndex)
        if (audioIndex != null) put("AudioStreamIndex", audioIndex)
        if (subtitleIndex != null) put("SubtitleStreamIndex", subtitleIndex)
    })

    fun general(userId: String, name: String, vararg arguments: Pair<String, String>): Boolean = send(userId, "GeneralCommand", buildJsonObject {
        put("Name", name)
        put("ControllingUserId", CONTROLLER)
        putJsonObject("Arguments") { arguments.forEach { (key, value) -> put(key, value) } }
    })

    /** "Send message" of the dashboard; without a header the server puts its own in. */
    fun message(userId: String, text: String, header: String = "Message from Server", timeoutMs: Long? = 5_000): Boolean =
        general(userId, "DisplayMessage", *listOfNotNull("Header" to header, "Text" to text, timeoutMs?.let { "TimeoutMs" to it.toString() }).toTypedArray())

    private companion object {
        const val CONTROLLER = "a0000000000000000000000000000099"
    }
}
