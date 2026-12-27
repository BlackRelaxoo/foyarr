package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.FakeScreenReader.Direction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The way from home through the category pages with a screen reader, in the whole app (docs/AUDIT.md, L17). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class ScreenReaderAppTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = AppOnFakeServer(compose).apply { jellyfin.generate(films = 60, series = 8) }
    private val reader = FakeScreenReader(compose)

    @After
    fun tearDown() = app.close()

    private fun start() {
        app.addProfile("demo")
        reader.switchOn()
        app.show()
        app.waitFor("row-title")
        settle()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun go(direction: Direction) = checkNotNull(reader.go(direction)) { "nothing $direction of here" }.also { settle() }

    private fun open(tag: String) {
        reader.click()
        app.waitFor(tag)
        settle()
    }

    @Test
    fun `from home through the menu to films, genres and A to Z`() {
        start()
        val home = reader.start()
        assertTrue(home, Regex(".+, .+, 1 of \\d+").matches(home))

        go(Direction.LEFT)
        repeat(12) { if (reader.here.says != "Home") go(Direction.UP) }
        assertEquals("Films", go(Direction.DOWN))
        open("page-films")
        app.waitFor("row-title")
        settle()
        val film = reader.start()
        assertTrue(film, Regex(".+, 1 of \\d+").matches(film))

        assertEquals("All genres", go(Direction.UP))
        open("genre-Action")
        val genre = reader.start()
        assertTrue("$genre and ${go(Direction.RIGHT)}", genre.isNotBlank() && genre != reader.here.says)
        app.back()
        app.waitFor("page-films")
        settle()

        // Back on the button it came from.
        assertEquals("All genres", reader.start())
        assertEquals("Films A to Z", go(Direction.RIGHT))
        open("grid")
        app.waitFor("browse-total")
        settle()
        val first = reader.start()
        val next = go(Direction.RIGHT)
        val below = go(Direction.DOWN)
        // One stop for each title, with its year: not another one for every line under the picture.
        val titles = app.jellyfin.items.filter { it.type == "Movie" }.associate { it.name to it.year }
        listOf(first, next, below).forEach { said -> assertTrue(said, titles.any { (name, year) -> said == listOfNotNull(name, year).joinToString(", ") }) }
        assertEquals(3, setOf(first, next, below).size)
    }

    @Test
    fun `the menu opened with the arrow keys says where the arrows are`() {
        start()
        val title = reader.start()
        fun told(key: Key) = reader.focusEvents { app.press(key) }
        assertEquals(listOf("Home"), told(Key.DirectionLeft))
        assertEquals(listOf("Films"), told(Key.DirectionDown))
        assertEquals(listOf(title), told(Key.DirectionRight))
    }
}
