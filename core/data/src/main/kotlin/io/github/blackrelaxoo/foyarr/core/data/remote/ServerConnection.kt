package io.github.blackrelaxoo.foyarr.core.data.remote

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.proxyChallenge
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.network.ServerSocket
import io.github.blackrelaxoo.foyarr.core.network.SocketEvent
import io.github.blackrelaxoo.foyarr.core.network.SocketRefusedException
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Keeps the server's WebSocket open: connects again after a break, more slowly each time, and at
 * once when the server answers again ([serverBack]) or after [retryNow].
 */
class ServerConnection(
    private val socket: ServerSocket,
    private val serverBack: StateFlow<Int>,
    private val firstWaitMs: Long = 1_000,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val mutableConnected = MutableStateFlow(false)

    /** Connected, and the server knows what this TV can do. */
    val connected: StateFlow<Boolean> = mutableConnected.asStateFlow()

    private val asked = MutableStateFlow(0)

    /** Something changed that may help, such as a new sign-in at the proxy: no more waiting. */
    fun retryNow() {
        asked.value++
    }

    /**
     * Stays connected as [session] until cancelled. [register] tells the server what this TV can
     * do; it runs after every connect, and once more after a refusal, because an ordinary request
     * tells an expired proxy session from a proxy that only does not pass WebSockets on. [onMessage]
     * gets the messages one by one, in the server's order.
     */
    suspend fun keep(session: ServerSession, register: suspend () -> Unit, onMessage: suspend (ServerMessage) -> Unit) {
        var failures = 0
        while (true) {
            val startedAt = clock()
            val before = serverBack.value to asked.value
            val refused = try {
                run(session, register, onMessage)
                AppLog.i(TAG, "The server closed the connection")
                false
            } catch (e: CancellationException) {
                throw e
            } catch (e: SocketRefusedException) {
                AppLog.w(TAG, "WebSocket refused (${e.code})")
                ordinaryRequest(register)
                true
            } catch (e: Exception) {
                AppLog.w(TAG, "Connection lost: ${e::class.simpleName}")
                e.proxyChallenge()
            } finally {
                mutableConnected.value = false
            }
            failures = if (clock() - startedAt > STEADY_MS) 1 else failures + 1
            val wait = if (refused) REFUSED_WAIT_MS else (firstWaitMs shl (failures - 1).coerceAtMost(MAX_DOUBLINGS)).coerceAtMost(MAX_WAIT_MS)
            withTimeoutOrNull(wait) { combine(serverBack, asked) { back, now -> back to now }.first { it != before } }
        }
    }

    private suspend fun run(session: ServerSession, register: suspend () -> Unit, onMessage: suspend (ServerMessage) -> Unit) = coroutineScope {
        var send: (String) -> Boolean = { false }
        var alive: Job? = null
        val greeted = CompletableDeferred<Unit>()
        socket.connect(session).collect { event ->
            when (event) {
                is SocketEvent.Open -> {
                    send = event.send
                    launch {
                        // The server knows this connection from its first word on. Whatever is asked before that,
                        // such as the way back into a group, could be answered to nobody.
                        withTimeoutOrNull(GREETING_MS) { greeted.await() }
                        register()
                        mutableConnected.value = true
                        AppLog.i(TAG, "Connected")
                    }
                }
                is SocketEvent.Message -> {
                    greeted.complete(Unit)
                    val message = ServerMessage.parse(event.text) ?: return@collect
                    if (message.type == ServerMessage.FORCE_KEEP_ALIVE) {
                        // The server gives up on a connection it heard nothing from for this many seconds.
                        val seconds = (message.data as? JsonPrimitive)?.longOrNull?.coerceIn(2, 3_600) ?: DEFAULT_KEEP_ALIVE_SECONDS
                        alive?.cancel()
                        alive = launch {
                            while (send(ServerMessage.KEEP_ALIVE)) delay(seconds * 1_000 / 2)
                        }
                    } else {
                        onMessage(message)
                    }
                }
            }
        }
        // The server closed it; what still runs in here would keep this from ending.
        coroutineContext[Job]?.children?.forEach { it.cancel() }
    }

    private suspend fun ordinaryRequest(register: suspend () -> Unit) {
        try {
            register()
            AppLog.i(TAG, "The server answers, but no WebSocket comes through; is it allowed in the proxy?")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // An expired proxy session: the app asks to sign in once more by itself.
            AppLog.w(TAG, "The server does not answer either: ${e::class.simpleName}")
        }
    }

    private companion object {
        const val TAG = "Connection"
        const val MAX_WAIT_MS = 60_000L
        const val MAX_DOUBLINGS = 6

        /** A proxy without WebSockets does not learn them within a minute. */
        const val REFUSED_WAIT_MS = 5 * 60_000L

        /** A connection that held this long worked; the next break starts with a short wait again. */
        const val STEADY_MS = 60_000L
        const val DEFAULT_KEEP_ALIVE_SECONDS = 60L

        /** For a server that says nothing at first. */
        const val GREETING_MS = 3_000L
    }
}
