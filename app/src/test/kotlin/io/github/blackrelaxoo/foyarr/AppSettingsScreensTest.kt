package io.github.blackrelaxoo.foyarr

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.common.Look
import io.github.blackrelaxoo.foyarr.common.color
import io.github.blackrelaxoo.foyarr.common.inMenus
import io.github.blackrelaxoo.foyarr.common.inVideo
import io.github.blackrelaxoo.foyarr.core.data.settings.Accent
import io.github.blackrelaxoo.foyarr.core.data.settings.BackdropDim
import io.github.blackrelaxoo.foyarr.core.data.settings.BackdropStyle
import io.github.blackrelaxoo.foyarr.core.data.settings.ClockMode
import io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings
import io.github.blackrelaxoo.foyarr.core.data.settings.ProfileSettings
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleStyle
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.player.MenuShortcut
import io.github.blackrelaxoo.foyarr.player.PlayerMenu
import io.github.blackrelaxoo.foyarr.player.PlayerPanel
import io.github.blackrelaxoo.foyarr.player.PlayerMenuActions
import io.github.blackrelaxoo.foyarr.player.PlayerMenuState
import io.github.blackrelaxoo.foyarr.player.PlayerScreen
import io.github.blackrelaxoo.foyarr.player.PlayerUi
import io.github.blackrelaxoo.foyarr.player.Zoom
import io.github.blackrelaxoo.foyarr.settings.RemoteKeyScreen
import io.github.blackrelaxoo.foyarr.settings.AppSettingsActions
import io.github.blackrelaxoo.foyarr.settings.LicencesScreen
import io.github.blackrelaxoo.foyarr.settings.ReportState
import io.github.blackrelaxoo.foyarr.settings.appSettingsGroup
import io.github.blackrelaxoo.foyarr.core.network.ClientLogUploader
import io.github.blackrelaxoo.foyarr.settings.SettingsScreen
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Milestone 3, phase E: appearance, clock and remote buttons. On the JVM, not on a TV. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class AppSettingsScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            FoyarrTheme { content() }
        }
        compose.waitForIdle()
    }

    /** A key as the remote sends it: down and up through the activity. */
    private fun remote(keyCode: Int) {
        compose.runOnUiThread {
            compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun settings(lang: String = "en"): androidx.compose.runtime.MutableState<DeviceSettings> {
        RuntimeEnvironment.setQualifiers("$lang-w960dp-h540dp-land-television-xhdpi")
        val device = mutableStateOf(DeviceSettings())
        show {
            CompositionLocalProvider(LocalAccent provides device.value.accent.color()) {
                SettingsScreen(
                    device = device.value,
                    profile = ProfileSettings(),
                    changeDevice = { change -> device.value = change(device.value) },
                    changeProfile = {},
                    onBack = {},
                )
            }
        }
        return device
    }

    private fun scrollTo(tag: String) {
        compose.onNodeWithTag("settings").performScrollToNode(hasTestTag(tag))
        compose.waitForIdle()
    }

    @Test
    fun `appearance - each line steps through its choices`() {
        val device = settings()
        scrollTo("setting-accent")
        compose.onNodeWithTag("setting-accent-value", useUnmergedTree = true).assertTextEquals("Champagne")
        compose.onNodeWithTag("setting-accent").performClick()
        compose.waitForIdle()
        assertEquals(Accent.GREEN, device.value.accent)
        compose.onNodeWithTag("setting-accent-value", useUnmergedTree = true).assertTextEquals("Green")

        scrollTo("setting-backdrop")
        compose.onNodeWithTag("setting-backdrop").performClick()
        assertEquals(BackdropStyle.SOFT, device.value.backdrop)
        compose.onNodeWithTag("setting-backdrop").performClick()
        assertEquals(BackdropStyle.OFF, device.value.backdrop)

        scrollTo("setting-backdrop-dim")
        compose.onNodeWithTag("setting-backdrop-dim").performClick()
        assertEquals(BackdropDim.STRONG, device.value.backdropDim)

        scrollTo("setting-film-colour")
        compose.onNodeWithTag("setting-film-colour-value", useUnmergedTree = true).assertTextEquals("On")
        assertTrue(Look.of(device.value).colour)
        assertFalse("low-power mode stays black", Look.of(device.value.copy(smallImages = true)).colour)
        compose.onNodeWithTag("setting-film-colour").performClick()
        assertFalse(device.value.filmColour)
        assertFalse(Look.of(device.value).colour)

        scrollTo("setting-clock")
        compose.onNodeWithTag("setting-clock-value", useUnmergedTree = true).assertTextEquals("Never")
        compose.onNodeWithTag("setting-clock").performClick()
        compose.waitForIdle()
        assertEquals(ClockMode.MENUS, device.value.clock)
        compose.onNodeWithTag("setting-clock-value", useUnmergedTree = true).assertTextEquals("In the menus")
        scrollTo("setting-subtitle-key")
        compose.onNodeWithTag("setting-audio-key-value", useUnmergedTree = true).assertTextEquals("Audio track")
        compose.onNodeWithTag("setting-subtitle-key-value", useUnmergedTree = true).assertTextEquals("Subtitles")
        compose.onNodeWithTag("setting-clock").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        shot("58-appearance-en")
    }

    @Test
    fun `appearance - German`() {
        settings("de")
        compose.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Aussehen"))
        compose.onNodeWithText("Aussehen").assertExists()
        scrollTo("setting-subtitle-key")
        compose.onNodeWithTag("setting-subtitle-key-value", useUnmergedTree = true).assertTextEquals("Untertitel")
        shot("58-appearance-de")
    }

    @Test
    fun `look - a soft background asks for a small picture, off shows none`() {
        val url = "https://example.com/Items/x/Images/Backdrop/0?tag=t&maxWidth=1920".toHttpUrl()
        val soft = Look(BackdropStyle.SOFT)
        assertEquals(Look.SOFT_WIDTH, soft.width(1920))
        assertEquals("160", soft.url(url).queryParameter("maxWidth"))
        assertEquals(1920, Look().width(1920))
        assertEquals(url, Look().url(url))
        assertFalse(Look(BackdropStyle.OFF).shown)
        assertTrue(ClockMode.ALWAYS.inMenus() && ClockMode.ALWAYS.inVideo())
        assertTrue(ClockMode.MENUS.inMenus() && !ClockMode.MENUS.inVideo())
        assertTrue(!ClockMode.VIDEO.inMenus() && ClockMode.VIDEO.inVideo())
        assertTrue(!ClockMode.NEVER.inMenus() && !ClockMode.NEVER.inVideo())
    }

    private val paused = PlayerUi("Perihel", loading = false, failure = null, playing = false, positionMs = 754_000, durationMs = 3_780_000)

    private fun player(ui: PlayerUi, shortcuts: Map<Int, MenuShortcut> = emptyMap(), started: MutableList<PlayerPanel> = mutableListOf()) = show {
        PlayerScreen(
            ui = ui,
            info = emptyList(),
            onTogglePause = {},
            onSeekTo = {},
            onBack = {},
            surface = { Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF2F4F6F), Color(0xFF8A6420), Color(0xFF1B1B1B))))) },
            shortcutKeys = shortcuts,
            onMenuStart = { started += it },
            menu = { _ -> Box(Modifier.fillMaxSize()) { androidx.tv.material3.Text("options", modifier = Modifier.then(Modifier)) } },
        )
    }

    @Test
    fun `clock - in the player only when chosen`() {
        player(paused.copy(clock = true))
        compose.onNodeWithTag("clock").assertExists()
        shot("59-player-clock-en")
    }

    @Test
    fun `clock - not in the player by default`() {
        player(paused)
        compose.onNodeWithTag("clock").assertDoesNotExist()
    }

    @Test
    fun `remote buttons - the captions key opens the subtitle choice at once`() {
        val started = mutableListOf<PlayerPanel>()
        player(paused.copy(playing = true), mapOf(KeyEvent.KEYCODE_CAPTIONS to MenuShortcut.SUBTITLES, KeyEvent.KEYCODE_PROG_RED to MenuShortcut.AUDIO), started)
        remote(KeyEvent.KEYCODE_CAPTIONS)
        assertEquals(listOf(PlayerPanel.SUBTITLES), started)
        compose.onNodeWithText("options").assertExists()
    }

    @Test
    fun `remote buttons - an unassigned key does nothing`() {
        val started = mutableListOf<PlayerPanel>()
        player(paused.copy(playing = true), mapOf(KeyEvent.KEYCODE_CAPTIONS to MenuShortcut.SUBTITLES), started)
        remote(KeyEvent.KEYCODE_PROG_GREEN)
        assertEquals(emptyList<PlayerPanel>(), started)
        compose.onNodeWithText("options").assertDoesNotExist()
    }

    @Test
    fun `remote buttons - the menu opens on the page, Back closes it`() {
        var closed = false
        val state = PlayerMenuState(null, emptyList(), 0, 1f, Zoom.FIT, null, null, false, SubtitleStyle(), 0)
        show { PlayerMenu(state, PlayerMenuActions(), onClose = { closed = true }, start = PlayerPanel.SUBTITLES) }
        compose.onNodeWithTag("subtitle-off").assertExists()
        compose.pressBack()
        assertTrue(closed)
    }

    @Test
    fun `remote buttons - the next button pressed is taken, arrows and OK are not`() {
        var chosen: Int? = -1
        show { RemoteKeyScreen("Subtitle button", KeyEvent.KEYCODE_CAPTIONS, onChosen = { chosen = it }, onBack = {}) }
        compose.onNodeWithTag("remote-key-current").assertTextEquals("Now: Subtitles")
        shot("60-remote-key-en")
        remote(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(-1, chosen)
        remote(KeyEvent.KEYCODE_PROG_RED)
        assertEquals(KeyEvent.KEYCODE_PROG_RED, chosen)
    }

    @Test
    fun `remote buttons - OK on No button removes it`() {
        var chosen: Int? = -1
        show { RemoteKeyScreen("Audio track button", null, onChosen = { chosen = it }, onBack = {}) }
        compose.onNodeWithTag("remote-key-current").assertTextEquals("No button yet.")
        remote(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(null, chosen)
    }

    private fun appSettings(report: ReportState, device: DeviceSettings, actions: AppSettingsActions, lang: String = "en") {
        RuntimeEnvironment.setQualifiers("$lang-w960dp-h540dp-land-television-xhdpi")
        show {
            SettingsScreen(
                device = device,
                profile = ProfileSettings(),
                changeDevice = {},
                changeProfile = {},
                onBack = {},
                extraGroups = listOf(appSettingsGroup(84L * 1024 * 1024, report, device, actions, updates = true)),
            )
        }
        scrollTo("setting-licences")
    }

    @Test
    fun `app - image cache, report, crash reports off by default, licences`() {
        val calls = mutableListOf<String>()
        var device = DeviceSettings()
        assertFalse(device.crashReports)
        appSettings(
            ReportState.Done(ClientLogUploader.Result.Sent("upload_Foyarr.log")),
            device,
            AppSettingsActions(clearCache = { calls += "clear" }, report = { calls += "report" }, changeDevice = { device = it(device) }, licences = { calls += "licences" }),
        )
        compose.onNodeWithTag("setting-image-cache-value", useUnmergedTree = true).assertTextEquals("84 MB in use")
        compose.onNodeWithTag("setting-report-playback-value", useUnmergedTree = true).assertTextEquals("Sent to the server's log folder")
        compose.onNodeWithTag("setting-crash-reports-value", useUnmergedTree = true).assertTextEquals("Off")
        compose.onNodeWithTag("setting-crash-log").assertDoesNotExist()
        compose.onNodeWithTag("setting-image-cache").performClick()
        compose.onNodeWithTag("setting-report-playback").performClick()
        compose.onNodeWithTag("setting-crash-reports").performClick()
        compose.onNodeWithTag("setting-licences").performClick()
        assertEquals(listOf("clear", "report", "licences"), calls)
        assertTrue(device.crashReports)
        compose.onNodeWithTag("setting-image-cache").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        shot("61-app-settings-en")
    }

    @Test
    fun `app - a server that takes no documents, German`() {
        appSettings(ReportState.Done(ClientLogUploader.Result.NotAllowed), DeviceSettings(crashReports = true), AppSettingsActions(), "de")
        compose.onNodeWithTag("setting-report-playback-value", useUnmergedTree = true).assertTextEquals("Der Server nimmt keine Dokumente von Apps an")
        compose.onNodeWithTag("setting-crash-log").assertExists()
        shot("61-app-settings-de")
    }

    @Test
    fun `licences - Foyarr, the font and every library from the build, with the full text`() {
        show { LicencesScreen(onBack = {}) }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("licence-Albert Sans").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("licence-Foyarr-value", useUnmergedTree = true).assertTextEquals("Apache-2.0")
        compose.onNodeWithTag("licence-Albert Sans-value", useUnmergedTree = true).assertTextEquals("OFL-1.1")
        compose.onNodeWithTag("licence-TweetNaCl.js-value", useUnmergedTree = true).assertTextEquals("Unlicense")
        // TMDB's terms: its logo, smaller than Foyarr's, and the notice in its words.
        compose.onNodeWithTag("about-tmdb-notice").assertTextEquals("This application uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved by TMDB.")
        val logo = compose.onNodeWithTag("about-tmdb").fetchSemanticsNode().size
        val own = compose.onNodeWithTag("wordmark").fetchSemanticsNode().size
        assertTrue("TMDB's logo $logo is smaller than Foyarr's $own", logo.width * logo.height * 4 < own.width * own.height)
        shot("62-licences-en")
        compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("licence-org.jellyfin.sdk"))
        compose.onNodeWithTag("licence-org.jellyfin.sdk-value", useUnmergedTree = true).assertTextEquals("LGPL-3.0")
        compose.onNodeWithTag("licence-org.jellyfin.sdk").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("GNU LESSER GENERAL PUBLIC LICENSE", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("licence-text").assertExists()
        compose.onNodeWithText("GNU LESSER GENERAL PUBLIC LICENSE", substring = true).assertExists()
        compose.onNodeWithText("GNU GENERAL PUBLIC LICENSE", substring = true).assertExists()
        // The LGPL asks for the library's source: the exact version inside the app.
        compose.onNodeWithTag("licence-source").assertTextContains("github.com/jellyfin/jellyfin-sdk-kotlin/tree/v1.9.", substring = true)
        shot("62-licence-text-en")
        compose.pressBack()
        compose.onNodeWithTag("licence-text").assertDoesNotExist()
        compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("licence-org.jellyfin.sdk"))
    }

    @Test
    fun `licences - every licence named in the build has its text`() {
        val context = RuntimeEnvironment.getApplication()
        val entries = io.github.blackrelaxoo.foyarr.settings.Licences.read { name -> runCatching { context.assets.open(name).use { it.readBytes().decodeToString() } }.getOrNull() }
        assertTrue("libraries found: ${entries.size}", entries.size > 20)
        val withoutText = entries.filter { it.textAsset == null }.map { it.title }
        assertEquals(emptyList<String>(), withoutText)
        // Goes into the APK without being a dependency of the usual kind, so it was once forgotten.
        val java = entries.single { it.title == "com.android.tools" }
        assertEquals("GPL-2.0-with-classpath-exception", java.licences.single().spdx)
        assertEquals("https://github.com/google/desugar_jdk_libs", java.source)
        assertTrue("CLASSPATH" in context.assets.open(java.textAsset!!).use { it.readBytes().decodeToString() })
    }
}
