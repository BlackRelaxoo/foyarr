package io.github.blackrelaxoo.foyarr.macrobenchmark

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest

/**
 * A made-up Jellyfin inside the benchmark's own process: 600 films and 40 series with pictures in
 * the size the app asks for. One for the whole run, always on the same port, so the app stays signed in.
 */
object DemoServer {
    private const val PORT = 18_096
    const val ADDRESS = "http://127.0.0.1:$PORT"

    private val jellyfin = FakeJellyfin().apply { generate(films = 600, series = 40) }
    private val pictures = ConcurrentHashMap<String, ByteArray>()

    private val web by lazy {
        MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = picture(request) ?: jellyfin.handle(request)
            }
            start(InetAddress.getByName("127.0.0.1"), PORT)
        }
    }

    fun start() {
        web.port
    }

    private fun picture(request: RecordedRequest): MockResponse? {
        val match = IMAGE.matchEntire(request.url.encodedPath) ?: return null
        val wide = !match.groupValues[2].startsWith("Primary")
        val width = (request.url.queryParameter("fillWidth") ?: request.url.queryParameter("maxWidth"))?.toIntOrNull()?.coerceIn(16, 1920) ?: 400
        val height = request.url.queryParameter("fillHeight")?.toIntOrNull()?.coerceIn(16, 1920) ?: if (wide) width * 9 / 16 else width * 3 / 2
        val kind = (match.groupValues[1].hashCode() and 0xffff) % 24
        val bytes = pictures.getOrPut("$kind/$width/$height") { draw(kind, width, height) }
        return MockResponse.Builder().code(200).addHeader("Content-Type", "image/jpeg").addHeader("Cache-Control", "public, max-age=31536000").body(okio.Buffer().write(bytes)).build()
    }

    /** Colours, shapes and grain, so that the JPEG is as large and as slow to decode as a real one. */
    private fun draw(kind: Int, width: Int, height: Int): ByteArray {
        val random = Random(kind.toLong())
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val hue = kind * 15f
        val colors = intArrayOf(Color.HSVToColor(floatArrayOf(hue, 0.6f, 0.9f)), Color.HSVToColor(floatArrayOf((hue + 70) % 360, 0.7f, 0.3f)))
        paint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), colors, null, Shader.TileMode.CLAMP)
        Canvas(bitmap).apply {
            drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = null
            repeat(60) {
                paint.color = Color.argb(60, random.nextInt(256), random.nextInt(256), random.nextInt(256))
                drawCircle(random.nextFloat() * width, random.nextFloat() * height, random.nextFloat() * width / 5, paint)
            }
            repeat(width * height / 60) {
                paint.color = Color.argb(50, random.nextInt(256), random.nextInt(256), random.nextInt(256))
                val x = random.nextFloat() * width
                val y = random.nextFloat() * height
                drawRect(x, y, x + 3, y + 3, paint)
            }
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray().also { bitmap.recycle() }
    }

    private val IMAGE = Regex("/(?:Items|Users)/([^/]+)/Images/(.+)")
}
