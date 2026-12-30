package io.github.blackrelaxoo.foyarr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.LogoRoom
import io.github.blackrelaxoo.foyarr.common.LogoRules
import io.github.blackrelaxoo.foyarr.common.PauseInfo
import io.github.blackrelaxoo.foyarr.common.PauseScreen
import io.github.blackrelaxoo.foyarr.common.Screensaver
import io.github.blackrelaxoo.foyarr.common.ScreensaverState
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.player.CastMember
import io.github.blackrelaxoo.foyarr.player.CreditsCard
import io.github.blackrelaxoo.foyarr.player.CreditsInfo
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Logos instead of written titles (milestone 6, phase B). On the JVM, not on a TV. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class TitleArtTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val white = android.graphics.Color.WHITE
    private val black = android.graphics.Color.BLACK

    /** A made-up logo: [text] on a transparent ground, with an empty edge as many logos have. */
    private fun logo(text: String, width: Int, height: Int, color: Int = white, plate: Int? = null, extra: (Canvas, Paint) -> Unit = { _, _ -> }): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        plate?.let { paint.color = it; canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint) }
        paint.color = color
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        val lines = text.split('\n')
        paint.textSize = height * 0.75f / lines.size
        paint.textSize *= minOf(1f, width * 0.9f / lines.maxOf { paint.measureText(it) })
        lines.forEachIndexed { index, line ->
            canvas.drawText(line, (width - paint.measureText(line)) / 2, height * (index + 0.8f) / lines.size, paint)
        }
        extra(canvas, paint)
        return bitmap
    }

    private fun picture(top: Int, bottom: Int) = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888).also {
        val paint = Paint()
        paint.shader = LinearGradient(0f, 0f, 1280f, 720f, top, bottom, Shader.TileMode.CLAMP)
        Canvas(it).drawRect(0f, 0f, 1280f, 720f, paint)
    }

    private fun png(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    private fun until(what: String, condition: () -> Boolean) {
        repeat(600) {
            if (condition()) return
            compose.mainClock.advanceTimeBy(20)
            Thread.sleep(5)
        }
        error("never: $what")
    }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")

    @Test
    fun `which logos can be read`() {
        assertNotNull(LogoRules.prepare(logo("PERIHEL", 700, 130)))
        assertNotNull("champagne", LogoRules.prepare(logo("PERIHEL", 700, 130, android.graphics.Color.rgb(214, 185, 138))))
        assertNotNull("a bright red", LogoRules.prepare(logo("PERIHEL", 700, 130, android.graphics.Color.rgb(229, 9, 20))))
        assertNotNull("a deep red", LogoRules.prepare(logo("PERIHEL", 700, 130, android.graphics.Color.rgb(204, 0, 0))))
        assertNotNull("white on a black plate", LogoRules.prepare(logo("PERIHEL", 700, 130, white, plate = black)))
        assertNotNull("black on a white plate", LogoRules.prepare(logo("PERIHEL", 700, 130, black, plate = white)))
        assertNull("black, made for paper", LogoRules.prepare(logo("PERIHEL", 700, 130, black)))
        assertNull("dark blue", LogoRules.prepare(logo("PERIHEL", 700, 130, android.graphics.Color.rgb(10, 20, 90))))
        assertNull("hardly there", LogoRules.prepare(logo("PERIHEL", 700, 130, android.graphics.Color.argb(60, 255, 255, 255))))
        assertNull(
            "black letters with a red star",
            LogoRules.prepare(logo("PERIHEL", 700, 130, black) { canvas, paint -> paint.color = android.graphics.Color.RED; canvas.drawCircle(60f, 60f, 45f, paint) }),
        )
        assertNull("empty", LogoRules.prepare(Bitmap.createBitmap(700, 130, Bitmap.Config.ARGB_8888)))
        assertNull(LogoRules.prepare(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)))
    }

    @Test
    fun `the empty edge is cut off, and wide and tall logos get about the same area`() {
        val source = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888)
        Canvas(source).drawRect(100f, 150f, 700f, 250f, Paint().apply { color = white })
        val inner = LogoRules.prepare(source)!!.let { LogoRules.inner(IntSize(it.width, it.height)) }
        assertEquals(600f, inner.width.toFloat(), 2f)
        assertEquals(100f, inner.height.toFloat(), 2f)

        val room = LogoRoom.Large
        for (aspect in listOf(0.4f, 1f, 2f, 4f, 8f, 20f)) {
            val size = room.fit(aspect)
            assertTrue("$aspect: $size", size.width.value <= 350.01f && size.height.value <= 104.01f)
            assertEquals(aspect, size.width / size.height, 0.01f)
        }
        val wide = room.fit(6f)
        val tall = room.fit(1.6f)
        assertEquals(1f, (wide.width.value * wide.height.value) / (tall.width.value * tall.height.value), 0.05f)
    }

    /** The screensaver's title can stand on a white picture, where its own dark gradient is still weak. */
    @Test
    fun `the soft shadow keeps a white logo readable on the brightest picture`() {
        val ready = LogoRules.prepare(logo("PERIHEL", 700, 130))!!
        val sky = Color.Black.copy(alpha = 0.1f).compositeOver(Color.White)
        val pixels = IntArray(ready.width * ready.height).also { ready.getPixels(it, 0, ready.width, 0, 0, ready.width, ready.height) }
        // Beside the letters: pixels of the shadow alone that touch a letter within a few pixels.
        val around = buildList {
            for (y in 20 until ready.height - 20) for (x in 20 until ready.width - 20) {
                val here = Color(pixels[y * ready.width + x])
                if (here.red < 0.02f && Color(pixels[y * ready.width + x + 6]).red > 0.95f) add(here.compositeOver(sky).luminance())
            }
        }.sorted()
        assertTrue(around.size > 500)
        val typical = 1.05f / (around[around.size / 2] + 0.05f)
        val worst = 1.05f / (around[around.size * 95 / 100] + 0.05f)
        assertTrue("typical $typical, worst $worst", typical >= 4.5f && worst >= 3f)
        assertEquals("fades out towards the edge", 0, pixels[0] ushr 24)
    }

    // --- On the screens ---------------------------------------------------------------------------

    @Test
    fun `home and the details page - a wide and a tall logo, one that cannot be read, none, and a broken one`() {
        val jellyfin = FakeJellyfin()
        val fake = AppOnFakeServer(compose, jellyfin)
        try {
            fake.paint(1280, 720)
            val names = listOf("Sternwarte am Rande der Nacht", "Fuchsbau", "Schwarzweiß", "Ohne Logo", "Kaputt")
            jellyfin.items.clear()
            names.forEachIndexed { index, name ->
                jellyfin.items += FakeJellyfin.Item(
                    "b${index}000000000000000000000000000000", name, year = 2020 + index, genres = listOf("Drama"), libraryId = FakeJellyfin.FILMS_LIBRARY,
                    images = if (name == "Ohne Logo") setOf("Primary", "Backdrop") else setOf("Primary", "Backdrop", "Logo"),
                )
            }
            jellyfin.logos = { id ->
                when (id[1]) {
                    '0' -> png(logo("STERNWARTE AM RANDE DER NACHT", 700, 90))
                    '1' -> png(logo("FUCHS\nBAU", 220, 220, android.graphics.Color.rgb(214, 185, 138)))
                    '2' -> png(logo("SCHWARZWEISS", 700, 130, black))
                    else -> "no picture".toByteArray()
                }
            }
            fake.addProfile("demo", name = "Sam")
            fake.show()
            fake.waitFor("home")
            for (name in listOf("home", "details")) {
                val seen = mutableSetOf<String>()
                // The first row holds all five, in an order of its own.
                repeat(names.size) { step ->
                    if (step > 0 && name == "home") fake.press(androidx.compose.ui.input.key.Key.DirectionRight)
                    until("a title on $name") {
                        val written = has("$name-title")
                        val drawn = has("$name-logo")
                        written || drawn
                    }
                    repeat(60) { compose.mainClock.advanceTimeBy(20); Thread.sleep(3) }
                    if (has("$name-logo")) {
                        val title = compose.onAllNodes(hasTestTag("$name-logo"), true).fetchSemanticsNodes().last().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].single()
                        assertTrue(title, title in names.take(2))
                        val width = compose.onNodeWithTag("$name-logo", true).getUnclippedBoundsInRoot().width.value
                        assertTrue("$title $width", if (title == names[0]) width > 300 else width in 80f..160f)
                        seen += title
                    } else {
                        seen += compose.onAllNodes(hasTestTag("$name-title"), true).fetchSemanticsNodes().last().config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
                    }
                    shot("90-title-$name-$step")
                    if (name == "home" && step == names.size - 1) {
                        fake.press(androidx.compose.ui.input.key.Key.DirectionCenter)
                        fake.waitFor("details")
                    }
                    if (name == "details") return
                }
                if (name == "home") assertEquals(names.toSet(), seen)
            }
        } finally {
            fake.close()
        }
    }

    private val folder = File(System.getProperty("java.io.tmpdir"), "title-art").apply { mkdirs() }
    private val files = mutableMapOf<String, File>()

    private fun images(context: android.content.Context) = Images(ImageLoader(context)) { ref, _, _ -> files["${ref.itemId}/${ref.type}"]?.toURI()?.toString() ?: "file:///nothing/here.png" }

    private fun file(id: String, type: String, bitmap: Bitmap) {
        files["$id/$type"] = File(folder, "$id-${type.replace('/', '-')}.png").apply { writeBytes(png(bitmap)) }
    }

    private fun show(content: @Composable (Images) -> Unit) {
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            val context = LocalContext.current
            FoyarrTheme { content(remember { images(context) }) }
        }
        compose.waitForIdle()
    }

    @Test
    fun `screensaver - a logo on a white picture, and the written title when it does not load`() {
        val a = "a".repeat(32)
        val b = "b".repeat(32)
        file(a, "Logo", logo("PERIHEL", 700, 130))
        file(a, "Backdrop/0", picture(white, android.graphics.Color.rgb(230, 235, 240)))
        file(b, "Backdrop/0", picture(android.graphics.Color.rgb(30, 60, 90), black))
        val state = ScreensaverState()
        state.items = listOf(a to "Perihel", b to "Stille See").map { (id, name) ->
            MediaItem(id, name, ItemKind.MOVIE, year = 2025, overview = "Eine Zeile.", backdrop = ImageRef(id, "Backdrop/0", "t"), logo = ImageRef(id, "Logo", "t"))
        }
        compose.mainClock.autoAdvance = false
        show { Screensaver(state, it, onClose = {}, slideMs = 3_600_000) }
        until("the logo") { has("screensaver-logo") }
        compose.onNodeWithTag("screensaver-logo", true).assertContentDescriptionEquals("Perihel")
        shot("91-screensaver-logo")
        state.index = 1
        until("the written title") { compose.onAllNodes(androidx.compose.ui.test.hasText("Stille See"), true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `pause screen and credits card - the logo, with the episode below it`() {
        val a = "a".repeat(32)
        file(a, "Logo", logo("STILLE\nSEE", 400, 260))
        var step by mutableIntStateOf(0)
        show { images ->
            val url = images.url(ImageRef(a, "Logo", "t"), 1)
            Box(Modifier.fillMaxSize().background(Color(0xFF8AA0B0))) {
                if (step == 0) {
                    PauseScreen(PauseInfo("Stille See", "S2 E4 · Ebbe", "Lina findet das Boot am falschen Ufer.", "FSK 12 · ★ 7.8", logo = url), "21:40", images.loader)
                } else {
                    CreditsCard(CreditsInfo(listOf(CastMember("Ada Example", "Mira")), emptyList(), listOf("Dana Example"), title = "Stille See", logo = url), raised = false, images.loader)
                }
            }
        }
        until("the logo") { has("pause-logo") }
        compose.onNodeWithTag("pause-logo", true).assertContentDescriptionEquals("Stille See")
        compose.onNodeWithText("S2 E4 · Ebbe").assertExists()
        shot("92-pause-logo")
        step = 1
        until("the logo on the card") { has("credits-logo") }
        assertTrue(compose.onNodeWithTag("credits-logo", true).getUnclippedBoundsInRoot().width.value <= 180)
        shot("93-credits-logo")
    }
}
