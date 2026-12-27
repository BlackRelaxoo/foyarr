package io.github.blackrelaxoo.foyarr.core.auth.pairing

import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

data class HttpRequest(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray)

class HttpResponse(val status: Int, val contentType: String, val body: ByteArray, val extraHeaders: Map<String, String> = emptyMap()) {
    companion object {
        fun json(status: Int, text: String) = HttpResponse(status, "application/json; charset=utf-8", text.toByteArray())
        fun text(status: Int, text: String) = HttpResponse(status, "text/plain; charset=utf-8", text.toByteArray())
    }
}

fun interface HttpHandler {
    fun handle(request: HttpRequest): HttpResponse
}

/**
 * A deliberately small HTTP/1.1 server for the phone page. It runs only while a sign-in screen is
 * open, listens on the TV's LAN address on port 8099 or the next free one, answers one request
 * per connection and rejects anything not addressed to its own IP (no DNS rebinding). Each
 * connection has [requestMs] in all, a device a few connections at a time, and all devices together
 * a few more, so nobody on the network can keep the page from others or the TV busy.
 */
class PairingHttpServer(
    private val address: InetAddress,
    private val handler: HttpHandler,
    private val firstPort: Int = DEFAULT_PORT,
    private val portCount: Int = 20,
    private val requestMs: Long = REQUEST_MS,
) {
    private var socket: ServerSocket? = null
    private var executor: ExecutorService? = null

    /** Open connections and when each has to be over (System.nanoTime). */
    private val open = ConcurrentHashMap<Socket, Long>()

    val port: Int get() = socket?.localPort ?: -1

    /** Starts listening and returns the port. */
    @Synchronized
    fun start(): Int {
        socket?.let { return it.localPort }
        val server = bindFirstFree()
        socket = server
        // A thread for each open connection: one that sends nothing keeps nobody else waiting.
        val pool = ThreadPoolExecutor(0, MAX_OPEN, 5, TimeUnit.SECONDS, SynchronousQueue())
        executor = pool
        Thread({ acceptLoop(server, pool) }, "pairing-http").apply { isDaemon = true }.start()
        AppLog.i(TAG, "Phone page server started on port ${server.localPort}")
        return server.localPort
    }

    @Synchronized
    fun stop() {
        try {
            socket?.close()
        } catch (_: IOException) {
        }
        // Answers on their way still arrive; the accepting thread closes what is left after a moment.
        executor?.shutdown()
        socket = null
        executor = null
        AppLog.i(TAG, "Phone page server stopped")
    }

    private fun bindFirstFree(): ServerSocket {
        var last: IOException? = null
        for (port in firstPort until firstPort + portCount) {
            try {
                return ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(address, port), 16)
                }
            } catch (e: BindException) {
                last = e
            }
        }
        throw last ?: IOException("No free port")
    }

    private fun acceptLoop(server: ServerSocket, pool: ExecutorService) {
        try {
            server.soTimeout = CHECK_MS
            while (!server.isClosed) accept(server, pool)
        } catch (_: SocketException) {
            // Closed by stop().
        }
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(LAST_ANSWERS_MS)
        while (open.isNotEmpty() && System.nanoTime() < end) Thread.sleep(50)
        open.keys.forEach(::close)
        pool.shutdownNow()
    }

    private fun accept(server: ServerSocket, pool: ExecutorService) {
        val client = try {
            server.accept()
        } catch (_: SocketTimeoutException) {
            null
        } catch (e: SocketException) {
            if (server.isClosed) throw e
            failed(e)
        } catch (e: IOException) {
            failed(e)
        }
        // Closing a connection ends whatever its thread waits for, reading or writing.
        val now = System.nanoTime()
        open.forEach { (socket, end) -> if (now - end > 0) close(socket) }
        if (client == null) return
        if (open.size >= MAX_OPEN || open.keys.count { it.inetAddress == client.inetAddress } >= MAX_PER_DEVICE) return close(client)
        open[client] = now + TimeUnit.MILLISECONDS.toNanos(requestMs)
        try {
            pool.execute { serve(client, server.localPort) }
        } catch (_: RejectedExecutionException) {
            close(client)
        }
    }

    private fun failed(e: IOException): Socket? {
        AppLog.w(TAG, "Accept failed", e)
        Thread.sleep(PAUSE_AFTER_ERROR_MS)
        return null
    }

    private fun close(client: Socket) {
        open -= client
        try {
            client.close()
        } catch (_: IOException) {
        }
    }

    private fun serve(client: Socket, port: Int) {
        try {
            answer(client, port)
        } catch (e: Throwable) {
            AppLog.e(TAG, "Request failed", e)
        } finally {
            close(client)
        }
    }

    private fun answer(socket: Socket, port: Int) {
        val response = try {
            val request = read(BufferedInputStream(socket.getInputStream()))
            when {
                request == null -> HttpResponse.text(400, "Bad request")
                !hostAllowed(request.headers["host"], port) -> HttpResponse.text(421, "Wrong host")
                else -> handler.handle(request)
            }
        } catch (_: TooLarge) {
            HttpResponse.text(413, "Too large")
        } catch (_: IOException) {
            return
        } catch (e: Exception) {
            AppLog.e(TAG, "Request failed", e)
            HttpResponse.text(500, "Error")
        }
        try {
            write(socket.getOutputStream(), response)
        } catch (_: IOException) {
        }
    }

    private fun hostAllowed(host: String?, port: Int): Boolean {
        if (host == null) return false
        val expected = address.hostAddress
        return host == "$expected:$port" || (port == 80 && host == expected)
    }

    private class TooLarge : IOException()

    private fun read(input: InputStream): HttpRequest? {
        val requestLine = readLine(input) ?: return null
        val parts = requestLine.split(' ')
        if (parts.size != 3 || !parts[2].startsWith("HTTP/1.")) return null
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLine(input) ?: return null
            if (line.isEmpty()) break
            val index = line.indexOf(':')
            if (index <= 0) return null
            headers[line.substring(0, index).trim().lowercase()] = line.substring(index + 1).trim()
            if (headers.size > MAX_HEADERS) throw TooLarge()
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length < 0 || length > MAX_BODY) throw TooLarge()
        if (headers["transfer-encoding"] != null) return null
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) return null
            read += n
        }
        val path = parts[1].substringBefore('?').substringBefore('#')
        return HttpRequest(parts[0], path, headers, body)
    }

    private fun readLine(input: InputStream): String? {
        val bytes = java.io.ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (bytes.size() == 0) null else bytes.toString("UTF-8")
            if (b == '\n'.code) break
            if (b != '\r'.code) bytes.write(b)
            if (bytes.size() > MAX_LINE) throw TooLarge()
        }
        return bytes.toString("UTF-8")
    }

    private fun write(output: OutputStream, response: HttpResponse) {
        val headers = buildString {
            append("HTTP/1.1 ${response.status} ${reason(response.status)}\r\n")
            append("Content-Type: ${response.contentType}\r\n")
            append("Content-Length: ${response.body.size}\r\n")
            append("Connection: close\r\n")
            SECURITY_HEADERS.forEach { (name, value) -> append("$name: $value\r\n") }
            response.extraHeaders.forEach { (name, value) -> append("$name: $value\r\n") }
            append("\r\n")
        }
        output.write(headers.toByteArray())
        output.write(response.body)
        output.flush()
    }

    private fun reason(status: Int) = when (status) {
        200 -> "OK"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 403 -> "Forbidden"; 404 -> "Not Found"
        405 -> "Method Not Allowed"; 409 -> "Conflict"; 410 -> "Gone"; 413 -> "Payload Too Large"
        421 -> "Misdirected Request"; else -> "Status"
    }

    companion object {
        const val DEFAULT_PORT = 8099
        private const val TAG = "PhonePage"
        private const val REQUEST_MS = 15_000L
        private const val CHECK_MS = 1_000
        private const val LAST_ANSWERS_MS = 2_000L
        private const val PAUSE_AFTER_ERROR_MS = 200L

        /** Browsers open up to six connections at a time. */
        private const val MAX_PER_DEVICE = 8
        private const val MAX_OPEN = 24
        private const val MAX_LINE = 8 * 1024
        private const val MAX_HEADERS = 50
        private const val MAX_BODY = 64 * 1024

        val SECURITY_HEADERS = mapOf(
            "Cache-Control" to "no-store",
            "X-Content-Type-Options" to "nosniff",
            "Referrer-Policy" to "no-referrer",
            "X-Frame-Options" to "DENY",
            "Content-Security-Policy" to "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data:; " +
                "connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
        )
    }
}
