package io.github.blackrelaxoo.foyarr

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import org.robolectric.annotation.GraphicsMode
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.rail.RailEntry
import io.github.blackrelaxoo.foyarr.rail.RailHost
import io.github.blackrelaxoo.foyarr.rail.RailLayout
import io.github.blackrelaxoo.foyarr.rail.RailState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The rail slides without composing its entries again for every frame. */
@OptIn(InternalComposeTracingApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class RailSlideTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val state = RailState()

    /** How often an entry of the rail was composed, as Compose reports it to profilers. */
    private var composed = 0

    @Before
    fun count() = Composer.setTracer(object : CompositionTracer {
        override fun isTraceInProgress() = true
        override fun traceEventEnd() = Unit
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
            if (".RailRow " in info) composed++
        }
    })

    private var starting by mutableStateOf(false)

    private fun show(reduceMotion: Boolean) {
        compose.setContent {
            FoyarrTheme {
                RailHost(state, RailEntry.entries, RailEntry.HOME, available = true, reduceMotion = reduceMotion, onSelect = {}, hidden = { starting }, picture = { Box(it) }) {}
            }
        }
        compose.waitForIdle()
        assertTrue("the counter works", composed >= RailEntry.entries.size)
        compose.mainClock.autoAdvance = false
    }

    private fun width(): Dp = compose.onNode(hasTestTag("rail") or hasTestTag("rail-open")).getUnclippedBoundsInRoot().width

    /** The rail's width in each frame until it rests. */
    private fun slide(): List<Dp> = List(24) { compose.mainClock.advanceTimeByFrame(); width() }

    @Test
    fun `opening and closing moves in every frame and composes an entry only at the start and the end`() {
        show(reduceMotion = false)
        listOf(true, false).forEach { open ->
            composed = 0
            compose.runOnUiThread { if (open) state.open() else state.close() }
            val widths = slide()
            assertTrue("$widths", widths.distinct().size > 10)
            assertEquals(if (open) RailLayout.Expanded.value else RailLayout.Collapsed.value, widths.last().value, 1f)
            // Once when it opens or closes, once when the labels come or go.
            assertTrue("composed $composed times", composed <= 2 * RailEntry.entries.size)
        }
    }

    @Test
    fun `with less motion the rail has its full width at once`() {
        show(reduceMotion = true)
        compose.runOnUiThread { state.open() }
        assertEquals(1, slide().drop(2).distinct().size)
        assertEquals(RailLayout.Expanded.value, width().value, 1f)
    }

    @Test
    fun `behind the start screen the rail is ready, and showing it composes nothing`() {
        starting = true
        show(reduceMotion = false)
        assertEquals(0, champagne())
        composed = 0
        starting = false
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        assertTrue("the bar beside the active entry", champagne() > 50)
        assertEquals(0, composed)
        // The keys work meanwhile, so an opened rail shows in any case.
        starting = true
        compose.runOnUiThread { state.open() }
        slide()
        assertTrue(champagne() > 50)
    }

    private fun champagne(): Int = compose.runOnUiThread {
        val view = compose.activity.window.decorView
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(picture))
        (0 until picture.height).sumOf { y -> (0 until 12).count { x -> picture.getPixel(x, y) == FoyarrColors.Accent.toArgb() } }
    }
}
