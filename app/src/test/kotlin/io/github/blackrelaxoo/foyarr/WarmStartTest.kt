package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateViewModelFactory
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The app was left and is opened again while its process still runs, as after the Home key. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class WarmStartTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** What an activity brings along: every start has its own view models, the container stays. */
    private class Start(activity: ComponentActivity) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
        override val viewModelStore = ViewModelStore()
        override val defaultViewModelProviderFactory get() = SavedStateViewModelFactory()
        override val defaultViewModelCreationExtras = MutableCreationExtras().also {
            it[SAVED_STATE_REGISTRY_OWNER_KEY] = activity
            it[VIEW_MODEL_STORE_OWNER_KEY] = this
        }
    }

    @Test
    fun `opened again after browsing, the rows are there at once and the keys work, every time`() {
        AppOnFakeServer(compose).use { app ->
            app.jellyfin.generate(films = 60, series = 12)
            app.paint()
            val profile = app.addProfile("demo")
            val starts = List(4) { Start(compose.activity) }
            var start by mutableIntStateOf(0)
            compose.setContent {
                key(start) {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides starts[start]) { FoyarrTheme { FoyarrAppUi(app.container) } }
                }
            }
            app.waitFor("row-title")
            repeat(starts.size) { n ->
                repeat(8) { row ->
                    app.press(Key.DirectionDown)
                    app.press(Key.DirectionRight, times = if (row % 3 == 0) 6 else 2)
                }
                assertTrue(exists("home"))
                if (n == starts.lastIndex) return@repeat
                // Rows are stored a moment after they show; whoever leaves before sees the start screen again.
                compose.idleUntil { app.container.homeCache.has(profile.id) }
                compose.runOnUiThread { start = n + 1 }
                compose.waitForIdle()
                assertFalse("rows are known", exists("start-screen"))
                app.waitFor("row-title")
                // The activity left behind goes a moment after the new one came.
                compose.runOnUiThread { starts[n].viewModelStore.clear() }
                compose.waitForIdle()
            }
        }
    }

    private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
}
