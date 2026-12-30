package io.github.blackrelaxoo.foyarr

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.common.FilmColourKey
import io.github.blackrelaxoo.foyarr.common.FilmColours
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.settings.Accent
import io.github.blackrelaxoo.foyarr.core.data.settings.BackdropStyle
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.common.color
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The colour from the film (milestone 6, phase C). On the JVM, not on a TV; says nothing about its speed there. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class FilmColourTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val jellyfin = FakeJellyfin()
    private val fake = AppOnFakeServer(compose, jellyfin)
    private lateinit var profile: Profile
    private val asked = CopyOnWriteArrayList<String>()

    private val red = android.graphics.Color.rgb(180, 30, 25)
    private val blue = android.graphics.Color.rgb(40, 90, 200)
    private val grey = android.graphics.Color.rgb(140, 140, 140)
    private val names = listOf("Rot", "Blau", "Grau", "Bildlos")

    @Before
    fun library() {
        jellyfin.items.clear()
        names.forEachIndexed { index, name ->
            jellyfin.items += FakeJellyfin.Item(
                "c${index}000000000000000000000000000000", name, year = 2020 + index, genres = listOf("Drama"), libraryId = FakeJellyfin.FILMS_LIBRARY,
                images = if (name == "Bildlos") setOf("Primary") else setOf("Primary", "Backdrop"),
            )
        }
        val pictures = listOf(red, blue, grey, grey).map { color -> png(1280, 720, color) }
        jellyfin.pictures = { id -> pictures[id[1] - '0'] }
        fake.fault = { request ->
            if ("/Images/" in request.url.encodedPath) asked += request.url.toString()
            null
        }
        profile = fake.addProfile("demo", name = "Sam")
        compose.mainClock.autoAdvance = false
    }

    @After fun close() = fake.close()

    private fun png(width: Int, height: Int, color: Int) = ByteArrayOutputStream().also {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    private fun until(what: String, condition: () -> Boolean) {
        repeat(800) {
            if (condition()) return
            step()
        }
        error("never: $what")
    }

    private fun step(ms: Long = 20) {
        compose.mainClock.advanceTimeBy(ms)
        Thread.sleep(4)
    }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), true).fetchSemanticsNodes().isNotEmpty()
    private fun colour(): Color? = compose.onAllNodes(hasTestTag("film-colour"), true).fetchSemanticsNodes().lastOrNull()?.config?.get(FilmColourKey)
    private fun press(key: Key) = compose.onRoot().performKeyInput { pressKey(key) }

    /** A place at the bottom right, below the rows, where only the background is. */
    private fun ground(): Color = compose.onRoot().captureToImage().asAndroidBitmap().let { Color(it.getPixel(it.width - 40, it.height - 8)) }

    private fun home() {
        fake.show()
        until("home") { has("home") && has("tile-Rot") }
    }

    private fun contrast(a: Color, b: Color): Float = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

    @Test
    fun `every tint stays near black, and all text on it above 4,5 to 1`() {
        val tints = buildList {
            for (hue in 0 until 360 step 5) for (saturation in listOf(0.1f, 0.4f, 1f)) for (value in listOf(0.15f, 0.6f, 1f)) {
                add(FilmColours.tint(IntArray(64) { android.graphics.Color.HSVToColor(floatArrayOf(hue.toFloat(), saturation, value)) }))
            }
        }
        assertTrue(tints.count { it != Color.Black } > tints.size / 2)
        val text = listOf(FoyarrColors.Text, FoyarrColors.TextSecondary, FoyarrColors.TextMuted) + Accent.entries.map { it.color() }
        tints.toSet().forEach { tint ->
            assertTrue("$tint", maxOf(tint.red, tint.green, tint.blue) <= FilmColours.BRIGHTEST + 0.003f)
            text.forEach { assertTrue("$it on $tint: ${contrast(it, tint)}", contrast(it, tint) >= 4.5f) }
        }
    }

    @Test
    fun `the main colour is the one that covers most, not the brightest dot, and grey stays black`() {
        fun picture(vararg parts: Pair<Int, Int>) = parts.flatMap { (color, count) -> List(count) { color } }.toIntArray()
        FilmColours.tint(picture(blue to 700, red to 200, android.graphics.Color.WHITE to 400)).let { assertTrue("$it", it.blue > it.red * 1.5f) }
        FilmColours.tint(picture(red to 900, blue to 60)).let { assertTrue("$it", it.red > it.blue * 1.5f) }
        assertEquals(Color.Black, FilmColours.tint(picture(grey to 900, android.graphics.Color.WHITE to 100)))
        assertEquals("a black and white film with a red coat", Color.Black, FilmColours.tint(picture(grey to 990, red to 10)))
        assertEquals(Color.Black, FilmColours.tint(IntArray(0)))
        // Red lies on both ends of the colour circle.
        FilmColours.tint(picture(android.graphics.Color.rgb(200, 20, 30) to 300, android.graphics.Color.rgb(200, 30, 20) to 300, blue to 400)).let { assertTrue("$it", it.red > it.blue) }
    }

    @Test
    fun `home - the colour follows the resting focus, softly, without asking for more pictures`() {
        home()
        until("red") { colour()?.let { it.red > it.blue } == true }
        repeat(40) { step() }
        val before = ground()
        assertTrue("$before", before.red > 0.1f && before.blue < 0.08f)
        fake.shot("94-colour-home-red")

        press(Key.DirectionRight)
        until("blue") { colour()?.let { it.blue > it.red } == true }
        repeat(2) { step() }
        val between = ground()
        repeat(40) { step() }
        val after = ground()
        assertTrue("$after", after.blue > 0.1f && after.red < 0.08f)
        assertTrue("on its way: $before $between $after", between.red < before.red - 0.01f && between.red > after.red + 0.01f && between.blue in before.blue..after.blue)

        press(Key.DirectionRight)
        until("grey stays black") { colour() == Color.Black }
        press(Key.DirectionRight)
        repeat(60) { step() }
        assertEquals("no picture", Color.Black, colour())
        // Every picture once, whatever it is used for.
        val pictures = asked.filter { "/Backdrop/" in it }
        assertEquals(pictures.toString(), pictures.toSet().size, pictures.size)

        // Back again: known at once, and the details page takes it over.
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        until("blue again") { colour()?.let { it.blue > it.red } == true }
        press(Key.DirectionCenter)
        until("details") { has("details") }
        until("blue there too") { colour()?.let { it.blue > it.red } == true }
        repeat(40) { step() }
        fake.shot("95-colour-details-blue")
    }

    @Test
    fun `reduce motion - no crossfade`() {
        fake.container.settings.updateDevice { it.copy(reduceMotion = true) }
        home()
        until("red") { colour()?.let { it.red > it.blue } == true }
        repeat(30) { step() }
        press(Key.DirectionRight)
        until("blue") { colour()?.let { it.blue > it.red } == true }
        repeat(2) { step() }
        val now = ground()
        repeat(40) { step() }
        assertEquals(ground(), now)
    }

    @Test
    fun `without background pictures there is still the colour`() {
        fake.container.settings.updateDevice { it.copy(backdrop = BackdropStyle.OFF) }
        home()
        until("red") { colour()?.let { it.red > it.blue } == true }
        assertFalse(has("home-backdrop"))
    }

    private fun staysBlack() {
        home()
        repeat(80) { step() }
        assertFalse(has("film-colour"))
        // The page's own gradient ends a hair above the edge.
        ground().let { assertTrue("$it", maxOf(it.red, it.green, it.blue) < 0.006f) }
    }

    @Test
    fun `low-power mode - black`() {
        fake.container.settings.updateDevice { it.copy(smallImages = true) }
        staysBlack()
    }

    @Test
    fun `switched off - black`() {
        fake.container.settings.updateDevice { it.copy(filmColour = false) }
        staysBlack()
    }

    @Test
    fun `a kids' profile - black`() {
        fake.container.settings.updateProfile(profile.id) { it.copy(kids = true) }
        staysBlack()
    }

    @Test
    fun `the grid of all films takes on the colour too`() {
        home()
        val app = androidx.lifecycle.ViewModelProvider(compose.activity)[AppViewModel::class.java]
        compose.runOnUiThread { app.open(Destination.Browse(profile.id, films = true)) }
        until("the grid") { has("browse") && has("browse-total") }
        repeat(30) { step() }
        assertEquals("the first one has no colour", Color.Black, colour())
        press(Key.DirectionRight)
        until("a colour") { colour()?.let { it != Color.Black } == true }
        repeat(40) { step() }
        fake.shot("96-colour-grid")
    }
}
