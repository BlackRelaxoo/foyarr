package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.player.Delivery
import io.github.blackrelaxoo.foyarr.core.player.PlaybackSession
import io.github.blackrelaxoo.foyarr.core.player.StreamInfo
import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind
import io.github.blackrelaxoo.foyarr.player.NextCard
import io.github.blackrelaxoo.foyarr.player.PlayerScreen
import io.github.blackrelaxoo.foyarr.player.seekStep
import io.github.blackrelaxoo.foyarr.player.PlayerUi
import io.github.blackrelaxoo.foyarr.player.formatTime
import io.github.blackrelaxoo.foyarr.player.infoLines
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The player's controls and info overlay: remote keys, Back, failure text, screenshots in English and German. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class PlayerScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val playing = PlayerUi("Perihel", loading = false, failure = null, playing = true, positionMs = 754_000, durationMs = 3_780_000)
    private val ui = mutableStateOf(playing)
    private val calls = mutableListOf<String>()

    private val transcode = StreamInfo(
        delivery = Delivery.TRANSCODE, container = "ts", videoCodec = "hevc", width = 3840, height = 2160, videoRange = "HDR10",
        audioCodec = "eac3", audioChannels = 6, bitrate = 52_000_000, maxBitrate = 4_192_000, targetVideoCodec = "h264", targetAudioCodec = "aac",
        transcodeReasons = listOf("VideoCodecNotSupported", "AudioCodecNotSupported"),
    )
    private val direct = StreamInfo(Delivery.DIRECT_PLAY, "mp4", "h264", 1920, 1080, "SDR", "aac", 2, 8_192_000)

    private fun show(lang: String = "en", info: StreamInfo = direct, firstPictureMs: Long? = 1_380) {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            FoyarrTheme {
                PlayerScreen(
                    ui = ui.value,
                    info = infoLines(info, null, null, firstPictureMs),
                    onTogglePause = {
                        calls += "toggle"
                        ui.value = ui.value.copy(playing = !ui.value.playing)
                    },
                    onSeekTo = { calls += "seek $it" },
                    onBack = { calls += "back" },
                    surface = { FakePicture() },
                    onSkip = { calls += "skip" },
                    onPlayNext = { calls += "next" },
                    onCancelNext = { calls += "cancel next" },
                    onStillWatching = { calls += "still $it" },
                    preview = { position -> PreviewStandIn(position) },
                )
            }
        }
        compose.waitForIdle()
    }

    /** Stands in for the video, so the overlays' contrast is visible in screenshots. */
    @Composable
    private fun FakePicture() = Box(
        Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF2F4F6F), Color(0xFF8A6420), Color(0xFF1B1B1B)))),
    )

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun back() = compose.pressBack()

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Composable
    private fun PreviewStandIn(position: Long) = Box(Modifier.fillMaxSize().background(Color(0xFF55606E)))

    @Test
    fun `remote keys - OK pauses, media keys do what they say, a single right jumps 10 seconds after a pause`() {
        show()
        compose.onNodeWithTag("player").assertIsFocused()
        compose.onNodeWithTag("state-playing", useUnmergedTree = true).assertExists()
        press(Key.MediaPlay) // already playing: nothing
        press(Key.DirectionCenter)
        compose.onNodeWithTag("state-paused", useUnmergedTree = true).assertExists()
        press(Key.MediaPause) // already paused: nothing
        press(Key.MediaPlayPause)
        assertEquals(listOf("toggle", "toggle"), calls)
        calls.clear()
        press(Key.DirectionRight)
        assertEquals(emptyList<String>(), calls)
        compose.mainClock.advanceTimeBy(2_500)
        compose.waitForIdle()
        assertEquals(listOf("seek 764000"), calls)
        compose.onNodeWithTag("player").assertIsFocused()
    }

    @Test
    fun `seeking - right and left move the target with a preview, OK jumps, Back returns`() {
        show()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.MediaFastForward)
        press(Key.DirectionLeft)
        compose.onNodeWithTag("seek-preview").assertExists()
        compose.onNodeWithTag("player-position", useUnmergedTree = true).assertTextEquals("12:54")
        shot("16-player-seek-preview-en")
        back()
        compose.onNodeWithTag("seek-preview").assertDoesNotExist()
        compose.onNodeWithTag("player-position", useUnmergedTree = true).assertTextEquals("12:34")
        assertEquals(emptyList<String>(), calls)
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        assertEquals(listOf("seek 744000"), calls)
    }

    @Test
    fun `end time - shown as in the official app, and for the chosen position while seeking`() {
        val zone = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"))
        try {
            // 21:43:05 at the current position; ten seconds further it ends ten seconds earlier.
            ui.value = playing.copy(endsAtMs = java.time.Instant.parse("2026-12-20T21:43:05Z").toEpochMilli())
            show()
            compose.onNodeWithTag("player-ends-at", useUnmergedTree = true).assertTextEquals("Ends at 9:43 PM")
            press(Key.DirectionRight)
            compose.onNodeWithTag("player-ends-at", useUnmergedTree = true).assertTextEquals("Ends at 9:42 PM")
            shot("13b-player-ends-at-en")
            // At double speed the same ten seconds take five.
            ui.value = ui.value.copy(speed = 2f)
            compose.waitForIdle()
            compose.onNodeWithTag("player-ends-at", useUnmergedTree = true).assertTextEquals("Ends at 9:43 PM")
        } finally {
            java.util.TimeZone.setDefault(zone)
        }
    }

    @Test
    fun `end time - German, none while loading`() {
        ui.value = playing.copy(endsAtMs = 0)
        show("de")
        compose.onNodeWithTag("player-ends-at", useUnmergedTree = true).assertTextContains("Endet um", substring = true)
        ui.value = playing.copy(loading = true, endsAtMs = 0)
        compose.waitForIdle()
        compose.onNodeWithTag("player-ends-at", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `seeking - holding the key gets faster in steps`() {
        assertEquals(10_000L, seekStep(0))
        assertEquals(10_000L, seekStep(9))
        assertEquals(30_000L, seekStep(10))
        assertEquals(60_000L, seekStep(30))
        assertEquals(120_000L, seekStep(80))
    }

    @Test
    fun `back - the first hides the controls, the second leaves`() {
        show()
        compose.onNodeWithTag("controls").assertExists()
        back()
        compose.onNodeWithTag("controls").assertDoesNotExist()
        assertEquals(emptyList<String>(), calls)
        back()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun `skip - the button shows while the segment lasts and OK skips instead of pausing`() {
        ui.value = playing.copy(skip = SegmentKind.INTRO)
        show()
        compose.onNodeWithTag("skip").assertExists()
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
        shot("17-player-skip-intro-en")
        press(Key.DirectionCenter)
        assertEquals(listOf("skip"), calls)
        ui.value = playing.copy(skip = null, skipped = SegmentKind.RECAP)
        compose.waitForIdle()
        compose.onNodeWithTag("skip").assertDoesNotExist()
        compose.onNodeWithTag("skipped").assertExists()
    }

    @Test
    fun `skip - German labels`() {
        ui.value = playing.copy(skip = SegmentKind.OUTRO)
        show("de")
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
        shot("17-player-skip-credits-de")
    }

    @Test
    fun `next episode - the card counts down, OK plays now, Back cancels`() {
        ui.value = playing.copy(positionMs = 3_700_000, next = NextCard("Grat 1.3", "S1 E3", 7, "https://example.com/Items/e3/Images/Primary", episode = true, left = 0.7f))
        show()
        compose.onNodeWithTag("next-card").assertExists()
        compose.onNodeWithTag("next-countdown", useUnmergedTree = true).assertTextEquals("Next episode in 7 s")
        compose.onNodeWithTag("next-ring", useUnmergedTree = true).assertExists()
        shot("18-player-next-episode-en")
        press(Key.DirectionCenter)
        assertEquals(listOf("next"), calls)
        back()
        assertEquals(listOf("next", "cancel next"), calls)
    }

    @Test
    fun `next episode - German card`() {
        ui.value = playing.copy(positionMs = 3_700_000, next = NextCard("Grat 1.3", "S1 F3", 4, null, episode = true))
        show("de")
        compose.onNodeWithTag("next-countdown", useUnmergedTree = true).assertTextEquals("Nächste Folge in 4 s")
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
        shot("18-player-next-episode-de")
    }

    @Test
    fun `still watching - OK continues, Back stops, other keys do nothing`() {
        ui.value = playing.copy(playing = false, stillWatching = true, next = NextCard("Grat 1.4", "S1 E4", 0, null, episode = true))
        show()
        compose.onNodeWithTag("still-watching").assertExists()
        shot("19-player-still-watching-en")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("still true"), calls)
        back()
        assertEquals(listOf("still true", "still false"), calls)
    }

    @Test
    fun `progress - champagne, with a gap at every chapter`() {
        ui.value = playing.copy(chapters = listOf(0, 600_000, 1_800_000, 3_000_000))
        show()
        shot("13-player-controls-chapters-en")
    }

    @Test
    fun `controls - shown at first, hidden after 4 seconds while playing, kept while paused`() {
        show()
        compose.onNodeWithTag("controls").assertExists()
        compose.onNodeWithTag("player-position", useUnmergedTree = true).assertTextEquals("12:34")
        shot("13-player-controls-en")
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
        compose.onNodeWithTag("controls").assertDoesNotExist()

        press(Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(10_000)
        compose.waitForIdle()
        compose.onNodeWithTag("controls").assertExists()
        compose.onNodeWithTag("state-paused", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `info - its key opens it, back closes it first, then leaves`() {
        show(info = transcode)
        compose.onNodeWithTag("info").assertDoesNotExist()
        press(Key.Info)
        compose.onNodeWithTag("info").assertExists()
        compose.onNodeWithTag("info-Playback", useUnmergedTree = true).assertTextEquals("Transcoding")
        compose.onNodeWithTag("info-Video", useUnmergedTree = true).assertTextEquals("HEVC 3840×2160 HDR10 → H.264")
        compose.onNodeWithTag("info-Audio", useUnmergedTree = true).assertTextEquals("E-AC-3 5.1 → AAC")
        compose.onNodeWithTag("info-Bitrate", useUnmergedTree = true).assertTextEquals("up to 4.2 Mbit/s")
        compose.onNodeWithTag("info-Reason", useUnmergedTree = true).assertTextEquals("Video codec not supported, Audio codec not supported")
        compose.onNodeWithTag("info-First picture", useUnmergedTree = true).assertTextEquals("1.4 s")
        shot("14-player-info-transcode-en")
        back()
        compose.onNodeWithTag("info").assertDoesNotExist()
        assertEquals(emptyList<String>(), calls)
        back() // hides the controls
        assertEquals(emptyList<String>(), calls)
        back()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun `info - direct play in German, no reason line`() {
        show("de")
        press(Key.Info)
        compose.onNodeWithTag("info-Wiedergabe", useUnmergedTree = true).assertTextEquals("Direkt")
        compose.onNodeWithTag("info-Video", useUnmergedTree = true).assertTextEquals("H.264 1920×1080")
        compose.onNodeWithTag("info-Ton", useUnmergedTree = true).assertTextEquals("AAC 2.0")
        compose.onNodeWithTag("info-Bitrate", useUnmergedTree = true).assertTextEquals("8,2 Mbit/s")
        assertEquals(0, compose.onAllNodesWithTag("info-Grund", useUnmergedTree = true).fetchSemanticsNodes().size)
        shot("14-player-info-direct-de")
        press(Key.Info)
        compose.onNodeWithTag("info").assertDoesNotExist()
    }

    @Test
    fun `failure - says what happened and how to go back`() {
        ui.value = playing.copy(playing = false, failure = PlaybackSession.Failure.UNAVAILABLE)
        show("de")
        compose.onNodeWithTag("player-failed", useUnmergedTree = true).assertTextEquals("Dieser Film lässt sich auf diesem Fernseher nicht abspielen.")
        compose.onNodeWithTag("controls").assertDoesNotExist()
        shot("15-player-failed-de")
        back()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun `loading - dark, title and empty progress, no spinner`() {
        ui.value = playing.copy(loading = true, playing = false, positionMs = 0, durationMs = 0)
        show()
        compose.onNodeWithTag("controls").assertExists()
        shot("13-player-loading-en")
    }

    @Test
    fun `Back leaves at once while a title is still loading`() {
        ui.value = playing.copy(loading = true, playing = false, positionMs = 0, durationMs = 0)
        show()
        back()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun `time format for the controls and the resume hint`() {
        assertEquals("0:05", formatTime(5_000))
        assertEquals("12:34", formatTime(754_000))
        assertEquals("1:03:00", formatTime(3_780_000))
        assertEquals("0:00", formatTime(-1))
    }
}
