package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.home.HomeCache
import io.github.blackrelaxoo.foyarr.core.data.home.HomeRow
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Phase B: a profile change shows nothing of the previous profile, not even for one frame. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class ProfileSwitchTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val store = object : SecretStore {
        val map = HashMap<String, ByteArray>()
        override fun get(name: String) = map[name]
        override fun put(name: String, value: ByteArray) { map[name] = value }
        override fun remove(name: String) { map.remove(name) }
    }
    private val container = AppContainer(ApplicationProvider.getApplicationContext(), store).apply {
        // Port 1 on localhost: the server cannot be reached, so only the cached pages show.
        servers.save(ServerConfig(ServerAddress.parse("https://localhost:1")!!))
        profiles.save(Profile("a0000000000000000000000000000001", "s", "Anna"), "token-a")
        profiles.save(Profile("b0000000000000000000000000000002", "s", "Ben"), "token-b")
        HomeCache(secrets).save("a0000000000000000000000000000001", HomeCache.Snapshot("2026-12-16", listOf(row("Annas Film"))))
        HomeCache(secrets).save("b0000000000000000000000000000002", HomeCache.Snapshot("2026-12-16", listOf(row("Bens Film"))))
    }

    private fun row(name: String) = HomeRow(RowSpec.RecentFilms, (1..6).map { MediaItem("$name-$it".replace(' ', '-'), if (it == 1) name else "$name $it", ItemKind.MOVIE) })

    @Test
    fun `switching profiles never shows a frame of the previous profile`() {
        compose.setContent { FoyarrTheme { FoyarrAppUi(container) } }
        val app = ViewModelProvider(compose.activity, viewModelFactory { initializer { AppViewModel(container) } })[AppViewModel::class.java]
        val anna = container.profiles.profiles.value.first { it.id == "a0000000000000000000000000000001" }
        val ben = container.profiles.profiles.value.first { it.id == "b0000000000000000000000000000002" }

        compose.runOnUiThread { app.choose(anna) }
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("tile-Annas Film")).fetchSemanticsNodes().isNotEmpty() }

        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            app.backToProfiles("a0000000000000000000000000000001")
            app.choose(ben)
        }
        // Frame by frame until Ben's page is there: Anna's titles never appear.
        repeat(120) {
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithTag("tile-Annas Film").assertDoesNotExist()
            compose.onNodeWithTag("tile-Annas Film 2").assertDoesNotExist()
            if (compose.onAllNodes(androidx.compose.ui.test.hasTestTag("tile-Bens Film")).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(10)
        }
        compose.mainClock.autoAdvance = true
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("tile-Bens Film")).fetchSemanticsNodes().isNotEmpty() }
    }
}
