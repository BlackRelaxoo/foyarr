package io.github.blackrelaxoo.foyarr

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.home.HomeRow
import io.github.blackrelaxoo.foyarr.core.data.home.HomeCache
import io.github.blackrelaxoo.foyarr.common.TRACK
import io.github.blackrelaxoo.foyarr.common.color
import io.github.blackrelaxoo.foyarr.core.data.settings.Accent
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.designsystem.LoadingLine
import io.github.blackrelaxoo.foyarr.core.designsystem.LoadingState
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalLoading
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalReduceMotion
import io.github.blackrelaxoo.foyarr.core.designsystem.Wordmark
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** White is where the focus is; champagne is what is active or how far along something is. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class AccentTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun picture(): Bitmap = compose.runOnUiThread {
        val view = compose.activity.window.decorView
        Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }

    private fun Bitmap.count(color: Color): Int {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels.count { it == color.toArgb() }
    }

    private fun contrast(a: Color, b: Color): Float = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

    private fun shot(name: String) {
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun exists(tag: String) = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag), true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `contrast - readable on black and dark posters, and a bar stands out on any poster`() {
        Accent.entries.map { it.color() }.forEach { accent ->
            listOf(Color.Black, Color(0xFF1C1C1C), Color(0xFF101850), Color(0xFF2A0A0A)).forEach { dark ->
                assertTrue("$accent on $dark: ${contrast(accent, dark)}", contrast(accent, dark) >= 4.5f)
            }
            assertTrue(contrast(accent, FoyarrColors.OnAccent) >= 4.5f)
            // The rest of a progress bar, on the brightest poster there can be.
            assertTrue("$accent on a white poster: ${contrast(accent, TRACK.compositeOver(Color.White))}", contrast(accent, TRACK.compositeOver(Color.White)) >= 3f)
        }
        assertEquals(Color(0xFFD6B98A), Accent.CHAMPAGNE.color())
    }

    @Test
    fun `the focus frame stays white with any accent`() {
        compose.setContent {
            val mode = LocalInputModeManager.current
            remember { mode.requestInputMode(InputMode.Keyboard) }
            val focus = remember { FocusRequester() }
            CompositionLocalProvider(LocalAccent provides Accent.GREEN.color()) {
                FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
                    Box(Modifier.padding(100.dp).size(80.dp).focusRequester(focus).focusFrame().remoteClickable {})
                }
            }
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
        compose.waitForIdle()
        assertTrue(exists("focus-frame"))
        val picture = picture()
        assertTrue(picture.count(FoyarrColors.FocusFrame) > 500)
        assertEquals(0, picture.count(Accent.GREEN.color()))
    }

    private fun wordmark(reduceMotion: Boolean): List<Int> {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
                Box(Modifier.fillMaxSize().background(FoyarrColors.Background), contentAlignment = Alignment.Center) { Wordmark(56.dp, waiting = true) }
            }
        }
        return (1..8).map {
            compose.mainClock.advanceTimeBy(350)
            picture().count(FoyarrColors.Accent)
        }
    }

    @Test
    fun `on a long wait the rr of the wordmark brightens slowly, a short start costs no drawing`() {
        val lit = wordmark(reduceMotion = false)
        assertEquals("lit and still at first", 1, lit.take(3).toSet().size)
        assertTrue(lit.first() > 300)
        assertTrue("then it moves", lit.drop(3).any { it != lit.first() })
        assertTrue(picture().count(FoyarrColors.LogoLight) > 500)
    }

    @Test
    fun `with less motion the rr stays lit`() {
        val lit = wordmark(reduceMotion = true).toSet()
        assertEquals(1, lit.size)
        assertTrue(lit.single() > 300)
    }

    @Test
    fun `the loading line comes when a wait is noticeable, and goes with it`() {
        var waiting by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val state = remember { LoadingState() }
            CompositionLocalProvider(LocalLoading provides state) {
                Box(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
                    Loading(waiting)
                    LoadingLine(state)
                }
            }
        }
        compose.mainClock.advanceTimeBy(200)
        assertFalse(exists("loading-line"))
        compose.mainClock.advanceTimeBy(900)
        assertTrue(exists("loading-line"))
        val picture = picture()
        assertTrue((0 until picture.width).any { picture.getPixel(it, 1) == FoyarrColors.Accent.toArgb() })
        assertEquals(Color.Black.toArgb(), picture.getPixel(picture.width / 2, 8))
        waiting = false
        compose.mainClock.advanceTimeBy(100)
        assertFalse(exists("loading-line"))
    }

    @Test
    fun `start straight into a profile - the wordmark until there are rows, and the rail works meanwhile`() {
        val server = CountDownLatch(1)
        AppOnFakeServer(compose).use { app ->
            app.jellyfin.generate(films = 30, series = 5)
            app.fault = { server.await(20, TimeUnit.SECONDS); null }
            app.addProfile("demo")
            app.show()
            app.waitFor("start-screen")
            compose.onNodeWithTag("start-screen").assertIsDisplayed()
            assertEquals("the closed rail is hidden", 0, railMark())
            assertTrue(picture().count(FoyarrColors.LogoLight) > 500)
            shot("130-start-screen-en")
            app.press(Key.DirectionLeft)
            app.waitFor("rail-open")
            app.press(Key.DirectionRight)
            server.countDown()
            app.waitGone("start-screen")
            app.waitFor("row-title")
            // The rail says where the person is: a champagne bar at its left edge.
            assertTrue(railMark() in 20..60)
            assertNotEquals(0, picture().count(Color.White))
        }
    }

    @Test
    fun `with rows from the last time the home screen shows at once, without the start screen`() {
        AppOnFakeServer(compose).use { app ->
            val profile = app.addProfile("demo")
            val films = (1..6).map { MediaItem("film-$it", "Film $it", ItemKind.MOVIE) }
            app.container.homeCache.save(profile.id, HomeCache.Snapshot("2026-12-24", listOf(HomeRow(RowSpec.RecentFilms, films))))
            val server = CountDownLatch(1)
            app.fault = { server.await(20, TimeUnit.SECONDS); null }
            compose.mainClock.autoAdvance = false
            app.show()
            repeat(200) {
                assertFalse(exists("start-screen"))
                if (exists("tile-Film 1")) return@repeat
                compose.mainClock.advanceTimeByFrame()
                Thread.sleep(5)
            }
            assertTrue("the server has not answered yet", exists("tile-Film 1"))
            compose.mainClock.autoAdvance = true
            server.countDown()
        }
    }

    @Test
    fun `a page that waits for the server shows the line at the top edge, over grey placeholders`() {
        val server = CountDownLatch(1)
        AppOnFakeServer(compose).use { app ->
            app.addProfile("demo")
            app.show()
            app.waitFor("row-title")
            app.fault = { server.await(20, TimeUnit.SECONDS); null }
            app.press(Key.DirectionLeft)
            app.press(Key.DirectionDown)
            // By hand from here, so that the line is on its way in the picture.
            compose.mainClock.autoAdvance = false
            app.press(Key.DirectionCenter)
            repeat(40) { if (!exists("loading-line")) compose.mainClock.advanceTimeBy(50) }
            compose.mainClock.advanceTimeBy(700)
            shot("131-loading-line-en")
            compose.mainClock.autoAdvance = true
            assertTrue(exists("loading-line") && exists("tile-placeholder"))
            server.countDown()
            app.waitGone("loading-line")
        }
    }

    private fun railMark(): Int = picture().let { picture -> (0 until picture.height).count { picture.getPixel(2, it) == FoyarrColors.Accent.toArgb() } }
}
