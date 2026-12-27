package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Milestone 4, phase A: the navigation rail on every screen, from every edge. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class RailTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val app = AppOnFakeServer(compose).apply {
        jellyfin.generate(films = 60, series = 8)
        jellyfin.addSeries("Xanten", seasons = 2, episodes = 5)
        jellyfin.setPosition("demo", "Xanten 1.2", 9_000_000_000)
        jellyfin.setPosition("demo", "Serie 3 1.1", 9_000_000_000)
    }

    @After
    fun tearDown() = app.close()

    private fun start(reduceMotion: Boolean = false) {
        app.addProfile("demo")
        if (reduceMotion) app.container.settings.updateDevice { it.copy(reduceMotion = true) }
        app.show()
        app.waitFor("rail")
        app.waitFor("row-title")
    }

    private fun assertOpen(focus: String) {
        app.node("rail-open").assertExists()
        compose.onNodeWithTag(focus).assertIsSelected()
    }

    private fun assertClosed() = app.node("rail-open").assertDoesNotExist()

    /** Left opens the rail on [section], Right and Back close it, and the focus has not moved. */
    private fun leftAndBack(section: String) {
        val focus = app.focusedId()
        app.press(Key.DirectionLeft)
        assertOpen(section)
        app.press(Key.DirectionRight)
        assertClosed()
        assertEquals(focus, app.focusedId())
        app.press(Key.DirectionLeft)
        assertOpen(section)
        app.back()
        assertClosed()
        assertEquals(focus, app.focusedId())
    }

    /** Opens the rail with Left and goes to [target], counting from the section on screen. */
    private fun go(steps: Int) {
        app.press(Key.DirectionLeft)
        app.press(if (steps > 0) Key.DirectionDown else Key.DirectionUp, kotlin.math.abs(steps))
        app.press(Key.DirectionCenter)
        assertClosed()
    }

    @Test
    fun `home - Left past the first tile opens, moving changes no page, Right returns to the same tile`() {
        start()
        app.press(Key.DirectionRight, 1)
        app.press(Key.DirectionLeft)
        assertClosed()
        app.shot("70-rail-closed-home-en")
        app.press(Key.DirectionLeft)
        assertOpen("rail-home")
        app.press(Key.DirectionDown, 2)
        assertOpen("rail-series")
        app.node("home").assertExists()
        app.shot("70-rail-open-home-en")
        app.press(Key.DirectionRight)
        assertClosed()
        // Up never passes the first entry, Down never the last.
        app.press(Key.DirectionLeft)
        app.press(Key.DirectionUp, 3)
        assertOpen("rail-home")
        app.press(Key.DirectionDown, 20)
        assertOpen("rail-profile")
    }

    @Test
    fun `the open rail says the version at the bottom, closed it does not`() {
        start()
        app.node("rail-version").assertDoesNotExist()
        app.press(Key.DirectionLeft)
        app.node("rail-version").assertTextEquals("Foyarr ${BuildConfig.VERSION_NAME}")
        val version = app.node("rail-version").getUnclippedBoundsInRoot()
        val last = app.node("rail-profile").getUnclippedBoundsInRoot()
        assertTrue("$version below $last", version.top >= last.bottom && version.bottom <= 540.dp)
        app.press(Key.DirectionRight)
        app.waitGone("rail-version")
    }

    @Test
    fun `home - Back goes to the top and never opens the rail, Back on the rail closes it`() {
        start()
        app.press(Key.DirectionDown, 1)
        app.back()
        assertClosed()
        app.back()
        assertClosed()
        app.press(Key.DirectionLeft)
        assertOpen("rail-home")
        app.back()
        assertClosed()
        app.node("home").assertExists()
    }

    @Test
    fun `the menu key opens the rail on Settings from any screen`() {
        start()
        app.press(Key.Menu)
        assertOpen("rail-settings")
        app.press(Key.DirectionCenter)
        app.waitFor("settings")
        leftAndBack("rail-settings")
        // Settings chosen again: stays there.
        app.press(Key.Menu)
        app.press(Key.DirectionCenter)
        app.node("settings").assertExists()
        app.back()
        app.waitFor("home")
    }

    @Test
    fun `every section opens from the rail, and Left and Back work on each`() {
        start()
        go(1)
        app.waitFor("page-films")
        app.press(Key.DirectionLeft)
        assertOpen("rail-films")
        app.press(Key.DirectionRight)
        app.shot("71-films-en")
        go(1)
        app.waitFor("page-series")
        app.press(Key.DirectionLeft)
        assertOpen("rail-series")
        app.press(Key.DirectionDown)
        app.press(Key.DirectionCenter)
        // My list is empty: Left still opens the rail.
        app.waitFor("home-empty")
        app.press(Key.DirectionLeft)
        assertOpen("rail-my-list")
        app.press(Key.DirectionDown)
        app.press(Key.DirectionCenter)
        app.waitFor("tile-Filme")
        leftAndBack("rail-my-media")
        app.shot("71-my-media-en")
        go(1)
        app.waitFor("search-field")
        leftAndBack("rail-search")
        app.back()
        app.waitFor("home")
    }

    @Test
    fun `search - Left moves inside the text first`() {
        start()
        go(5)
        app.waitFor("search-field")
        app.press(Key.S)
        app.press(Key.T)
        app.press(Key.DirectionLeft, 2)
        assertClosed()
        app.press(Key.DirectionLeft)
        assertOpen("rail-search")
        app.press(Key.DirectionRight)
        app.press(Key.DirectionDown)
        app.waitFor("search-results")
    }

    @Test
    fun `series details - buttons, season tabs and episodes each lead to the rail`() {
        start()
        go(5)
        app.waitFor("search-field")
        listOf(Key.X, Key.A, Key.N, Key.T).forEach { app.press(it) }
        app.waitFor("results-series")
        app.press(Key.DirectionDown)
        app.press(Key.DirectionCenter)
        app.waitFor("details-play")
        app.waitFor("details-episodes")
        app.shot("71-details-en")
        leftAndBack("rail-search")
        app.press(Key.DirectionDown)
        leftAndBack("rail-search")
        app.press(Key.DirectionDown)
        app.press(Key.DirectionLeft, 6)
        assertOpen("rail-search")
        app.press(Key.DirectionRight)
        // A menu over the page: Left stays in it.
        compose.holdOk()
        app.waitFor("item-menu")
        app.press(Key.DirectionLeft)
        assertClosed()
        app.press(Key.Menu)
        assertClosed()
        app.node("item-menu").assertExists()
    }

    @Test
    fun `genres and A to Z - Left from the first column and from the buttons`() {
        start()
        go(1)
        app.waitFor("page-films")
        app.waitFor("row-title")
        app.press(Key.DirectionUp)
        app.press(Key.DirectionCenter)
        app.waitFor("genre-Action")
        leftAndBack("rail-films")
        app.shot("71-genres-en")
        app.back()
        app.waitFor("page-films")
        app.press(Key.DirectionRight)
        app.press(Key.DirectionCenter)
        app.waitFor("grid")
        app.waitFor("browse-total")
        app.press(Key.DirectionRight)
        app.press(Key.DirectionLeft)
        assertClosed()
        leftAndBack("rail-films")
        app.press(Key.DirectionUp)
        app.press(Key.DirectionLeft, 4)
        assertOpen("rail-films")
        app.shot("71-browse-rail-en")
    }

    @Test
    fun `the profile picture leads to who is watching`() {
        start()
        app.press(Key.Menu)
        app.press(Key.DirectionDown)
        assertOpen("rail-profile")
        app.press(Key.DirectionCenter)
        app.waitFor("header-title")
        app.node("rail").assertDoesNotExist()
    }

    @Test
    fun `reduce motion - the rail fades, the keys are the same`() {
        RuntimeEnvironment.setQualifiers("+de")
        start(reduceMotion = true)
        app.press(Key.DirectionLeft)
        assertOpen("rail-home")
        app.press(Key.DirectionDown)
        app.shot("70-rail-open-home-de")
        app.press(Key.DirectionCenter)
        app.waitFor("page-films")
        assertClosed()
    }

    @Test
    fun `the player has no rail`() {
        start()
        // Continue watching plays on OK.
        app.press(Key.DirectionCenter)
        app.waitGone("home")
        app.node("rail").assertDoesNotExist()
        app.press(Key.DirectionLeft)
        assertClosed()
    }
}
