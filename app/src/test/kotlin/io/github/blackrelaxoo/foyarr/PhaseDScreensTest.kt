package io.github.blackrelaxoo.foyarr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.media3.common.text.Cue
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings
import io.github.blackrelaxoo.foyarr.core.data.settings.ProfileSettings
import io.github.blackrelaxoo.foyarr.core.data.settings.NextUpMode
import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind
import io.github.blackrelaxoo.foyarr.core.data.settings.SkipMode
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleBackground
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleEdge
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleSize
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleStyle
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.player.ChapterMark
import io.github.blackrelaxoo.foyarr.core.player.Delivery
import io.github.blackrelaxoo.foyarr.core.player.PlaybackStream
import io.github.blackrelaxoo.foyarr.core.player.SourceTrack
import io.github.blackrelaxoo.foyarr.core.player.StreamInfo
import io.github.blackrelaxoo.foyarr.core.player.SubtitleDelivery
import io.github.blackrelaxoo.foyarr.core.player.TrickplayFrame
import io.github.blackrelaxoo.foyarr.player.DisplayMode
import io.github.blackrelaxoo.foyarr.player.PlayerMenu
import io.github.blackrelaxoo.foyarr.player.PlayerPanel
import io.github.blackrelaxoo.foyarr.player.PlayerMenuActions
import io.github.blackrelaxoo.foyarr.player.PlayerMenuState
import io.github.blackrelaxoo.foyarr.player.PlayerScreen
import io.github.blackrelaxoo.foyarr.player.PlayerUi
import io.github.blackrelaxoo.foyarr.player.RefreshRate
import io.github.blackrelaxoo.foyarr.player.Subtitles
import io.github.blackrelaxoo.foyarr.player.TrickplayFrameView
import io.github.blackrelaxoo.foyarr.player.Zoom
import io.github.blackrelaxoo.foyarr.settings.SettingsScreen
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phase D: the player's options, subtitles in the person's style, settings, colours and refresh rates. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class PhaseDScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()

    private val stream = PlaybackStream(
        itemId = "e1",
        mediaSourceId = "e1",
        playSessionId = "ps",
        url = "https://example.com/Videos/e1/stream".toHttpUrl(),
        hls = false,
        runTimeTicks = 29_400_000_000,
        info = StreamInfo(Delivery.DIRECT_PLAY, "mkv", "h264", 1920, 1080, "SDR", "aac", 2, 8_000_000),
        audioTracks = listOf(
            SourceTrack(1, "English - AAC - Stereo - Default", "eng", "aac", 2, isDefault = true),
            SourceTrack(2, "Deutsch - Dolby Digital - 5.1", "ger", "ac3", 6),
        ),
        subtitleTracks = listOf(
            SourceTrack(3, "English - SUBRIP", "eng", "subrip", text = true, delivery = SubtitleDelivery.EXTERNAL),
            SourceTrack(4, "Deutsch - PGSSUB", "ger", "pgssub", forced = true, delivery = SubtitleDelivery.EMBED),
        ),
        audioIndex = 1,
        subtitleIndex = 3,
    )

    private fun lang(lang: String) {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
    }

    @Composable
    private fun Keyboard() {
        val inputMode = LocalInputModeManager.current
        remember { inputMode.requestInputMode(InputMode.Keyboard) }
    }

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

    private val style = mutableStateOf(SubtitleStyle())
    private val soundFromServer = mutableStateOf(false)

    private val panel = mutableStateOf(PlayerPanel.MORE)

    /** From the timeline to an icon of the control row. */
    private fun open(control: String) {
        press(Key.DirectionDown)
        repeat(6) { press(Key.DirectionLeft) }
        repeat(6) { if (!focused(control)) press(Key.DirectionRight) }
        press(Key.DirectionCenter)
    }

    private fun focused(tag: String) = compose.onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().isNotEmpty()

    private fun player(lang: String = "en") {
        lang(lang)
        compose.setContent {
            Keyboard()
            FoyarrTheme {
                PlayerScreen(
                    ui = PlayerUi("Grat 1.2", loading = false, failure = null, playing = true, positionMs = 754_000, durationMs = 2_940_000, subtitle = "S1 E2 · Grat"),
                    info = emptyList(),
                    onTogglePause = { calls += "toggle" },
                    onSeekTo = { calls += "seek $it" },
                    onBack = { calls += "back" },
                    surface = { controls ->
                        FakePicture()
                        Subtitles(listOf(Cue.Builder().setText("Where were you last night?").build()), style.value, raised = controls)
                    },
                    onMenuStart = { panel.value = it },
                    menu = { close ->
                        PlayerMenu(
                            start = panel.value,
                            state =
                            PlayerMenuState(
                                stream = stream,
                                chapters = listOf(ChapterMark("Opening", 0), ChapterMark(null, 600_000), ChapterMark("The ridge", 1_500_000)),
                                positionMs = 754_000,
                                speed = 1f,
                                zoom = Zoom.FIT,
                                maxBitrate = 10_000_000,
                                automaticBitrate = 10_000_000,
                                manualQuality = false,
                                style = style.value,
                                delayMs = 300,
                                soundFromServer = soundFromServer.value,
                            ),
                            actions = PlayerMenuActions(
                                audio = { calls += "audio $it" },
                                subtitle = { calls += "subtitle $it" },
                                style = { change -> style.value = change(style.value) },
                                chapter = { calls += "chapter $it" },
                                speed = { calls += "speed $it" },
                                quality = { automatic, rate -> calls += "quality $automatic $rate" },
                                soundFromServer = { on ->
                                    calls += "server sound $on"
                                    soundFromServer.value = on
                                },
                            ),
                            onClose = close,
                        )
                    },
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `audio and subtitles - opened with its icon, a track is chosen, Back returns to the icon`() {
        player()
        open("control-tracks")
        compose.onNodeWithTag("side-panel").assertExists()
        compose.onNodeWithTag("controls").assertDoesNotExist()
        compose.onNodeWithTag("audio-1").assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("audio 2"), calls)
        shot("20-player-tracks-en")
        back()
        compose.onNodeWithTag("side-panel").assertDoesNotExist()
        compose.onNodeWithTag("control-tracks").assertIsFocused()
        assertEquals(listOf("audio 2"), calls)
    }

    @Test
    fun `audio and subtitles - the subtitle style changes live beside the panel`() {
        player()
        open("control-tracks")
        compose.onNodeWithTag("menu-style").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("style-size").assertIsFocused()
        press(Key.DirectionCenter) // medium → large
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionCenter) // background none → see-through
        assertEquals(SubtitleSize.LARGE, style.value.size)
        assertEquals(SubtitleBackground.TRANSLUCENT, style.value.background)
        shot("21-player-subtitle-style-en")
        back()
        compose.onNodeWithTag("menu-style").assertIsFocused()
    }

    @Test
    fun `more - German, with speed, quality, picture, delay and chapters`() {
        player("de")
        open("control-more")
        compose.onNodeWithTag("menu-speed").assertIsFocused()
        compose.onNodeWithTag("menu-quality").assertTextEquals("Qualität: Automatisch (10 Mbit/s)")
        compose.onNodeWithTag("menu-chapters").assertExists()
        shot("20-player-more-de")
        back()
        open("control-tracks")
        compose.onNodeWithTag("menu-timing").assertTextEquals("Untertitel-Timing: +0,3 s")
        shot("20-player-tracks-de")
    }

    @Test
    fun `more - a chapter is chosen`() {
        player()
        open("control-more")
        compose.onNodeWithTag("menu-chapters").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("chapter-1").assertIsFocused()
        shot("20-player-chapters-en")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("chapter 1500000"), calls)
        compose.onNodeWithTag("control-more").assertIsFocused()
    }

    @Test
    fun `more - No sound switches to sound from the server at once, and back`() {
        player("de")
        press(Key.Menu)
        compose.onNodeWithTag("menu-no-sound").performScrollTo().assertTextEquals("Kein Ton?")
        compose.onNodeWithTag("menu-no-sound").performClick()
        compose.waitForIdle()
        assertEquals(listOf("server sound true"), calls)
        compose.onNodeWithTag("side-panel").assertDoesNotExist()
        // Opened with a key of the remote: back to the timeline.
        compose.onNodeWithTag("player").assertIsFocused()

        press(Key.Menu)
        compose.onNodeWithTag("menu-no-sound").performScrollTo().assertTextEquals("✓  Ton vom Server umgewandelt")
        shot("20-player-no-sound-de")
        compose.onNodeWithTag("menu-no-sound").performClick()
        compose.waitForIdle()
        assertEquals(listOf("server sound true", "server sound false"), calls)
    }

    private fun subtitles(name: String, style: SubtitleStyle, cues: List<Cue>) {
        compose.setContent {
            FoyarrTheme {
                Box(Modifier.fillMaxSize()) {
                    FakePicture()
                    Subtitles(cues, style)
                }
            }
        }
        compose.waitForIdle()
        shot(name)
    }

    @Test
    fun `subtitles - text in the default style, with italics kept`() {
        val italic = SpannableString("Not again.").apply { setSpan(StyleSpan(Typeface.ITALIC), 0, 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        subtitles("22-subtitles-default", SubtitleStyle(), listOf(Cue.Builder().setText("Where were you last night?").build(), Cue.Builder().setText(italic).build()))
        compose.onNodeWithTag("subtitles").assertExists()
    }

    @Test
    fun `subtitles - large, yellow, solid box, shadow, higher up, and a sign at the top`() {
        val sign = Cue.Builder().setText("RIDGE HUT 2 KM").setLine(0.1f, Cue.LINE_TYPE_FRACTION).build()
        subtitles(
            "22-subtitles-large-yellow-box",
            SubtitleStyle(size = SubtitleSize.LARGE, bottomPercent = 18, background = SubtitleBackground.SOLID, color = 0xFFFFE14D, edge = SubtitleEdge.DROP_SHADOW, bold = true),
            listOf(Cue.Builder().setText("Where were you last night?").build(), sign),
        )
    }

    @Test
    fun `subtitles - a picture subtitle (PGS) where the film puts it`() {
        val bitmap = Bitmap.createBitmap(600, 80, Bitmap.Config.ARGB_8888).also {
            val canvas = Canvas(it)
            val paint = Paint().apply { color = android.graphics.Color.WHITE; textSize = 56f; isAntiAlias = true }
            canvas.drawText("Picture subtitle", 20f, 60f, paint)
        }
        val cue = Cue.Builder().setBitmap(bitmap).setPosition(0.3f).setLine(0.82f, Cue.LINE_TYPE_FRACTION).setSize(0.4f).setBitmapHeight(0.07f).build()
        subtitles("22-subtitles-picture", SubtitleStyle(), listOf(cue))
        compose.onNodeWithTag("subtitle-picture").assertExists()
    }

    @Test
    fun `trickplay - the right picture is cut from the sheet`() {
        val sheet = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = Canvas(bitmap)
            val colours = listOf(0xFFB03030, 0xFF30B030, 0xFF3030B0, 0xFFB0B030)
            colours.forEachIndexed { i, colour ->
                canvas.drawRect((i % 2) * 320f, (i / 2) * 180f, (i % 2 + 1) * 320f, (i / 2 + 1) * 180f, Paint().apply { color = colour.toInt() })
            }
        }
        compose.setContent {
            FoyarrTheme {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    TrickplayFrameView(sheet.asImageBitmap(), TrickplayFrame(0, 1, 1, 2, 2, 320, 180))
                }
            }
        }
        compose.waitForIdle()
        shot("23-trickplay-frame")
    }

    private val settings = mutableStateOf(ProfileSettings())
    private val device = mutableStateOf(DeviceSettings())

    private fun settingsScreen(lang: String) {
        lang(lang)
        compose.setContent {
            Keyboard()
            FoyarrTheme {
                SettingsScreen(
                    device = device.value,
                    profile = settings.value,
                    changeDevice = { change -> device.value = change(device.value) },
                    changeProfile = { change -> settings.value = change(settings.value) },
                    onBack = { calls += "back" },
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `settings - quality, refresh rate, skipping and subtitles with a live preview`() {
        settingsScreen("en")
        compose.onNodeWithTag("setting-reduce-motion").assertIsFocused()
        compose.onNodeWithTag("setting-quality-home-value", useUnmergedTree = true).assertTextEquals("No limit")
        compose.onNodeWithTag("setting-quality-away-value", useUnmergedTree = true).assertTextEquals("10 Mbit/s")
        compose.onNodeWithTag("subtitle-preview").assertExists()
        shot("24-settings-en")
        repeat(8) { press(Key.DirectionDown) }
        compose.onNodeWithTag("setting-refresh-rate-value", useUnmergedTree = true).assertTextEquals("Off")
        compose.onNodeWithTag("setting-seek-length").assertIsFocused()
        compose.onNodeWithTag("setting-seek-length-value", useUnmergedTree = true).assertTextEquals("10 s")
        press(Key.DirectionCenter)
        assertEquals(15, device.value.seekSeconds)
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag("setting-next-up-value", useUnmergedTree = true).assertTextEquals("Card with picture")
        press(Key.DirectionCenter)
        compose.onNodeWithTag("setting-next-up-value", useUnmergedTree = true).assertTextEquals("Small card")
        assertEquals(NextUpMode.MINIMAL, settings.value.nextUp)
        repeat(3) { press(Key.DirectionDown) } // after a film, credits card, audio delay
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag("setting-cinema-mode-value", useUnmergedTree = true).assertTextEquals("On")
        press(Key.DirectionDown)
        compose.onNodeWithTag("setting-video-player-value", useUnmergedTree = true).assertTextEquals("Foyarr")
        press(Key.DirectionDown)
        compose.onNodeWithTag("setting-advanced-value", useUnmergedTree = true).assertTextEquals("Automatic")
        press(Key.DirectionDown)
        compose.onNodeWithTag("setting-skip-intro").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(SkipMode.AUTO, settings.value.skipMode(SegmentKind.INTRO))
        press(Key.DirectionCenter)
        assertEquals(SkipMode.NEVER, settings.value.skipMode(SegmentKind.INTRO))
    }

    @Test
    fun `settings - German`() {
        settings.value = ProfileSettings(subtitles = SubtitleStyle(size = SubtitleSize.LARGE, background = SubtitleBackground.TRANSLUCENT))
        settingsScreen("de")
        compose.onNodeWithTag("setting-quality-away-value", useUnmergedTree = true).assertTextEquals("10 Mbit/s")
        shot("24-settings-de")
        repeat(4) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)
        assertEquals(40_000_000, device.value.homeBitrate)
    }

    @Test
    fun `refresh rate - same size, the lowest whole multiple of the frame rate`() {
        val modes = listOf(
            DisplayMode(1, 3840, 2160, 60f),
            DisplayMode(2, 3840, 2160, 59.94f),
            DisplayMode(3, 3840, 2160, 23.976f),
            DisplayMode(4, 3840, 2160, 24f),
            DisplayMode(5, 3840, 2160, 50f),
            DisplayMode(6, 1920, 1080, 23.976f),
        )
        val current = modes.first()
        assertEquals(3, RefreshRate.pick(modes, current, 23.976f)?.id)
        assertEquals(4, RefreshRate.pick(modes, current, 24f)?.id)
        assertEquals(5, RefreshRate.pick(modes, current, 25f)?.id)
        assertEquals(2, RefreshRate.pick(modes, current, 29.97f)?.id)
        assertNull(RefreshRate.pick(listOf(DisplayMode(1, 1920, 1080, 60f)), DisplayMode(1, 1920, 1080, 60f), 23.976f))
    }
}
