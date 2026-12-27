package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.media3.common.text.Cue
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleStyle
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.player.ABOVE_CONTROLS
import io.github.blackrelaxoo.foyarr.player.NextCard
import io.github.blackrelaxoo.foyarr.player.PlayerPanel
import io.github.blackrelaxoo.foyarr.player.PlayerScreen
import io.github.blackrelaxoo.foyarr.player.PlayerUi
import io.github.blackrelaxoo.foyarr.player.ListPanel
import io.github.blackrelaxoo.foyarr.player.Steps
import io.github.blackrelaxoo.foyarr.player.Subtitles
import io.github.blackrelaxoo.foyarr.common.MenuAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The icons under the timeline and their panels: what every key does, and where the focus goes (device test of 0.4.0-alpha.2). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class PlayerControlsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private val episode = PlayerUi(
        "Grat 1.2", loading = false, failure = null, playing = true, positionMs = 754_000, durationMs = 2_940_000, subtitle = "S1 E2 · Grat",
        steps = Steps(Steps.Kind.EPISODE, previous = true, next = true), episodes = true,
    )
    private val film = PlayerUi("Perihel", loading = false, failure = null, playing = true, positionMs = 754_000, durationMs = 3_780_000, steps = Steps(Steps.Kind.CHAPTER, previous = true, next = true))
    private val ui = mutableStateOf(episode)

    private fun show(lang: String = "en", start: PlayerUi = episode, reduceMotion: Boolean = false) {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        ui.value = start
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            val panel = remember { mutableStateOf(PlayerPanel.MORE) }
            FoyarrTheme {
                PlayerScreen(
                    ui = ui.value,
                    info = emptyList(),
                    onTogglePause = {
                        calls += "toggle"
                        ui.value = ui.value.copy(playing = !ui.value.playing)
                    },
                    onSeekTo = { calls += "seek $it" },
                    onBack = { calls += "back" },
                    onSkip = { calls += "skip" },
                    onPlayNext = { calls += "play next" },
                    onCancelNext = { ui.value = ui.value.copy(next = null) },
                    onStillWatching = { calls += "still $it" },
                    onStep = { calls += if (it) "next" else "previous" },
                    onMenuStart = {
                        panel.value = it
                        calls += "open $it"
                    },
                    surface = { raised ->
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF2F4F6F), Color(0xFF8A6420), Color(0xFF1B1B1B)))))
                        Subtitles(listOf(Cue.Builder().setText("Where were you last night?").build()), SubtitleStyle(), raised = raised, above = ABOVE_CONTROLS)
                    },
                    menu = { close -> ListPanel("Panel", listOf(MenuAction("One", "line-1") { close() }, MenuAction("Two", "line-2") {}), onBack = close) },
                    reduceMotion = reduceMotion,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun pass(ms: Long) {
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    private fun focused(tag: String) = compose.onNodeWithTag(tag).assertIsFocused()

    private fun hidden() = compose.onNodeWithTag("controls").assertDoesNotExist()

    private fun shown() = compose.onNodeWithTag("controls").assertExists()

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test
    fun `hidden controls - Up or Down only shows them, and never opens anything`() {
        show()
        for (key in listOf(Key.DirectionDown, Key.DirectionUp)) {
            pass(5_000)
            hidden()
            press(key)
            shown()
            focused("player")
            compose.onNodeWithTag("side-panel").assertDoesNotExist()
            compose.onNodeWithTag("info").assertDoesNotExist()
        }
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `visible controls - Down to the icons, Left and Right choose, Up back to the timeline`() {
        show()
        shot("77-player-controls-episode-en")
        press(Key.DirectionDown)
        focused("control-play")
        shot("77-player-controls-icons-en")
        press(Key.DirectionLeft) // nothing further left, and no seeking
        focused("control-play")
        for (tag in listOf("control-previous", "control-next", "control-tracks", "control-episodes", "control-more")) {
            press(Key.DirectionRight)
            focused(tag)
        }
        press(Key.DirectionRight)
        focused("control-more")
        press(Key.DirectionDown)
        focused("control-more")
        press(Key.DirectionUp)
        focused("player")
        press(Key.DirectionDown)
        focused("control-more") // where it was
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        compose.onNodeWithTag("seek-thumb").assertExists()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `icons - OK plays and pauses, goes to the previous and the next, and opens the panels`() {
        show()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("toggle", "toggle", "previous", "next"), calls)
        calls.clear()
        for ((tag, panel) in listOf("control-tracks" to "TRACKS", "control-episodes" to "EPISODES", "control-more" to "MORE")) {
            press(Key.DirectionRight)
            press(Key.DirectionCenter)
            assertEquals("open $panel", calls.last())
            compose.onNodeWithTag("side-panel").assertExists()
            focused("line-1")
            hidden()
            compose.pressBack()
            compose.onNodeWithTag("side-panel").assertDoesNotExist()
            focused(tag)
        }
    }

    @Test
    fun `back - the panel first, then the controls, then the player`() {
        show()
        press(Key.DirectionDown)
        press(Key.DirectionRight, 5)
        press(Key.DirectionCenter)
        compose.onNodeWithTag("side-panel").assertExists()
        calls.clear()
        compose.pressBack()
        compose.onNodeWithTag("side-panel").assertDoesNotExist()
        shown()
        compose.pressBack()
        hidden()
        focused("player")
        assertEquals(emptyList<String>(), calls)
        compose.pressBack()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun `the controls hide after a while on an icon too, and the keys work as before`() {
        show()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        pass(6_000) // choosing takes longer than looking
        focused("control-previous")
        pass(4_000)
        hidden()
        focused("player")
        press(Key.DirectionCenter)
        assertEquals(listOf("toggle"), calls)
        press(Key.DirectionDown)
        focused("control-play")
    }

    @Test
    fun `an open panel stays, however long someone reads`() {
        show()
        press(Key.Menu)
        assertEquals(listOf("open MORE"), calls)
        pass(60_000)
        compose.onNodeWithTag("side-panel").assertExists()
        focused("line-1")
        compose.pressBack()
        focused("player")
    }

    @Test
    fun `first episode - no previous one, the focus passes over it`() {
        show(start = episode.copy(steps = Steps(Steps.Kind.EPISODE, previous = false, next = true)))
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        focused("control-next")
        shot("77-player-controls-first-episode-en")
    }

    @Test
    fun `film - chapters instead of episodes, and neither without chapters`() {
        show("de", film)
        press(Key.DirectionDown)
        press(Key.DirectionRight, 2)
        focused("control-next")
        compose.onNodeWithTag("control-next").assertTextEquals("Nächstes Kapitel")
        compose.onNodeWithTag("control-episodes").assertDoesNotExist()
        shot("77-player-controls-film-de")
        ui.value = film.copy(steps = null)
        compose.waitForIdle()
        compose.onNodeWithTag("control-next").assertDoesNotExist()
        compose.onNodeWithTag("control-tracks").assertExists()
    }

    @Test
    fun `labels - German, all on one line`() {
        show("de")
        for ((tag, label) in listOf("play" to "Pause", "previous" to "Vorherige Folge", "next" to "Nächste Folge", "tracks" to "Audio & Untertitel", "episodes" to "Folgen", "more" to "Mehr")) {
            compose.onNodeWithTag("control-$tag").assertTextEquals(label)
            assertTrue(tag, compose.onNodeWithTag("control-$tag").getUnclippedBoundsInRoot().right < 912.dp)
        }
        shot("77-player-controls-episode-de")
    }

    @Test
    fun `skip and next - OK on the timeline takes them, on an icon it is the icon`() {
        show(start = episode.copy(skip = SegmentKind.INTRO))
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("toggle"), calls)
        shot("77-player-controls-skip-en")
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertEquals(listOf("toggle", "skip"), calls)
        ui.value = episode.copy(next = NextCard("Grat 1.3", "S1 E3", 7, null, episode = true))
        compose.waitForIdle()
        press(Key.DirectionCenter)
        assertEquals("play next", calls.last())
        shot("77-player-controls-next-en")
    }

    @Test
    fun `still watching - its keys, also when an icon had the focus`() {
        show()
        press(Key.DirectionDown)
        ui.value = episode.copy(playing = false, stillWatching = true)
        compose.waitForIdle()
        press(Key.DirectionCenter)
        assertEquals(listOf("still true"), calls)
    }

    @Test
    fun `panels - slide in from the right and leave the picture free, with less motion they fade`() {
        show()
        compose.mainClock.autoAdvance = false
        compose.onRoot().performKeyInput { pressKey(Key.Menu) }
        repeat(6) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        val early = compose.onNodeWithTag("side-panel").getUnclippedBoundsInRoot().left
        compose.mainClock.advanceTimeBy(1_000)
        val there = compose.onNodeWithTag("side-panel").getUnclippedBoundsInRoot()
        assertTrue("$early", early > there.left + 20.dp)
        assertEquals(960f, there.right.value, 0.5f)
        assertTrue("$there", there.left >= 480.dp)
    }

    @Test
    fun `panels - reduce motion, in place from the first moment`() {
        show(reduceMotion = true)
        compose.mainClock.autoAdvance = false
        compose.onRoot().performKeyInput { pressKey(Key.Menu) }
        repeat(6) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
        assertEquals(960f, compose.onNodeWithTag("side-panel").getUnclippedBoundsInRoot().right.value, 0.5f)
    }
}
