package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import io.github.blackrelaxoo.foyarr.FakeScreenReader.Direction
import io.github.blackrelaxoo.foyarr.common.LocalKids
import io.github.blackrelaxoo.foyarr.common.LocalScreenReader
import io.github.blackrelaxoo.foyarr.common.rememberScreenReader
import io.github.blackrelaxoo.foyarr.core.data.home.HomeRow
import io.github.blackrelaxoo.foyarr.core.data.home.HomeState
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.home.HomeActions
import io.github.blackrelaxoo.foyarr.home.HomeNavigation
import io.github.blackrelaxoo.foyarr.home.HomeScreen
import io.github.blackrelaxoo.foyarr.home.PageButton
import io.github.blackrelaxoo.foyarr.rail.RailEntry
import io.github.blackrelaxoo.foyarr.rail.RailHost
import io.github.blackrelaxoo.foyarr.rail.RailState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The home screen for somebody who does not see it (docs/AUDIT.md, L17); the category pages are the same screen. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class ScreenReaderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val reader = FakeScreenReader(compose)
    private val navigation = HomeNavigation()
    private val events = mutableListOf<String>()
    private val actions = HomeActions(play = { item, _ -> events += "play ${item.name}" }, details = { events += "details ${it.name}" })

    private fun film(name: String, position: Long = 0) =
        MediaItem(id = name.lowercase().replace(' ', '-'), name = name, kind = ItemKind.MOVIE, year = 2025, runTimeTicks = 76_800_000_000, positionTicks = position)

    private val episode = MediaItem(id = "e", name = "Folge 4", kind = ItemKind.EPISODE, seriesName = "Stille See", seasonNumber = 2, episodeNumber = 4, runTimeTicks = 29_400_000_000, positionTicks = 18_600_000_000)

    /** Every kind of row, all longer than the screen is wide. */
    private val rows = listOf(
        HomeRow(RowSpec.ContinueWatching, listOf(film("Perihel", 39_000_000_000), episode) + (3..9).map { film("Begun $it", 1_200_000_000) }),
        HomeRow(RowSpec.TopTen((1..10).map { "top-$it" }, server = true), (1..10).map { film("Top $it") }),
        HomeRow(RowSpec.TopRatedUnseen, (1..20).map { film("Rated $it") }),
        HomeRow(RowSpec.HiddenGems, (1..12).map { film("Gem $it") }),
    )

    private fun show(state: () -> HomeState = { HomeState(rows, placeholder = false) }, kids: Boolean = false, buttons: List<PageButton> = emptyList()) {
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            CompositionLocalProvider(LocalScreenReader provides rememberScreenReader(), LocalKids provides kids) {
                FoyarrTheme {
                    RailHost(remember { RailState() }, RailEntry.entries.toList(), RailEntry.HOME, available = true, reduceMotion = false, onSelect = { events += "rail $it" }) {
                        HomeScreen(state(), navigation, ImageLoader(LocalContext.current), { _, _, _ -> null }, actions, pageButtons = buttons, title = "Films")
                    }
                }
            }
        }
        settle()
    }

    /** Slides, fades and the first tile's focus. */
    private fun settle() {
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun go(direction: Direction) = reader.go(direction).also { settle() }

    private val String.title get() = substringBefore(", ")

    private fun walkEverything() {
        val heard = mutableListOf(reader.start())
        rows.forEachIndexed { index, row ->
            if (index > 0) heard += checkNotNull(go(Direction.DOWN)) { "nothing below row $index" }
            // Left of the first title is the menu, as for everybody; Right leads back into the row.
            val left = generateSequence { go(Direction.LEFT) }.take(50).first { " of ${row.items.size}" !in it }
            assertTrue(left, left in listOf("Home", "Films", "Series", "Live TV", "Music", "Photos", "My list", "My media", "Search", "Update available", "Watch together", "Settings", "Switch profile"))
            // To the end of the row, and there Right leads nowhere.
            val line = generateSequence { go(Direction.RIGHT) }.take(50).toList()
            assertEquals(row.items.map { it.seriesName ?: it.name }, line.map { it.title })
            line.forEachIndexed { place, text -> assertTrue("$text: which place?", text.endsWith("${place + 1} of ${row.items.size}")) }
            // The app went along: OK on the remote would do the same as OK in the screen reader.
            assertEquals(index, navigation.row)
            assertEquals(row.items.size - 1, navigation.column(row.spec.key))
        }
        assertEquals(rows.size, heard.size)
        repeat(rows.size - 1) { checkNotNull(go(Direction.UP)) { "stuck in row ${navigation.row}" } }
        assertEquals(0, navigation.row)
    }

    @Test
    fun `every title of every row can be reached and is read with its place`() {
        reader.switchOn()
        show()
        assertEquals("Perihel, 1 hr 3 min left, Continue watching, 1 of 9", reader.start())
        assertEquals("Stille See, S2 E4, 18 min left, Continue watching, 2 of 9", go(Direction.RIGHT))
        walkEverything()
    }

    @Test
    fun `the same in a kids' profile with its larger tiles`() {
        reader.switchOn()
        show(kids = true)
        walkEverything()
    }

    @Test
    fun `OK chooses, holding OK opens the menu, and only the menu can be read then`() {
        reader.switchOn()
        show()
        reader.start()
        reader.click()
        go(Direction.DOWN)
        val first = reader.here.says.title
        reader.click()
        assertEquals(listOf("play Perihel", "details $first"), events)

        reader.longClick()
        settle()
        val readable = reader.stops().map { it.says }
        assertTrue("$readable", readable.containsAll(listOf(first, "Play", "Details")))
        assertTrue("behind the menu: $readable", readable.none { " of 10" in it })
        assertEquals("Play", reader.start())

        val told = reader.focusEvents { compose.pressBack() }
        assertEquals("back on the title", listOf(first), told.map { it.title })
    }

    @Test
    fun `down and up again leads back to the same title`() {
        reader.switchOn()
        show()
        reader.start()
        repeat(3) { go(Direction.RIGHT) }
        val before = reader.here.says
        assertEquals("Top 1", go(Direction.DOWN)?.title)
        go(Direction.DOWN)
        repeat(8) { go(Direction.RIGHT) }
        go(Direction.UP)
        assertEquals(before, go(Direction.UP))
        assertEquals(before, reader.here.says)
    }

    @Test
    fun `the page's buttons are above the first row`() {
        reader.switchOn()
        show(buttons = listOf(PageButton("All genres", "button-genres") { events += "genres" }, PageButton("Surprise me", "button-surprise") { events += "surprise" }))
        reader.start()
        assertEquals("All genres", go(Direction.UP))
        assertEquals("Surprise me", go(Direction.RIGHT))
        reader.click()
        assertEquals(listOf("surprise"), events)
        assertTrue(navigation.inButtons)
        assertTrue(checkNotNull(go(Direction.DOWN)).contains("Continue watching"))
        assertTrue(!navigation.inButtons)
    }

    @Test
    fun `a screen reader that leaves the arrows to the app hears where they lead`() {
        reader.switchOn()
        show()
        fun told(key: Key) = reader.focusEvents { compose.onRoot().performKeyInput { pressKey(key) } }.map { it.title }
        assertEquals(listOf("Stille See"), told(Key.DirectionRight))
        assertEquals(listOf("Top 1"), told(Key.DirectionDown))
        assertEquals(listOf("Stille See"), told(Key.DirectionUp))
    }

    @Test
    fun `when the rows arrive, the first title is read`() {
        reader.switchOn()
        val state = mutableStateOf(HomeState(rows.take(1).map { it.copy(items = emptyList()) }, placeholder = true))
        show({ state.value })
        val told = reader.focusEvents { state.value = HomeState(rows, placeholder = false) }
        assertEquals(listOf("Perihel"), told.map { it.title })
    }

    @Test
    fun `without a screen reader the page looks as before and its titles still have names`() {
        show()
        compose.onNodeWithTag("tile-Top 1").assertTopPositionInRootIsEqualTo(536.dp)
        assertEquals("Perihel", reader.start())
        // Switched on while the page is open.
        reader.switchOn()
        settle()
        compose.onNodeWithTag("tile-Top 1").assertTopPositionInRootIsEqualTo(521.dp)
        assertTrue(reader.start().endsWith("1 of 9"))
    }
}
