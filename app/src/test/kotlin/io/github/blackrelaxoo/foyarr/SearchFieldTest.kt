package io.github.blackrelaxoo.foyarr

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.SearchResults
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrTitle
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.search.SearchActions
import io.github.blackrelaxoo.foyarr.search.SearchScreen
import io.github.blackrelaxoo.foyarr.search.SearchState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The search in the whole app, typed with the TV's keyboard, on the Android of the owner's Fire TV Stick. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [25], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class, shadows = [AnsweringInputMethodManager::class])
class SearchWithKeyboardTest(private val kind: TvKeyboard.Kind) {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `its button leads to the results, Back closes it and then leaves the search`() {
        AppOnFakeServer(compose).use { fake ->
            val profile = fake.addProfile("demo")
            val keyboard = TvKeyboard(compose, kind)
            fake.show()
            val app = ViewModelProvider(compose.activity)[AppViewModel::class.java]
            compose.runOnUiThread { app.choose(profile) }
            fake.waitFor("home")
            compose.runOnUiThread { app.go(Destination.Search(profile.id)) }
            fake.waitFor("search-field")
            compose.idleUntil { keyboard.open }

            keyboard.type("nord")
            keyboard.button()
            assertFalse(keyboard.open)
            compose.idleUntil { compose.onAllNodes(isFocused() and hasAnyAncestor(hasTestTag("results-films"))).fetchSemanticsNodes().isNotEmpty() }
            assertFalse(keyboard.open)

            // Up again, and out with Back alone.
            fake.press(Key.DirectionUp)
            fake.node("search-field").assertIsFocused()
            compose.idleUntil { keyboard.open }
            keyboard.back()
            assertFalse(keyboard.open)
            fake.node("search-field").assertIsFocused()
            assertTrue(app.destination.value is Destination.Search)
            keyboard.back()
            fake.waitGone("search-field")
            assertEquals(Destination.Home(profile.id), app.destination.value)
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun kinds() = TvKeyboard.Kind.entries.map { arrayOf(it) }
    }
}

/** Where the focus goes after the keyboard's search button, with results that take their time. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [25], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class, shadows = [AnsweringInputMethodManager::class])
class SearchFieldTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val keyboard = TvKeyboard(compose, TvKeyboard.Kind.FIRE_TV)
    private var state by mutableStateOf(SearchState())
    private var searched = 0
    private val films = SearchResults(films = listOf(film("Perihel"), film("Periskop")))

    private fun film(name: String) = MediaItem(id = name, name = name, kind = ItemKind.MOVIE)

    private fun show() {
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            FoyarrTheme { SearchScreen(state, images(), phone = null, actions = SearchActions(type = { state = state.copy(text = it) }, searchNow = { searched++; state = state.copy(searching = true) })) }
        }
        compose.waitForIdle()
        assertTrue(keyboard.open)
    }

    @Composable
    private fun images(): Images {
        val context = LocalContext.current
        return remember { Images(ImageLoader(context)) { _, _, _ -> null } }
    }

    private fun searchFor(text: String) {
        keyboard.type(text)
        keyboard.button()
        assertEquals(1, searched)
        assertFalse(keyboard.open)
        compose.onNodeWithTag("search-field").assertIsFocused()
    }

    private fun answer(next: SearchState) {
        state = next.copy(searched = next.text, searching = false)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun focusedIn(tag: String) = compose.onNode(isFocused() and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).assertExists()

    @Test
    fun `the first result gets the focus as soon as it is there`() {
        show()
        searchFor("peri")
        answer(state.copy(results = films))
        focusedIn("tile-Perihel")
    }

    @Test
    fun `nothing found - the focus stays in the field and the keyboard closed`() {
        show()
        searchFor("xyz")
        answer(state.copy(results = SearchResults()))
        compose.onNodeWithTag("search-field").assertIsFocused()
        assertFalse(keyboard.open)
        // What comes later no longer takes the focus.
        answer(state.copy(results = films))
        compose.onNodeWithTag("search-field").assertIsFocused()
    }

    @Test
    fun `nothing in the library - what can be asked for gets the focus`() {
        show()
        searchFor("sternwarte")
        state = state.copy(results = SearchResults(), searched = "sternwarte", searching = false, canRequest = true, requestSearching = true)
        compose.waitForIdle()
        compose.onNodeWithTag("search-field").assertIsFocused()
        answer(state.copy(requestSearching = false, requestable = listOf(SeerrTitle(9001, SeerrKind.FILM, "Sternwarte"))))
        focusedIn("results-requestable")
    }

    @Test
    fun `whoever moves on meanwhile keeps the focus`() {
        show()
        searchFor("peri")
        compose.onNodeWithTag("search-phone").requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag("search-phone").assertIsFocused()
        answer(state.copy(results = films))
        compose.onNodeWithTag("search-phone").assertIsFocused()
    }

    @Test
    fun `whoever goes on typing meanwhile stays in the field`() {
        show()
        searchFor("peri")
        keyboard.type("h")
        answer(state.copy(results = films))
        compose.onNodeWithTag("search-field").assertIsFocused()
    }
}
