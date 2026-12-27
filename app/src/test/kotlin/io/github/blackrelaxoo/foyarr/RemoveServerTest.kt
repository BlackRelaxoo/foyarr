package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Remove server" in Settings → Server, for every profile, not only for admins. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class RemoveServerTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val store = object : SecretStore {
        val map = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
        override fun get(name: String) = map[name]
        override fun put(name: String, value: ByteArray) { map[name] = value }
        override fun remove(name: String) { map.remove(name) }
    }

    // Port 1 on localhost: the server does not answer, so the profile is no admin and sign-outs fail at once.
    private val container = AppContainer(ApplicationProvider.getApplicationContext(), store).apply {
        servers.save(ServerConfig(ServerAddress.parse("https://localhost:1")!!, id = "s", name = "Home"))
        profiles.save(Profile("a0000000000000000000000000000001", "s", "Sam"), "token-a")
        clearWebLogins = {}
    }

    @Test
    fun `remove server from the settings asks once more, then the first-start screen shows`() {
        compose.setContent { FoyarrTheme { FoyarrAppUi(container) } }
        val app = ViewModelProvider(compose.activity, viewModelFactory { initializer { AppViewModel(container) } })[AppViewModel::class.java]
        val sam = container.profiles.profiles.value.single()
        compose.runOnUiThread { app.go(Destination.Settings(sam.id, Destination.Home(sam.id))) }
        compose.waitForIdle()
        compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("setting-remove-server"))
        compose.onNodeWithTag("setting-remove-server").assertTextContains("Remove this server", substring = true)
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        compose.onNodeWithTag("setting-remove-server").performClick()
        compose.onNodeWithTag("setting-remove-server").assertTextContains("Press OK again", substring = true)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/68-settings-remove-server-en.png")
        assertEquals(1, container.profiles.profiles.value.size)
        compose.onNodeWithTag("setting-remove-server").performClick()
        compose.waitForIdle()
        assertEquals(Destination.Setup, app.destination.value)
        assertTrue(container.profiles.profiles.value.isEmpty())
        compose.idleUntil { container.servers.servers.value.isEmpty() }
    }
}
