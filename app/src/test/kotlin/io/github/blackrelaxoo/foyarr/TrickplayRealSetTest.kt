package io.github.blackrelaxoo.foyarr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.blackrelaxoo.foyarr.core.player.TrickplayInfo
import io.github.blackrelaxoo.foyarr.player.TrickplayPreview
import io.github.blackrelaxoo.foyarr.player.TrickplaySheets
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The preview over the timeline with a real trickplay set (see `resources/trickplay/README.md`):
 * what is drawn is compared with pictures cut from the film itself, at positions on every sheet.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-mdpi")
class TrickplayRealSetTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val seconds = listOf(35, 125, 455, 995, 1005, 1505, 2045, 2995, 3055, 3995, 4205, 4985, 5015, 5555, 5705)
    private val stills = bitmap("stills.png").let { all -> seconds.indices.map { Bitmap.createBitmap(all, it * 64, 0, 64, 48) } }
    private val loads = mutableListOf<String>()

    @Test
    fun `every position shows its own picture of the film`() = check(count = 572, order = seconds.indices.toList())

    @Test
    fun `a set the server took over shows every picture too`() = check(count = 6, order = seconds.indices.toList())

    @Test
    fun `jumping back and forth between sheets shows the right picture`() =
        check(count = 572, order = listOf(14, 0, 9, 3, 4, 13, 1, 7, 8, 2, 12, 5, 11, 6, 10))

    @Test
    fun `sheets that arrive smaller than the server says are still cut right`() =
        check(count = 572, order = seconds.indices.toList(), scale = 0.8f)

    @Test
    fun `seeking along one sheet loads it once`() {
        check(count = 572, order = listOf(0, 1, 2, 3))
        assertEquals(listOf("0.jpg"), loads)
    }

    private fun check(count: Int, order: List<Int>, scale: Float = 1f) {
        // As the server describes the full-size set.
        val info = TrickplayInfo(width = 320, height = 240, tileWidth = 10, tileHeight = 10, count = count, intervalMs = 10_000)
        val sheets = TrickplaySheets { url ->
            loads += url
            val sheet = bitmap(url)
            Bitmap.createScaledBitmap(sheet, (sheet.width * scale).toInt(), (sheet.height * scale).toInt(), true).asImageBitmap()
        }
        var positionMs by mutableLongStateOf(0L)
        var shown by mutableStateOf(false)
        compose.setContent {
            if (shown) {
                val frame = info.frame(positionMs, 5_717_000)!!
                Box(Modifier.width(64.dp)) { TrickplayPreview("${frame.sheet}.jpg", frame, sheets) }
            }
        }
        val found = order.map { index ->
            positionMs = seconds[index] * 1000L
            shown = true
            compose.waitForIdle()
            val drawn = compose.onNodeWithTag("trickplay-frame").captureToImage().asAndroidBitmap()
            seconds[stills.indices.minBy { difference(drawn, stills[it]) }]
        }
        assertEquals(order.map { seconds[it] }, found)
    }

    /** Leaves out the rounded corners. */
    private fun difference(a: Bitmap, b: Bitmap): Int {
        var sum = 0
        for (y in 6 until 42) for (x in 6 until 58) {
            val p = a.getPixel(x, y)
            val q = b.getPixel(x, y)
            sum += abs(Color.red(p) - Color.red(q)) + abs(Color.green(p) - Color.green(q)) + abs(Color.blue(p) - Color.blue(q))
        }
        return sum
    }

    private fun bitmap(name: String): Bitmap =
        javaClass.getResourceAsStream("/trickplay/$name")!!.use { BitmapFactory.decodeStream(it) }
}
