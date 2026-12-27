package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.PauseInfo
import io.github.blackrelaxoo.foyarr.common.Screensaver
import io.github.blackrelaxoo.foyarr.common.ScreensaverState
import io.github.blackrelaxoo.foyarr.common.screensaverKey
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.player.Delivery
import io.github.blackrelaxoo.foyarr.core.player.PlaybackSession
import io.github.blackrelaxoo.foyarr.core.player.StreamInfo
import io.github.blackrelaxoo.foyarr.player.NextCard
import io.github.blackrelaxoo.foyarr.player.ExternalPlayer
import io.github.blackrelaxoo.foyarr.player.DisplayMode
import io.github.blackrelaxoo.foyarr.player.RefreshRate
import io.github.blackrelaxoo.foyarr.settings.AdvancedPlaybackScreen
import io.github.blackrelaxoo.foyarr.core.data.settings.AdvancedPlayback
import io.github.blackrelaxoo.foyarr.core.data.settings.BufferSize
import io.github.blackrelaxoo.foyarr.core.player.HdrFormat
import org.robolectric.RuntimeEnvironment
import io.github.blackrelaxoo.foyarr.player.PlayerMenu
import io.github.blackrelaxoo.foyarr.player.PlayerMenuActions
import io.github.blackrelaxoo.foyarr.player.PlayerMenuState
import io.github.blackrelaxoo.foyarr.player.SleepTimer
import io.github.blackrelaxoo.foyarr.player.Zoom
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleStyle
import io.github.blackrelaxoo.foyarr.player.PlayerScreen
import io.github.blackrelaxoo.foyarr.player.PlayerUi
import io.github.blackrelaxoo.foyarr.player.formatTime
import io.github.blackrelaxoo.foyarr.player.infoLines
import io.github.blackrelaxoo.foyarr.player.seekStep
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Milestone 3, phase D: pause screen and screensaver. On the JVM, not on a TV. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class ComfortScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val pause = PauseInfo("Stille See", "S2 E4 · Ebbe", "Lina findet das Boot am falschen Ufer, und niemand will es gewesen sein.", "FSK 12 · ★ 7.8")
    private val paused = PlayerUi("Ebbe", loading = false, failure = null, playing = false, positionMs = 754_000, durationMs = 2_940_000, pause = pause, endsAtMs = 0)
    private val ui = mutableStateOf(paused)
    private val calls = mutableListOf<String>()
    private val titles = listOf(
        MediaItem("a".repeat(32), "Perihel", ItemKind.MOVIE, year = 2025, officialRating = "FSK 12", communityRating = 7.8f, overview = "Die letzte Wartungscrew vor der Sonne.", backdrop = ImageRef("a".repeat(32), "Backdrop/0", "t")),
        MediaItem("b".repeat(32), "Stille See", ItemKind.SERIES, year = 2021, overview = "Ein Dorf am See.", backdrop = ImageRef("b".repeat(32), "Backdrop/0", "t")),
    )

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            FoyarrTheme { content() }
        }
        compose.waitForIdle()
    }

    private fun player() = show {
        val images = Images(ImageLoader(LocalContext.current)) { _, _, _ -> null }
        PlayerScreen(
            ui = ui.value,
            info = emptyList(),
            onTogglePause = {
                calls += "toggle"
                ui.value = ui.value.copy(playing = !ui.value.playing)
            },
            onSeekTo = {},
            onBack = { calls += "back" },
            onSkip = { calls += "skip" },
            surface = { Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF2F4F6F), Color(0xFF8A6420), Color(0xFF1B1B1B))))) },
            screensaver = { state, close ->
                LaunchedEffect(Unit) { state.items = titles }
                Screensaver(state, images, close)
            },
        )
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun pass(ms: Long) {
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test
    fun `pause screen after 30 seconds paused, a key hides it, Back too`() {
        player()
        pass(29_000)
        compose.onNodeWithTag("pause-screen").assertDoesNotExist()
        pass(2_000)
        compose.onNodeWithTag("pause-screen").assertExists()
        compose.onNodeWithText("Stille See, S2 E4 · Ebbe").assertExists()
        compose.onNodeWithText("FSK 12 · ★ 7.8").assertExists()
        compose.onNodeWithTag("controls").assertDoesNotExist()
        shot("52-pause-screen-en")
        compose.pressBack()
        compose.onNodeWithTag("pause-screen").assertDoesNotExist()
        assertEquals(emptyList<String>(), calls)
        pass(31_000)
        press(Key.DirectionCenter)
        compose.onNodeWithTag("pause-screen").assertDoesNotExist()
        assertEquals(listOf("toggle"), calls)
    }

    @Test
    fun `after 5 minutes on the pause screen the screensaver, any key back to the pause screen`() {
        player()
        // The slideshow never rests, so the clock only moves when the test says so.
        compose.mainClock.autoAdvance = false
        pass(31_000)
        pass(300_000)
        compose.onNodeWithTag("screensaver").assertExists()
        compose.onNodeWithText("Perihel").assertExists()
        press(Key.DirectionRight)
        pass(100)
        compose.onNodeWithTag("screensaver").assertDoesNotExist()
        compose.onNodeWithTag("pause-screen").assertExists()
        assertEquals(emptyList<String>(), calls)
        compose.onNodeWithTag("player").assertIsFocused()
    }

    @Test
    fun `the screensaver - crossfades, Back closes, any other key opens the title on screen`() {
        val state = ScreensaverState()
        var opened: String? = null
        var closed = 0
        compose.mainClock.autoAdvance = false
        show {
            val images = Images(ImageLoader(LocalContext.current)) { _, _, _ -> null }
            Box(Modifier.fillMaxSize().onPreviewKeyEvent { screensaverKey(it, state, { item -> opened = item.name }, { closed++ }) }.focusable()) {
                LaunchedEffect(Unit) { state.items = titles }
                Screensaver(state, images, onClose = { closed++ })
            }
        }
        pass(100)
        compose.onNodeWithText("Perihel").assertExists()
        compose.onNodeWithText("2025 · FSK 12 · ★ 7.8").assertExists()
        shot("53-screensaver-en")
        pass(15_000)
        compose.onNodeWithText("Stille See").assertExists()
        press(Key.DirectionDown)
        assertEquals("Stille See", opened)
        compose.pressBack()
        pass(100)
        assertEquals(1, closed)
    }

    @Test
    fun `sleep timer - chosen in the options, shown by the controls, the last minute darkens`() {
        var chosen: SleepTimer? = null
        val state = PlayerMenuState(null, emptyList(), 0, 1f, Zoom.FIT, null, null, false, SubtitleStyle(), 0, sleep = null, episode = true, nowMs = 1_000)
        show { PlayerMenu(state, PlayerMenuActions(sleep = { chosen = it }), onClose = {}) }
        compose.onNodeWithTag("menu-sleep").assertExists()
        compose.onNodeWithText("Sleep timer: Off").assertExists()
        compose.onNodeWithTag("menu-sleep").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("sleep-episode").assertExists()
        shot("54-sleep-timer-en")
        compose.onNodeWithTag("sleep-60").performClick()
        assertEquals(SleepTimer(untilMs = 1_000 + 60 * 60_000L), chosen)
    }

    @Test
    fun `sleep timer - the line under the bar and the darkening`() {
        ui.value = paused.copy(playing = true, sleep = "Sleep in 23 min", sleepDim = 0.4f)
        player()
        compose.onNodeWithTag("player-sleep").assertTextEquals("Sleep in 23 min")
        compose.onNodeWithTag("sleep-dim").assertExists()
        shot("55-sleep-dim-en")
    }

    @Test
    fun `cinema mode - during an intro OK goes on to the film`() {
        ui.value = paused.copy(title = "Vorfilm", playing = true, skipIntros = true, pause = null)
        player()
        compose.onNodeWithTag("skip").assertExists()
        compose.onNodeWithText("Skip to the film").assertExists()
        shot("56-cinema-skip-en")
        press(Key.DirectionCenter)
        assertEquals(listOf("skip"), calls)
    }

    @Test
    fun `refresh rate - let the TV scale picks the film's size when the TV has it`() {
        val modes = listOf(
            DisplayMode(1, 3840, 2160, 60f),
            DisplayMode(2, 3840, 2160, 23.976f),
            DisplayMode(3, 1920, 1080, 23.976f),
            DisplayMode(4, 1280, 720, 60f),
        )
        val current = modes.first()
        assertEquals(2, RefreshRate.pick(modes, current, 23.976f)?.id)
        assertEquals(3, RefreshRate.pick(modes, current, 23.976f, video = 1920 to 1080)?.id)
        // No 720p mode at that rate: the next size that has one.
        assertEquals(3, RefreshRate.pick(modes, current, 23.976f, video = 1280 to 720)?.id)
        // Never larger than now.
        assertEquals(2, RefreshRate.pick(modes, current, 23.976f, video = 7680 to 4320)?.id)
    }

    private fun scrollTo(tag: String) {
        compose.onNodeWithTag("settings").performScrollToNode(hasTestTag(tag))
        compose.waitForIdle()
    }

    private fun advanced(lang: String, start: AdvancedPlayback = AdvancedPlayback()): androidx.compose.runtime.MutableState<AdvancedPlayback> {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        val state = mutableStateOf(start)
        show {
            AdvancedPlaybackScreen(
                advanced = state.value,
                hdr = setOf(HdrFormat.HDR10, HdrFormat.DOLBY_VISION),
                passthrough = setOf("ac3", "eac3"),
                change = { change -> state.value = change(state.value) },
                onBack = { calls += "back" },
            )
        }
        return state
    }

    @Test
    fun `advanced playback - every line steps with OK, only formats the TV reports`() {
        val state = advanced("en")
        compose.onNodeWithTag("setting-tv-scales").assertIsFocused()
        compose.onNodeWithTag("setting-hdr-hdr10").assertExists()
        compose.onNodeWithTag("setting-hdr-dolby_vision").assertExists()
        compose.onNodeWithTag("setting-hdr-hlg").assertDoesNotExist()
        shot("57-advanced-playback-en")
        scrollTo("setting-passthrough-ac3")
        compose.onNodeWithTag("setting-passthrough-dts").assertDoesNotExist()
        shot("57-advanced-playback-sound-en")
        scrollTo("setting-tv-scales")
        compose.onNodeWithTag("setting-tv-scales").performClick()
        compose.waitForIdle()
        assertEquals(true, state.value.tvScales)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(1, state.value.startDelaySeconds)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(setOf("HDR10"), state.value.hdrOff)
        scrollTo("setting-night-mode")
        compose.onNodeWithTag("setting-night-mode").performClick()
        compose.waitForIdle()
        scrollTo("setting-passthrough-ac3")
        compose.onNodeWithTag("setting-passthrough-ac3-value", useUnmergedTree = true).assertTextEquals("Off")
        scrollTo("setting-buffer")
        compose.onNodeWithTag("setting-buffer").performClick()
        assertEquals(BufferSize.LARGE, state.value.buffer)
        scrollTo("setting-advanced-reset")
        compose.onNodeWithTag("setting-advanced-reset").performClick()
        assertEquals(AdvancedPlayback(), state.value)
        compose.pressBack()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun `advanced playback - German`() {
        advanced("de", AdvancedPlayback(stereo = true, hevcLevel = 153))
        shot("57-advanced-playback-de")
        scrollTo("setting-hevc-level")
        compose.onNodeWithTag("setting-hevc-level-value", useUnmergedTree = true).assertTextEquals("5.1")
        scrollTo("setting-audio-output")
        compose.onNodeWithTag("setting-audio-output-value", useUnmergedTree = true).assertTextEquals("Stereo")
    }

    @Test
    fun `external player - the local address, title and start position go out, the position comes back`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = ExternalPlayer.intent(context, "http://127.0.0.1:41234/abc/stream?static=true", "Perihel", 754_000)
        assertEquals(android.content.Intent.ACTION_VIEW, intent.action)
        assertEquals("http://127.0.0.1:41234/abc/stream?static=true", intent.dataString)
        assertEquals("video/*", intent.type)
        assertEquals("Perihel", intent.getStringExtra("title"))
        assertEquals(754_000, intent.getIntExtra("position", 0))
        assertEquals(true, intent.getBooleanExtra("return_result", false))
        // Nothing of the sign-in in what the other app gets.
        assertEquals(setOf("title", "return_result", "position"), intent.extras!!.keySet())

        assertEquals(120_000L, ExternalPlayer.position(android.content.Intent().putExtra("position", 120_000), null))
        assertEquals(130_000L, ExternalPlayer.position(android.content.Intent().putExtra("extra_position", 130_000L), null))
        assertEquals(2_940_000L, ExternalPlayer.position(android.content.Intent().putExtra("end_by", "playback_completion").putExtra("position", 5), 2_940_000))
        assertEquals(null, ExternalPlayer.position(null, null))
    }
}
