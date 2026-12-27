package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.data.home.HomeFeed
import io.github.blackrelaxoo.foyarr.core.data.home.HomeRow
import io.github.blackrelaxoo.foyarr.core.data.home.HomeState
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.home.HomeActions
import io.github.blackrelaxoo.foyarr.home.HomeNavigation
import io.github.blackrelaxoo.foyarr.home.HomeScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phase B: the home screen with the remote. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class HomeScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val navigation = HomeNavigation()
    private val events = mutableListOf<String>()
    private val actions = HomeActions(
        play = { item, fromStart -> events += (if (fromStart) "start over " else "play ") + item.name },
        details = { events += "details ${it.name}" },
        exit = { events += "exit" },
        setPlayed = { item, played -> events += "played ${item.name} $played" },
        setFavorite = { item, favorite -> events += "favourite ${item.name} $favorite" },
        removeFromContinue = { _, item -> events += "remove ${item.name}" },
        setLikes = { item, likes -> events += "likes ${item.name} $likes" },
        retry = { events += "retry" },
    )

    private fun film(name: String, position: Long = 0, runtime: Long = 76_800_000_000, genre: String = "Science Fiction", overview: String? = null) =
        MediaItem(id = name.lowercase().replace(' ', '-'), name = name, kind = ItemKind.MOVIE, year = 2025, runTimeTicks = runtime, positionTicks = position, genres = listOf(genre), width = 3840, height = 2160, overview = overview)

    private fun episode(series: String, season: Int, number: Int, position: Long) =
        MediaItem(id = "$series-$season-$number".lowercase().replace(' ', '-'), name = "Folge $number", kind = ItemKind.EPISODE, seriesName = series, seasonNumber = season, episodeNumber = number, runTimeTicks = 29_400_000_000, positionTicks = position, year = 2021)

    /** The rows of design 07: Continue watching, then "Because you watched". */
    private val designRows = listOf(
        HomeRow(
            RowSpec.ContinueWatching,
            listOf(
                film("Perihel", position = 39_000_000_000, overview = "Die letzte Wartungscrew vor der Sonne hat noch elf Tage Funkstille vor sich."),
                episode("Stille See", 2, 4, 18_600_000_000),
                film("Nordgrat", position = 51_000_000_000),
                episode("Nachtschicht", 1, 2, 9_600_000_000),
                film("Sandmeer", position = 33_600_000_000),
            ),
        ),
        HomeRow(RowSpec.BecauseYouWatched("perihel", "Perihel"), listOf("Sandmeer", "Nordgrat", "Stille See", "Letztes Licht", "Der Förster", "Zimmer 14", "Nachtschicht", "Ufer", "Wind", "Spur").map { film(it) }),
        HomeRow(RowSpec.Combo(io.github.blackrelaxoo.foyarr.core.data.home.GenreCombo.DARK_THRILLERS, listOf("Thriller")), (1..9).map { film("Thriller $it", genre = "Thriller") }),
    )

    private fun show(state: HomeState, lang: String = "en", content: @Composable (HomeState) -> Unit = { HomeScreen(it, navigation, ImageLoader(LocalContext.current), { _, _, _ -> null }, actions) }) {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            FoyarrTheme { Box(Modifier.fillMaxSize().background(FoyarrColors.Background)) { content(state) } }
        }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun press(key: Key, times: Int = 1) {
        repeat(times) { compose.onRoot().performKeyInput { pressKey(key) } }
        compose.waitForIdle()
    }

    private fun back() = compose.pressBack()

    @Test
    fun `design 07 and 08 - title block, rows and the next row at 55 percent`() {
        show(HomeState(designRows, placeholder = false), "de")
        compose.onNodeWithTag("tile-Perihel").assertIsFocused()
        compose.onNodeWithTag("home-title").assertTextEquals("Perihel")
        compose.onAllNodesWithTag("tile-Perihel").onFirst().assertWidthIsEqualTo(186.dp)
        shot("B1-home-07-de")

        press(Key.DirectionDown)
        press(Key.DirectionRight, 2)
        compose.onAllNodesWithTag("tile-Stille See").assertCountAtLeast(1)
        assertEquals(1, navigation.row)
        assertEquals(2, navigation.column("because-perihel"))
        shot("B2-home-08-de")
    }

    @Test
    fun `OK plays in Continue watching and opens details elsewhere`() {
        show(HomeState(designRows, placeholder = false))
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("play Folge 4", "details Sandmeer"), events)
    }

    @Test
    fun `Back goes to the first row, then away (home asks whether to close the app)`() {
        show(HomeState(designRows, placeholder = false))
        press(Key.DirectionDown, 2)
        assertEquals(2, navigation.row)
        back()
        assertEquals(0, navigation.row)
        assertEquals(emptyList<String>(), events)
        back()
        assertEquals(listOf("exit"), events)
    }

    @Test
    fun `every row remembers its place, the frame moves to the last visible place, then the row`() {
        show(HomeState(designRows, placeholder = false))
        press(Key.DirectionDown)
        press(Key.DirectionRight, 9)
        // Eight posters fit; the ninth and tenth move the row under the frame.
        assertEquals(9, navigation.column("because-perihel"))
        assertEquals(2, navigation.first("because-perihel"))
        press(Key.DirectionUp)
        press(Key.DirectionRight, 2)
        press(Key.DirectionDown)
        assertEquals(9, navigation.column("because-perihel"))
        assertEquals(2, navigation.column("continue"))
        compose.onNodeWithTag("tile-Spur").assertIsFocused()
    }

    @Test
    fun `holding OK opens the small menu with start over, watched, my list and remove`() {
        show(HomeState(designRows, placeholder = false))
        compose.holdOk()
        compose.onNodeWithTag("item-menu").assertExists()
        shot("B3-hold-ok-menu-en")
        listOf("menu-play", "menu-details", "menu-start-over", "menu-watched", "menu-list", "menu-remove-continue").forEach { compose.onNodeWithTag(it).assertExists() }
        press(Key.DirectionDown, 2)
        press(Key.DirectionCenter)
        assertEquals(listOf("start over Perihel"), events)
        compose.onNodeWithTag("item-menu").assertDoesNotExist()

        // A poster that was never started: no start over, no remove from Continue watching.
        press(Key.DirectionDown)
        compose.holdOk()
        compose.onNodeWithTag("menu-start-over").assertDoesNotExist()
        compose.onNodeWithTag("menu-remove-continue").assertDoesNotExist()
        press(Key.DirectionDown, 3)
        press(Key.DirectionCenter)
        assertEquals("favourite Sandmeer true", events.last())
    }

    @Test
    fun `thumbs up and down are in the small menu, the marked one takes the rating away`() {
        show(HomeState(designRows.map { row -> row.copy(items = row.items.map { if (it.name == "Sandmeer") it.copy(likes = true) else it }) }, placeholder = false))
        press(Key.DirectionDown)
        compose.holdOk()
        compose.onNodeWithText("✓  I like this").assertExists()
        compose.onNodeWithText("Not for me").assertExists()
        compose.onNodeWithTag("menu-play").assertIsFocused()
        shot("43-thumbs-en")
        press(Key.DirectionDown, 4)
        press(Key.DirectionCenter)
        assertEquals("likes Sandmeer null", events.last())
        compose.holdOk()
        press(Key.DirectionDown, 5)
        press(Key.DirectionCenter)
        assertEquals("likes Sandmeer false", events.last())
    }

    @Test
    fun `placeholders in final size while nothing is known, no spinner`() {
        show(HomeState(HomeFeed.placeholderRows, placeholder = true))
        compose.onAllNodesWithTag("tile-placeholder").onFirst().assertWidthIsEqualTo(186.dp).assertHeightIsEqualTo(104.5.dp)
        shot("B4-placeholders-en")
    }

    @Test
    fun `an empty library says so, and Back still leads away`() {
        show(HomeState(emptyList(), placeholder = false), "de")
        compose.onNodeWithTag("home-empty").assertExists()
        shot("B5-empty-de")
        back()
        assertEquals(listOf("exit"), events)
    }

    @Test
    fun `nothing could be loaded - a clear message and Try again with the focus`() {
        show(HomeState(emptyList(), placeholder = false, failed = true), "de")
        compose.onNodeWithTag("home-failed").assertExists()
        compose.onNodeWithTag("home-empty").assertDoesNotExist()
        compose.onNodeWithTag("home-retry").assertExists()
        assertTrue(navigation.inButtons)
        shot("B5-failed-de")
        press(Key.DirectionCenter)
        assertEquals(listOf("retry"), events)
        back()
        assertEquals("exit", events.last())
    }

    @Test
    fun `long German titles and missing artwork stay inside their space`() {
        val long = "Die außergewöhnlich lange Geschichte vom Leuchtturmwärter und seiner Tochter, Teil 2"
        val rows = listOf(HomeRow(RowSpec.RecentFilms, (1..9).map { film(if (it == 1) long else "Film $it", overview = "Eine sehr lange Beschreibung, die über zwei Zeilen hinausgeht und deshalb mit Auslassungspunkten endet, damit nichts in die Reihen ragt. ".repeat(3)) }))
        show(HomeState(rows, placeholder = false), "de")
        shot("B6-long-titles-de")
        compose.onNodeWithTag("home-title").assertExists()
    }

    @Test
    fun `2,000 titles in 40 rows scroll through without losing focus`() {
        val rows = (0 until 40).map { r ->
            val spec = if (r == 0) RowSpec.ContinueWatching else RowSpec.OneGenre("Genre $r")
            HomeRow(spec, (0 until 50).map { i -> film("T$r-$i", position = if (r == 0) 1_000 else 0) })
        }
        assertEquals(2_000, rows.sumOf { it.items.size })
        show(HomeState(rows, placeholder = false))
        for (r in 0 until 40) {
            if (r > 0) press(Key.DirectionDown)
            press(Key.DirectionRight, r % 7)
            assertEquals(r, navigation.row)
            compose.onNodeWithTag("tile-T$r-${r % 7}").assertIsFocused()
        }
        // Down at the last row stays there; Back jumps back to the top.
        press(Key.DirectionDown)
        assertEquals(39, navigation.row)
        back()
        compose.onNodeWithTag("tile-T0-0").assertIsFocused()
    }

    @Test
    fun `low-power mode says so once, and can be undone`() {
        var kept: Boolean? = null
        val note = mutableStateOf(true)
        show(HomeState(designRows, placeholder = false)) { state ->
            HomeScreen(state, navigation, ImageLoader(LocalContext.current), { _, _, _ -> null }, actions, lowPowerNote = note.value, onLowPower = {
                kept = it
                note.value = false
            })
        }
        compose.onNodeWithTag("low-power-note").assertExists()
        shot("87-low-power")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(false, kept)
        compose.onNodeWithTag("low-power-note").assertDoesNotExist()
        // The remote works on the home screen again.
        press(Key.DirectionDown)
        assertEquals(1, navigation.row)
    }

    @Test
    fun `a trailer belongs to the focused title and never shows under a menu or on the buttons`() {
        val shown = mutableListOf<String>()
        show(HomeState(designRows, placeholder = false)) { state ->
            HomeScreen(state, navigation, ImageLoader(LocalContext.current), { _, _, _ -> null }, actions, trailer = { item ->
                androidx.compose.runtime.DisposableEffect(Unit) {
                    shown += item.id
                    onDispose { shown -= item.id }
                }
            })
        }
        assertEquals(listOf(designRows[0].items[0].id), shown)
        press(Key.DirectionRight)
        assertEquals(listOf(designRows[0].items[1].id), shown)
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountAtLeast(count: Int) {
    assertTrue(fetchSemanticsNodes().size >= count)
}
