package io.github.blackrelaxoo.foyarr

import androidx.compose.runtime.CompositionLocalProvider
import io.github.blackrelaxoo.foyarr.common.MenuClock
import io.github.blackrelaxoo.foyarr.common.color
import io.github.blackrelaxoo.foyarr.core.data.settings.Accent
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.data.home.HomeRow
import io.github.blackrelaxoo.foyarr.core.data.home.HomeState
import io.github.blackrelaxoo.foyarr.core.data.home.Mood
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.home.AddedWhen
import io.github.blackrelaxoo.foyarr.home.HomeActions
import io.github.blackrelaxoo.foyarr.home.HomeNavigation
import io.github.blackrelaxoo.foyarr.home.HomeScreen
import io.github.blackrelaxoo.foyarr.home.SurpriseMenu
import io.github.blackrelaxoo.foyarr.home.PageButton
import io.github.blackrelaxoo.foyarr.core.data.settings.HomeSection
import io.github.blackrelaxoo.foyarr.core.data.settings.HomeSections
import io.github.blackrelaxoo.foyarr.settings.HomeSectionsScreen
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Milestone 3, phase C: curated rows on the home screen. On the JVM, not on a TV. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class CurationScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val navigation = HomeNavigation()
    private val now = System.currentTimeMillis()
    private val day = 86_400_000L

    private fun film(name: String, addedDaysAgo: Long = 40, overview: String? = null) = MediaItem(
        id = name.lowercase().replace(' ', '-'), name = name, kind = ItemKind.MOVIE, year = 2024, runTimeTicks = 64_000_000_000,
        genres = listOf("Drama"), overview = overview, dateCreatedMs = now - addedDaysAgo * day,
    )

    private fun series(name: String, newEpisodes: Int) = MediaItem(id = name.lowercase(), name = name, kind = ItemKind.SERIES, year = 2025, unplayedCount = newEpisodes)

    private val rows = listOf(
        HomeRow(RowSpec.TopTen((1..10).map { "t$it" }, server = true), (1..10).map { film("Top $it", overview = "Number $it this week.") }),
        HomeRow(
            RowSpec.RecentFilms,
            listOf(film("Heute neu", 0), film("Auch heute", 0), film("Gestern", 1), film("Montag", 3), film("Vorige Woche", 12), film("Lange her", 60)),
        ),
        HomeRow(RowSpec.NewForYou, listOf(series("Stille See", 2), series("Nachtschicht", 1), series("Ufer", 4))),
        HomeRow(RowSpec.InMood(Mood.FEEL_GOOD), (1..8).map { film("Feel $it") }),
    )

    private fun show(lang: String = "en", content: @Composable () -> Unit) {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            FoyarrTheme { Box(Modifier.fillMaxSize().background(FoyarrColors.Background)) { content() } }
        }
        compose.waitForIdle()
    }

    @Composable
    private fun home(state: HomeState) {
        HomeScreen(state, navigation, ImageLoader(LocalContext.current), { _, _, _ -> null }, HomeActions())
    }

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun press(key: Key, times: Int = 1) {
        repeat(times) { compose.onRoot().performKeyInput { pressKey(key) } }
        compose.waitForIdle()
    }

    @Test
    fun `appearance - gold frame and the clock in the menus`() {
        show {
            CompositionLocalProvider(LocalAccent provides Accent.GREEN.color()) {
                Box(Modifier.fillMaxSize()) {
                    home(HomeState(rows, placeholder = false))
                    MenuClock()
                }
            }
        }
        compose.onNodeWithTag("clock").assertExists()
        shot("58-home-green-clock-en")
    }

    @Test
    fun `top 10 - numbers beside the posters, the frame on the poster, a note about new episodes`() {
        show { home(HomeState(rows, placeholder = false)) }
        compose.onNodeWithTag("rank-1").assertExists()
        compose.onNodeWithTag("tile-Top 1").assertIsFocused()
        compose.onNodeWithTag("new-episodes-note").assertTextContains("New episodes of Stille See and 2 more series")
        shot("40-home-top-ten-en")
        press(Key.DirectionRight, 9)
        compose.onNodeWithTag("tile-Top 10").assertIsFocused()
        compose.onNodeWithTag("rank-10").assertExists()
        shot("40-home-top-ten-last-en")
    }

    @Test
    fun `recently added as a timeline, german`() {
        show("de") { home(HomeState(rows, placeholder = false)) }
        press(Key.DirectionDown)
        val labels = compose.onAllNodesWithTag("timeline-label", useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString() }
        assertEquals(listOf("Heute", "Gestern", "Diese Woche", "Diesen Monat", "Früher"), labels)
        shot("41-home-timeline-de")
        press(Key.DirectionDown)
        shot("42-home-new-episodes-de")
    }

    @Test
    fun `surprise me - the button beside the note, the question, nothing fits, then a title`() {
        val asked = mutableListOf<Int>()
        var found: Pair<String, Int>? = null
        var open by androidx.compose.runtime.mutableStateOf(false)
        show {
            HomeScreen(
                HomeState(rows, placeholder = false), navigation, ImageLoader(LocalContext.current), { _, _, _ -> null }, HomeActions(),
                pageButtons = listOf(PageButton("Surprise me", "button-surprise") { open = true }),
                overlayOpen = open,
            )
            if (open) {
                SurpriseMenu(
                    ask = true,
                    lastMinutes = 60,
                    find = { minutes -> asked += minutes; if (minutes == 0) film("Feel 3") else null },
                    onFound = { item, minutes -> found = item.name to minutes },
                    onDismiss = { open = false },
                )
            }
        }
        compose.onNodeWithTag("new-episodes-note").assertExists()
        press(Key.DirectionUp)
        assertTrue(navigation.inButtons)
        shot("44-home-surprise-en")
        press(Key.DirectionCenter)
        compose.onNodeWithTag("surprise-60").assertIsFocused()
        shot("44-surprise-question-en")
        press(Key.DirectionCenter)
        compose.onNodeWithText("Nothing unwatched fits. More time?").assertExists()
        press(Key.DirectionDown, 2)
        press(Key.DirectionCenter)
        assertEquals(listOf(60, 0), asked)
        assertEquals("Feel 3" to 0, found)
        compose.onNodeWithTag("item-menu").assertDoesNotExist()
    }

    @Test
    fun `surprise me without the question uses the last answer`() {
        var found: Int? = null
        show { SurpriseMenu(ask = false, lastMinutes = 90, find = { film("Feel $it") }, onFound = { _, minutes -> found = minutes }, onDismiss = {}) }
        compose.onNodeWithTag("item-menu").assertDoesNotExist()
        assertEquals(90, found)
    }

    @Test
    fun `home sections - show, hide and move, the curated rows as one section`() {
        var sections by androidx.compose.runtime.mutableStateOf(HomeSections())
        show { HomeSectionsScreen(sections, change = { sections = it(sections) }, onBack = {}) }
        press(Key.DirectionDown, 6)
        compose.onNodeWithTag("section-curated").assertIsFocused()
        shot("47-home-sections-en")
        press(Key.DirectionCenter)
        shot("47-home-section-menu-en")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        // One place up in the list on the screen; sections that are not there yet (Live TV, requests) stay where they are.
        assertEquals("section-requests is only there with Seerr", 0, compose.onAllNodesWithTag("section-requests").fetchSemanticsNodes().size)
        assertEquals(sections.ordered().indexOf(HomeSection.SEASON_PREMIERES) - 1, sections.ordered().indexOf(HomeSection.CURATED))
        compose.onNodeWithTag("section-curated").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionCenter)
        assertTrue(HomeSection.CURATED in sections.off)
    }

    @Test
    fun `timeline groups`() {
        val zone = ZoneOffset.UTC
        val noon = java.time.Instant.parse("2026-12-16T12:00:00Z").toEpochMilli()
        assertEquals(AddedWhen.TODAY, AddedWhen.of(noon - 3_600_000, noon, zone))
        assertEquals(AddedWhen.YESTERDAY, AddedWhen.of(noon - day, noon, zone))
        assertEquals(AddedWhen.THIS_WEEK, AddedWhen.of(noon - 6 * day, noon, zone))
        assertEquals(AddedWhen.THIS_MONTH, AddedWhen.of(noon - 20 * day, noon, zone))
        assertEquals(AddedWhen.EARLIER, AddedWhen.of(noon - 40 * day, noon, zone))
    }
}
