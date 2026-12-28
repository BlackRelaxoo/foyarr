package io.github.blackrelaxoo.foyarr.core.network

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** What comes over the server's WebSocket. */
sealed interface SocketEvent {
    /** The connection is open; [send] returns false once it is closed. */
    class Open(val send: (String) -> Boolean) : SocketEvent
    class Message(val text: String) : SocketEvent
}

/**
 * Something answered, but not with a WebSocket: a proxy that wants a sign-in or does not pass
 * WebSockets on, or a server that does not take the token. Which of these it is, an ordinary
 * request tells: a proxy's refusal of the WebSocket alone must never ask the person to sign in.
 */
class SocketRefusedException(val code: Int) : IOException("The server's WebSocket was refused ($code)")

/**
 * The server's WebSocket, on the app's one client: the same cookies, addresses and certificates as
 * every other request. OkHttp runs no network interceptors for a WebSocket, so what
 * [ServerHeadersInterceptor] and [ProxyChallengeInterceptor] do for other requests happens here: the
 * Jellyfin authorization and the server's own headers are added, only for the server itself, and a
 * redirect to anywhere else is never followed.
 */
class ServerSocket(client: OkHttpClient, private val identity: ClientIdentity) {
    private val client = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        // A connection that broke without a word is noticed, and a proxy sees it is still in use.
        .pingInterval(PING_SECONDS, TimeUnit.SECONDS)
        .build()

    /**
     * Connects as [session] and stays connected while collected. The messages come in the order the
     * server sent them, and none is dropped. Ends when the server closes the connection; fails with
     * [SocketRefusedException] or another [IOException].
     */
    fun connect(session: ServerSession): Flow<SocketEvent> = callbackFlow {
        val connection = Connection()
        fun open(url: HttpUrl, hops: Int) {
            val socket = client.newWebSocket(request(session, url), object : WebSocketListener() {
                private var opened = false

                override fun onOpen(webSocket: WebSocket, response: Response) {
                    opened = true
                    connection.opened()
                    trySend(SocketEvent.Open(webSocket::send))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    trySend(SocketEvent.Message(text))
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(NORMAL, null)
                    channel.close()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val next = response?.takeUnless { opened }?.let { sameServer(session, it) }
                    when {
                        next != null && hops < MAX_HOPS && !channel.isClosedForSend -> open(next, hops + 1)
                        response != null && !opened -> channel.close(SocketRefusedException(response.code))
                        else -> channel.close(t as? IOException ?: IOException(t))
                    }
                }
            })
            connection.trying(socket, hops)
        }
        open(session.address.resolve(PATH), 0)
        awaitClose(connection::end)
    }.buffer(Channel.UNLIMITED)

    /** The WebSocket of one [connect], which changes when the server sends it on. OkHttp calls from its own threads. */
    private class Connection {
        private var socket: WebSocket? = null
        private var hop = -1
        private var open = false
        private var ended = false

        @Synchronized fun trying(next: WebSocket, hops: Int) {
            if (ended) return next.cancel()
            if (hops > hop) {
                hop = hops
                socket = next
            }
        }

        @Synchronized fun opened() {
            open = true
        }

        /** Says goodbye when it is open, so the server ends the session at once; drops it when it is not. */
        @Synchronized fun end() {
            ended = true
            if (!open || socket?.close(NORMAL, null) != true) socket?.cancel()
        }
    }

    private fun request(session: ServerSession, url: HttpUrl) = Request.Builder().url(url).apply {
        header(JellyfinAuthorization.HEADER, JellyfinAuthorization.headerValue(identity, session.accessToken))
        session.customHeaders.forEach { if (it.sendable) header(it.name, it.value) }
    }.build()

    /** Where the server itself sends the WebSocket to, such as from HTTP to HTTPS; null for anywhere else. */
    private fun sameServer(session: ServerSession, response: Response): HttpUrl? {
        if (!response.isRedirect) return null
        val to = response.header("Location")?.let(response.request.url::resolve) ?: return null
        val safe = to.isHttps || !response.request.url.isHttps
        return to.takeIf { safe && isServerHost(it, session) && ProxyChallengeDetector.detect(response) == null }
    }

    private companion object {
        const val PATH = "socket"
        const val PING_SECONDS = 30L
        const val NORMAL = 1000
        const val MAX_HOPS = 3
    }
}
