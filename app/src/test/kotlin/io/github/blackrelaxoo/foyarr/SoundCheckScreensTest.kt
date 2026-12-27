package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.data.settings.AdvancedPlayback
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.player.AndroidSoundCheck
import io.github.blackrelaxoo.foyarr.core.player.HdrFormat
import io.github.blackrelaxoo.foyarr.core.player.SoundCheckEvent
import io.github.blackrelaxoo.foyarr.core.player.SoundCheckPlayer
import io.github.blackrelaxoo.foyarr.settings.AdvancedPlaybackScreen
import io.github.blackrelaxoo.foyarr.settings.SoundCheckScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The sound check (IDEAS W8). On the JVM with a stand-in player: nothing here was heard on a receiver. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class SoundCheckScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** Plays nothing; records what was asked and answers with [next]. */
    private class FakeSoundCheck : SoundCheckPlayer {
        val played = mutableListOf<String>()
        var stops = 0
        var next = SoundCheckEvent.PLAYING

        override fun play(format: String, uri: String, events: (SoundCheckEvent) -> Unit) {
            played += "$format $uri"
            events(next)
        }

        override fun stop() {
            stops++
        }
    }

    private val player = FakeSoundCheck()
    private val calls = mutableListOf<String>()

    private fun soundCheck(lang: String = "en", start: AdvancedPlayback = AdvancedPlayback()): androidx.compose.runtime.MutableState<AdvancedPlayback> {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        val state = mutableStateOf(start)
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            FoyarrTheme {
                SoundCheckScreen(
                    advanced = state.value,
                    passthrough = setOf("ac3", "eac3", "dts"),
                    decoders = setOf("aac", "ac3", "dts"),
                    player = player,
                    change = { change -> state.value = change(state.value) },
                    onBack = { calls += "back" },
                )
            }
        }
        compose.waitForIdle()
        return state
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun value(format: String) = compose.onNodeWithTag("soundcheck-$format-value", useUnmergedTree = true)

    @Test
    fun `only the formats the TV reports, each answer sets passthrough, the focus moves on`() {
        val state = soundCheck()
        compose.onNodeWithTag("soundcheck-ac3").assertIsFocused()
        compose.onNodeWithTag("soundcheck-truehd").assertDoesNotExist()
        compose.onNodeWithTag("soundcheck-atmos").assertExists()
        value("dts").assertTextEquals("To the receiver")
        shot("64-sound-check-en")

        // Dolby Digital: heard.
        press(Key.DirectionCenter)
        assertEquals(listOf("ac3 asset:///soundcheck/ac3.mka"), player.played)
        compose.onNodeWithText("Dolby Digital: can you hear the test sound?").assertExists()
        compose.onNodeWithTag("soundcheck-yes").assertIsFocused()
        shot("64-sound-check-question-en")
        press(Key.DirectionCenter)
        assertEquals(AdvancedPlayback(), state.value)
        compose.onNodeWithTag("item-menu").assertDoesNotExist()
        compose.onNodeWithTag("soundcheck-eac3").assertIsFocused()

        // Dolby Digital Plus: played again, then heard.
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag("soundcheck-again").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(3, player.played.size)
        compose.onNodeWithTag("item-menu").assertExists()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        compose.onNodeWithTag("soundcheck-dts").assertIsFocused()

        // DTS: silence, so the server converts it from now on, even though the TV has a DTS decoder.
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(setOf("dts"), state.value.serverConverts)
        assertEquals(emptySet<String>(), state.value.passthroughOff)
        value("dts").assertTextEquals("Server converts")
        assertTrue("every test sound stops when its question closes", player.stops >= 3)

        // Heard after all: on again.
        press(Key.DirectionCenter)
        press(Key.DirectionCenter)
        assertEquals(emptySet<String>(), state.value.passthroughOff)

        // Back closes the question first, then the sound check.
        press(Key.DirectionCenter)
        compose.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag("item-menu").assertDoesNotExist()
        assertEquals(emptyList<String>(), calls)
        compose.pressBack()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun `a format that cannot be sent is decoded on the TV without asking - German`() {
        player.next = SoundCheckEvent.FAILED
        val state = soundCheck("de", AdvancedPlayback(nightMode = true))
        compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("soundcheck-decoded"))
        compose.onNodeWithTag("soundcheck-ac3").performClick()
        compose.waitForIdle()
        assertEquals(setOf("ac3"), state.value.serverConverts)
        compose.onNodeWithText("Dolby Digital kann nicht an den Receiver gehen").assertExists()
        shot("64-sound-check-failed-de")
        press(Key.DirectionCenter)
        compose.onNodeWithTag("soundcheck-eac3").assertIsFocused()
        value("ac3").assertTextEquals("Server wandelt um")
    }

    @Test
    fun `German list`() {
        soundCheck("de")
        value("ac3").assertTextEquals("An den Receiver")
        shot("64-sound-check-de")
    }

    @Test
    fun `advanced playback offers the sound check only when the TV reports a bitstream format`() {
        var opened = 0
        val passthrough = mutableStateOf(setOf("ac3"))
        compose.setContent {
            FoyarrTheme {
                AdvancedPlaybackScreen(
                    advanced = AdvancedPlayback(),
                    hdr = setOf(HdrFormat.HDR10),
                    passthrough = passthrough.value,
                    change = {},
                    onBack = {},
                    onSoundCheck = { opened++ },
                )
            }
        }
        compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("setting-sound-check"))
        compose.onNodeWithTag("setting-sound-check").performClick()
        assertEquals(1, opened)
        passthrough.value = emptySet()
        compose.waitForIdle()
        compose.onNodeWithTag("setting-sound-check").assertDoesNotExist()
    }

    @Test
    fun `advanced playback - each format steps receiver, TV decodes (only with a decoder), server converts`() {
        val state = mutableStateOf(AdvancedPlayback())
        compose.setContent {
            FoyarrTheme {
                AdvancedPlaybackScreen(
                    advanced = state.value,
                    hdr = emptySet(),
                    passthrough = setOf("ac3", "dts"),
                    decoders = setOf("aac", "dts"),
                    change = { change -> state.value = change(state.value) },
                    onBack = {},
                )
            }
        }
        fun step(format: String) {
            compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("setting-passthrough-$format"))
            compose.onNodeWithTag("setting-passthrough-$format").performClick()
            compose.waitForIdle()
        }
        fun shown(format: String) = compose.onNodeWithTag("setting-passthrough-$format-value", useUnmergedTree = true)
        compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("setting-passthrough-dts"))
        shown("dts").assertTextEquals("To the receiver")
        step("dts")
        shown("dts").assertTextEquals("Decoded on the TV")
        assertEquals(setOf("dts"), state.value.passthroughOff)
        step("dts")
        shown("dts").assertTextEquals("Server converts")
        assertEquals(AdvancedPlayback(serverConverts = setOf("dts")), state.value)
        step("dts")
        assertEquals(AdvancedPlayback(), state.value)
        // No AC-3 decoder: "TV decodes" is skipped.
        step("ac3")
        shown("ac3").assertTextEquals("Server converts")
        assertEquals(AdvancedPlayback(serverConverts = setOf("ac3")), state.value)
    }

    @Test
    fun `every format has its test sound in the app, and a format the device does not report fails at once`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        listOf("ac3", "eac3", "dts", "truehd").forEach { format ->
            context.assets.open("soundcheck/$format.mka").use { assertTrue(format, it.available() > 100_000) }
        }
        val events = mutableListOf<SoundCheckEvent>()
        val check = AndroidSoundCheck(context)
        check.play("dts", "asset:///soundcheck/dts.mka") { events += it }
        check.stop()
        assertEquals(listOf(SoundCheckEvent.FAILED), events)
    }
}
