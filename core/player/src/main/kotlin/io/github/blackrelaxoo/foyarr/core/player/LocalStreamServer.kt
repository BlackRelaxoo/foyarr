package io.github.blackrelaxoo.foyarr.core.player

import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.SecureRandom
import java.util.Collections
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Hands a stream to another app (an external player) without handing over the sign-in. Another
 * app has no proxy session (Cloudflare Access, Pangolin) and must never get Foyarr's cookies or
 * token, so it gets `http://127.0.0.1:<random port>/<random path>/...` instead: this server takes
 * the request, fetches it through the app's one [OkHttpClient] (which adds the session), and
 * passes the answer on, ranges included, so the player can seek.
 *
 * Only the device itself can connect (bound to the loopback address, and checked per
 * connection); only the random path is answered; and it lives only while the other app plays:
 * [stop] closes it and every open connection. HLS works too: relative playlist and segment paths
 * resolve against [upstream] under the same random path.
 */
class LocalStreamServer(
    private val httpClient: OkHttpClient,
    private val upstream: HttpUrl,
    random: SecureRandom = SecureRandom(),
) {
    private val token = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
    private val socket = ServerSocket(0, BACKLOG, InetAddress.getLoopbackAddress())
    private val workers: ExecutorService = Executors.newCachedThreadPool { runnable -> Thread(runnable, "local-stream").apply { isDaemon = true } }
    private val open = Collections.synchronizedSet(mutableSetOf<Socket>())
    private val calls = Collections.synchronizedSet(mutableSetOf<Call>())

    private val folder = upstream.encodedPath.substringBeforeLast('/') + "/"

    @Volatile
    private var stopped = false

    /** What the other app gets: the stream's last path part and query under the random path. */
    val url: String = "http://127.0.0.1:${socket.localPort}/$token/" + upstream.pathSegments.last() + (upstream.encodedQuery?.let { "?$it" } ?: "")

    val port: Int get() = socket.localPort

    init {
        workers.execute(::acceptLoop)
    }

    /** Closes the address and every connection; the other app's requests fail from now on. */
    fun stop() {
        if (stopped) return
        stopped = true
        runCatching { socket.close() }
        synchronized(calls) { calls.forEach { it.cancel() } }
        synchronized(open) { open.forEach { runCatching { it.close() } } }
        workers.shutdownNow()
    }

    private fun acceptLoop() {
        while (!stopped) {
            val client = try {
                socket.accept()
            } catch (_: IOException) {
                break
            }
            open += client
            // Closing the address takes a moment in which one more connection can come in. [stop] sets
            // its mark before it closes what is open, so that connection ends here or there.
            if (stopped || !client.inetAddress.isLoopbackAddress) {
                runCatching { client.close() }
                open -= client
                continue
            }
            try {
                workers.execute { serve(client) }
            } catch (_: Exception) {
                runCatching { client.close() }
            }
        }
    }

    private fun serve(client: Socket) {
        try {
            client.use { connection ->
                val input = BufferedInputStream(connection.getInputStream())
                val output = connection.getOutputStream()
                val head = readHead(input) ?: return
                val (method, target) = head.first.split(' ').let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
                val relative = target.removePrefix("/$token/").takeIf { target.startsWith("/$token/") && it.isNotEmpty() }
                when {
                    method != "GET" && method != "HEAD" -> answer(output, 405, "Method Not Allowed")
                    relative == null -> answer(output, 404, "Not Found")
                    else -> forward(output, method, relative, head.second)
                }
            }
        } catch (_: IOException) {
            // The player closed the connection, or [stop] did.
        } catch (e: Exception) {
            // Any app on the TV can connect: whatever it sends must not close this one.
            AppLog.w(TAG, "Request not served: ${e::class.simpleName}")
        } finally {
            open -= client
        }
    }

    private fun forward(output: OutputStream, method: String, relative: String, headers: Map<String, String>) {
        // Resolved against the stream's own address and kept inside its folder: the other app can
        // reach this stream (and its HLS parts), never the rest of the server with Foyarr's sign-in.
        val target = upstream.resolve(relative)
        if (target == null || target.host != upstream.host || target.port != upstream.port || target.scheme != upstream.scheme || !target.encodedPath.startsWith(folder)) {
            answer(output, 404, "Not Found")
            return
        }
        val request = try {
            Request.Builder().url(target).method(method, null).apply {
                headers["range"]?.let { header("Range", it) }
                headers["if-range"]?.let { header("If-Range", it) }
            }.build()
        } catch (_: IllegalArgumentException) {
            answer(output, 400, "Bad Request")
            return
        }
        val call = httpClient.newCall(request)
        calls += call
        if (stopped) call.cancel()
        try {
            call.execute().use { response ->
                val status = response.code.takeIf { it == 200 || it == 206 || it == 416 } ?: run {
                    answer(output, 502, "Bad Gateway")
                    return
                }
                val lines = buildList {
                    add("HTTP/1.1 $status ${if (status == 206) "Partial Content" else if (status == 416) "Range Not Satisfiable" else "OK"}")
                    for (name in PASSED_HEADERS) response.header(name)?.let { add("$name: $it") }
                    add("Connection: close")
                }
                output.write((lines.joinToString("\r\n") + "\r\n\r\n").toByteArray(Charsets.ISO_8859_1))
                if (method == "GET") response.body.byteStream().copyTo(output, BUFFER)
                output.flush()
            }
        } catch (e: IOException) {
            if (!stopped) AppLog.i(TAG, "Relay stopped: ${e::class.simpleName}")
            if (e !is SocketException) runCatching { answer(output, 502, "Bad Gateway") }
        } finally {
            calls -= call
        }
    }

    /** The request line and its headers (names in lower case); null for nothing usable. */
    private fun readHead(input: InputStream): Pair<String, Map<String, String>>? {
        val lines = mutableListOf<String>()
        val line = StringBuilder()
        var total = 0
        while (true) {
            val byte = input.read()
            if (byte < 0 || ++total > MAX_HEAD) return null
            when (byte) {
                '\r'.code -> Unit
                '\n'.code -> {
                    if (line.isEmpty()) break
                    lines += line.toString()
                    line.clear()
                }
                else -> line.append(byte.toChar())
            }
        }
        val first = lines.firstOrNull() ?: return null
        val headers = lines.drop(1).mapNotNull { header ->
            val colon = header.indexOf(':')
            if (colon <= 0) null else header.substring(0, colon).trim().lowercase() to header.substring(colon + 1).trim()
        }.toMap()
        return first to headers
    }

    private fun answer(output: OutputStream, code: Int, message: String) {
        output.write("HTTP/1.1 $code $message\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
        output.flush()
    }

    companion object {
        private const val TAG = "LocalStream"
        private const val BACKLOG = 8
        private const val MAX_HEAD = 16 * 1024
        private const val BUFFER = 64 * 1024
        private val PASSED_HEADERS = listOf("Content-Type", "Content-Length", "Content-Range", "Accept-Ranges", "Last-Modified", "ETag")
    }
}
