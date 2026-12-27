package io.github.blackrelaxoo.foyarr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The icon and the banner as launchers get them (tools/logo/make-logo.py draws them). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "television-xhdpi", application = android.app.Application::class)
class LogoTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun draw(drawable: Drawable, width: Int, height: Int = width): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    private fun Bitmap.pixels(): Sequence<Triple<Int, Int, Int>> = sequence {
        for (y in 0 until height) for (x in 0 until width) yield(Triple(x, y, getPixel(x, y)))
    }

    @Test
    fun `the icon is adaptive - letters inside the safe zone, black behind them, one layer for themed icons`() {
        listOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round).forEach { id ->
            val icon = context.getDrawable(id) as AdaptiveIconDrawable
            assertTrue(draw(icon.background, 108).pixels().all { it.third == Color.BLACK })
            listOf(icon.foreground, icon.monochrome!!).forEach { layer ->
                val letters = draw(layer, 432).pixels().filter { Color.alpha(it.third) > 8 }.toList()
                assertTrue(letters.isNotEmpty())
                // 66 of 108 dp, whatever shape the launcher cuts out.
                val farthest = letters.maxOf { hypot(it.first - 215.5, it.second - 215.5) } / 4
                assertTrue("$farthest dp from the middle", farthest <= 33)
                // In the middle, so no side has a gap.
                assertEquals(431.0, (letters.minOf { it.first } + letters.maxOf { it.first }).toDouble(), 3.0)
                assertEquals(431.0, (letters.minOf { it.second } + letters.maxOf { it.second }).toDouble(), 3.0)
            }
            val colours = draw(icon.foreground, 432).pixels().map { it.third }.toSet()
            assertTrue(Color.parseColor("#F4ECDF") in colours && Color.parseColor("#D6B98A") in colours)
        }
    }

    @Test
    @Config(sdk = [25])
    fun `Android 7 gets pictures, square and round`() {
        listOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round).forEach { id ->
            val picture = draw(context.getDrawable(id)!!, 96)
            assertEquals(Color.BLACK, picture.getPixel(48, 4))
            assertEquals(if (id == R.mipmap.ic_launcher) Color.BLACK else Color.TRANSPARENT, picture.getPixel(0, 0))
        }
    }

    @Test
    fun `the banner is 320 x 180 pixels on a TV and black to its edges`() {
        val banner = context.getDrawable(R.drawable.banner)!!
        assertEquals(320 to 180, banner.intrinsicWidth to banner.intrinsicHeight)
        val picture = draw(banner, 320, 180)
        assertTrue(picture.pixels().filter { (x, y) -> x < 40 || x >= 280 || y < 30 || y >= 150 }.all { it.third == Color.BLACK })
        assertNotNull(context.packageManager.getApplicationInfo(context.packageName, 0).banner.takeIf { it == R.drawable.banner })
    }

    private fun startTheme(): android.content.res.Resources.Theme {
        val activity = context.packageManager.getActivityInfo(android.content.ComponentName(context, MainActivity::class.java), 0)
        return context.resources.newTheme().apply { applyStyle(activity.themeResource, true) }
    }

    private fun android.content.res.Resources.Theme.resource(attribute: Int): Int =
        android.util.TypedValue().also { assertTrue(resolveAttribute(attribute, it, true)) }.resourceId

    @Test
    @Config(sdk = [30])
    fun `up to Android 11 the window shows the wordmark in the middle until the app draws`() {
        assertEquals(R.drawable.start_window, startTheme().resource(android.R.attr.windowBackground))
        val picture = draw(context.getDrawable(R.drawable.start_window)!!, 1920, 1080)
        val letters = picture.pixels().filter { it.third != Color.BLACK }.toList()
        assertTrue(letters.any { it.third == Color.parseColor("#D6B98A") } && letters.any { it.third == Color.parseColor("#F4ECDF") })
        assertEquals(1919.0, (letters.minOf { it.first } + letters.maxOf { it.first }).toDouble(), 4.0)
        // As high as the app draws it afterwards, so it does not jump.
        assertEquals(112.0, (letters.maxOf { it.second } - letters.minOf { it.second } + 1).toDouble(), 3.0)
    }

    @Test
    fun `from Android 12 the system's splash shows the icon on black`() {
        val theme = startTheme()
        assertEquals(R.drawable.ic_launcher_foreground, theme.resource(android.R.attr.windowSplashScreenAnimatedIcon))
        assertEquals(Color.BLACK, context.getColor(theme.resource(android.R.attr.windowSplashScreenBackground)))
    }
}
