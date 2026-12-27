package io.github.blackrelaxoo.foyarr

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
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import io.github.blackrelaxoo.foyarr.core.player.ChapterMark
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.TrackFacts
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleStyle
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.player.AudioOutput
import io.github.blackrelaxoo.foyarr.core.player.CastMember
import io.github.blackrelaxoo.foyarr.core.player.Delivery
import io.github.blackrelaxoo.foyarr.core.player.PlaybackStream
import io.github.blackrelaxoo.foyarr.core.player.RemoteSubtitle
import io.github.blackrelaxoo.foyarr.core.player.SourceTrack
import io.github.blackrelaxoo.foyarr.core.player.StreamInfo
import io.github.blackrelaxoo.foyarr.player.CreditsInfo
import io.github.blackrelaxoo.foyarr.player.FindSubtitles
import io.github.blackrelaxoo.foyarr.player.PanelHost
import io.github.blackrelaxoo.foyarr.player.PlayerPanel
import io.github.blackrelaxoo.foyarr.player.NextCard
import io.github.blackrelaxoo.foyarr.player.PlayerMenu
import io.github.blackrelaxoo.foyarr.player.PlayerMenuActions
import io.github.blackrelaxoo.foyarr.player.PlayerMenuState
import io.github.blackrelaxoo.foyarr.player.PlayerScreen
import io.github.blackrelaxoo.foyarr.player.PlayerUi
import io.github.blackrelaxoo.foyarr.player.SeasonPanel
import io.github.blackrelaxoo.foyarr.player.SeasonPanelState
import io.github.blackrelaxoo.foyarr.player.SleepTimer
import io.github.blackrelaxoo.foyarr.player.Zoom
import io.github.blackrelaxoo.foyarr.player.findLanguages
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Milestone 4, phase B: the new parts of the player. On the JVM, not on a TV. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class PlayerExtrasScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private val stream = PlaybackStream(
        "e2", "s", "p", "https://example.com/Videos/1/stream".toHttpUrl(), true, null,
        StreamInfo(Delivery.TRANSCODE, "ts", "h264", 1920, 1080, "SDR", "dts", 6, 8_000_000, targetAudioCodec = "ac3"),
        audioTracks = listOf(
            SourceTrack(1, "x", "ger", "dts", 6, isDefault = true, facts = TrackFacts("ger", "dts", "DTS-HD MA", 6, isDefault = true)),
            SourceTrack(2, "x", "eng", "eac3", 6, facts = TrackFacts("eng", "eac3", null, 6, atmos = true)),
            SourceTrack(3, "x", "eng", "aac", 2, facts = TrackFacts("eng", "aac", null, 2, commentary = true)),
        ),
        subtitleTracks = listOf(
            SourceTrack(4, "x", "ger", "subrip", forced = true, facts = TrackFacts("ger", "subrip", forced = true)),
            SourceTrack(5, "x", "ger", "subrip", facts = TrackFacts("ger", "subrip", title = "Teil A")),
            SourceTrack(6, "x", "ger", "subrip", facts = TrackFacts("ger", "subrip", title = "Teil B")),
        ),
        audioIndex = 1,
    )
    private val state = mutableStateOf(
        PlayerMenuState(stream, emptyList(), 0, 1f, Zoom.FIT, null, null, false, SubtitleStyle(), 0, sleep = null, episode = true, nowMs = 0, audioOutput = AudioOutput.HDMI, find = FindSubtitles(listOf("deu", "eng"))),
    )
    private val actions = PlayerMenuActions(
        audio = { calls += "audio $it"; state.value = state.value.copy(stream = state.value.stream?.copy(audioIndex = it)) },
        subtitle = { calls += "subtitle $it"; state.value = state.value.copy(stream = state.value.stream?.copy(subtitleIndex = it)) },
        sleep = { calls += "sleep ${it?.afterEpisode}"; state.value = state.value.copy(sleep = it) },
        audioDelay = { calls += "delay $it"; state.value = state.value.copy(audioDelayMs = it) },
        sayAgain = { calls += "again" },
        find = { calls += "find $it"; state.value = state.value.copy(find = state.value.find!!.copy(language = it)) },
        download = { calls += "download ${it.id}" },
    )

    private fun show(lang: String = "en", content: @Composable () -> Unit) {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            FoyarrTheme { Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF2F4F6F), Color(0xFF8A6420), Color(0xFF1B1B1B))))) { content() } }
        }
        compose.waitForIdle()
    }

    private fun menu(lang: String = "en", start: PlayerPanel = PlayerPanel.MORE) =
        panel(lang) { PlayerMenu(state.value, actions, onClose = { calls += "close" }, start = start, episodes = { Box(Modifier.fillMaxSize()) }) }

    private fun panel(lang: String = "en", content: @Composable () -> Unit) = show(lang) { Box(Modifier.fillMaxSize()) { PanelHost(open = true, content = content) } }

    private fun click(tag: String) {
        compose.onNodeWithTag(tag).also { runCatching { it.performScrollTo() } }.performClick()
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun focusedIn(tag: String) = compose.onNodeWithTag(tag).assertIsFocused()

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private val images = Images(ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()) { _, _, _ -> null }
    private fun season(n: Int) = MediaItem("s$n", "Staffel $n", ItemKind.SEASON, seasonNumber = n)
    private fun episode(n: Int, season: Int = 1) = MediaItem(
        "e$n", listOf("Ebbe", "Flut", "Sturm", "Nebel", "Licht")[(n - 1) % 5], ItemKind.EPISODE, seasonNumber = season, episodeNumber = n,
        runTimeTicks = 30_000_000_000, played = n == 1, positionTicks = if (n == 3) 12_000_000_000 else 0,
    )

    @Test
    fun `audio and subtitles - both at once, with the format and what the server makes of it`() {
        menu(start = PlayerPanel.TRACKS)
        compose.onNodeWithText("German · DTS-HD MA 5.1 · Default → converted to Dolby Digital", substring = true).assertExists()
        compose.onNodeWithText("English · Dolby Digital Plus Atmos 5.1").assertExists()
        compose.onNodeWithTag("audio-1").assertIsFocused()
        shot("70-player-tracks-en")
    }

    @Test
    fun `audio and subtitles - forced marked, two of the same kind told apart, in German`() {
        menu("de", PlayerPanel.SUBTITLES)
        compose.onNodeWithTag("subtitle-off").assertIsFocused()
        compose.onNodeWithText("Deutsch · Erzwungen · SRT").assertExists()
        compose.onNodeWithText("Deutsch · SRT · Teil A").assertExists()
        compose.onNodeWithText("Deutsch · SRT · Teil B").assertExists()
        shot("70-player-tracks-de")
    }

    @Test
    fun `audio and subtitles - the arrows go between the columns and to the lines below, and never out`() {
        state.value = state.value.copy(stream = stream.copy(audioIndex = 2, subtitleIndex = 5))
        menu(start = PlayerPanel.TRACKS)
        compose.onNodeWithTag("audio-2").assertIsFocused()
        press(Key.DirectionRight)
        // What is chosen there, not what happens to be beside it.
        compose.onNodeWithTag("subtitle-5").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("subtitle-5").assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        compose.onNodeWithTag("subtitle-off").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithTag("audio-2").assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag("menu-say-again").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("menu-find-subtitles").assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag("menu-timing").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithTag("menu-style").assertIsFocused()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun `audio and subtitles - a choice counts at once, the panel and the focus stay`() {
        menu(start = PlayerPanel.TRACKS)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("audio 2", "subtitle 5"), calls)
        compose.onNodeWithTag("subtitle-5").assertIsFocused().assertTextContains("✓", substring = true)
        compose.pressBack()
        assertEquals("close", calls.last())
    }

    @Test
    fun `audio and subtitles - many tracks scroll, the lines below stay`() {
        val many = (10..40).map { SourceTrack(it, "x", "ger", "subrip", facts = TrackFacts("ger", "subrip", title = "Teil $it")) }
        state.value = state.value.copy(stream = stream.copy(subtitleTracks = many, subtitleIndex = 38))
        menu("de", PlayerPanel.SUBTITLES)
        compose.onNodeWithTag("subtitle-38").assertIsFocused().assertIsDisplayed()
        compose.onNodeWithTag("menu-say-again").assertIsDisplayed()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithTag("subtitle-40").assertIsFocused().assertIsDisplayed()
        press(Key.DirectionDown)
        compose.onNodeWithTag("menu-find-subtitles").assertIsFocused()
        shot("70-player-tracks-many-de")
    }

    @Test
    fun `audio delay - ten and fifty at a time while watching, zero again`() {
        menu("de")
        click("menu-audio-delay")
        click("audio-delay10")
        click("audio-delay50")
        click("audio-delay-10")
        assertEquals(listOf("delay 10", "delay 60", "delay 50"), calls)
        shot("71-player-audio-delay-de")
        click("audio-delay-reset")
        assertEquals("delay 0", calls.last())
    }

    @Test
    fun `options - Back from every page returns to its line`() {
        state.value = state.value.copy(chapters = listOf(ChapterMark("Opening", 0), ChapterMark(null, 600_000)))
        val start = mutableStateOf(PlayerPanel.TRACKS)
        panel { PlayerMenu(state.value, actions, onClose = { calls += "close" }, start = start.value) }
        fun thereAndBack(lines: List<String>) = lines.forEach { line ->
            click(line)
            compose.onNodeWithTag(line).assertDoesNotExist()
            compose.pressBack()
            compose.onNodeWithTag(line).assertIsFocused().assertIsDisplayed()
        }
        thereAndBack(listOf("menu-find-subtitles", "menu-style", "menu-timing"))
        start.value = PlayerPanel.MORE
        compose.waitForIdle()
        thereAndBack(listOf("menu-speed", "menu-quality", "menu-zoom", "menu-audio-delay", "menu-sleep", "menu-chapters"))
        assertEquals(emptyList<String>(), calls)
        compose.pressBack()
        assertEquals(listOf("close"), calls)
    }

    @Test
    fun `stop after this episode - one line, on and off`() {
        menu()
        click("menu-stop-after")
        assertEquals(SleepTimer(afterEpisode = true), state.value.sleep)
        click("menu-stop-after")
        assertEquals(null, state.value.sleep)
    }

    @Test
    fun `find subtitles - language, searching, results, download, Back to the languages`() {
        menu(start = PlayerPanel.TRACKS)
        click("menu-find-subtitles")
        click("find-deu")
        assertEquals(listOf("find deu"), calls)
        compose.onNodeWithText("Searching in German …").assertExists()
        compose.onNodeWithTag("found-other").assertIsFocused()
        shot("72-player-find-searching-en")
        state.value = state.value.copy(
            find = FindSubtitles(listOf("deu", "eng"), "deu", listOf(RemoteSubtitle("r1", "Film.2025.1080p.BluRay", "Open Subtitles", "srt", 12, exact = true), RemoteSubtitle("r2", "Film.2025.WEB", "Open Subtitles", "srt", 3, machine = true))),
        )
        compose.waitForIdle()
        compose.onNodeWithTag("found-0").assertIsFocused()
        shot("72-player-find-found-en")
        compose.pressBack()
        compose.onNodeWithTag("find-deu").assertExists()
        click("find-deu")
        click("found-0")
        assertEquals("download r1", calls.last { it.startsWith("download") })
    }

    @Test
    fun `find subtitles - not offered without a provider or permission`() {
        state.value = state.value.copy(find = null)
        menu(start = PlayerPanel.TRACKS)
        compose.onNodeWithTag("menu-find-subtitles").assertDoesNotExist()
    }

    @Test
    fun `season overview - the running episode has the focus, another season with Up, OK plays, Back closes`() {
        val panel = mutableStateOf(SeasonPanelState(listOf(season(1), season(2)), mapOf("s1" to (1..5).map(::episode)), playing = "e2", playingSeason = 1))
        panel("de") { SeasonPanel(panel.value, images, onSeason = { calls += "season ${it.id}" }, onPlay = { calls += "play ${it.id}" }, onClose = { calls += "close" }) }
        focusedIn("panel-episode-2")
        shot("73-player-season-overview-de")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("season s1", "play e3"), calls)
        repeat(3) { press(Key.DirectionUp) }
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals("season s2", calls.last())
        panel.value = panel.value.copy(episodes = panel.value.episodes + ("s2" to listOf(episode(6, 2))))
        compose.waitForIdle()
        compose.onNodeWithTag("panel-season-2").assertIsFocused()
        press(Key.DirectionDown)
        focusedIn("panel-episode-6")
        compose.pressBack()
        assertEquals("close", calls.last())
    }

    @Test
    fun `credits - the card, and Back hides it before leaving`() {
        val ui = mutableStateOf(
            PlayerUi(
                "Perihel", loading = false, failure = null, playing = true, positionMs = 5_000_000, durationMs = 5_400_000,
                credits = CreditsInfo(listOf(CastMember("Ada Example", "Captain Mira"), CastMember("Ben Example", "Jon")), listOf("Cleo Example"), listOf("Dana Example"), next = "S1 F3 · Sturm"),
                next = null,
            ),
        )
        show {
            PlayerScreen(
                ui = ui.value, info = emptyList(), onTogglePause = {}, onSeekTo = {}, onBack = { calls += "back" }, surface = {},
                onHideCredits = { calls += "hide"; ui.value = ui.value.copy(credits = null) },
            )
        }
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithTag("credits-card").assertExists()
        shot("74-player-credits-en")
        compose.pressBack()
        compose.pressBack()
        assertEquals(listOf("hide", "back"), calls)
        ui.value = ui.value.copy(next = NextCard("Perihel 2", null, 14, null, episode = false, reason = "Next in “Perihel” in 14 s"))
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        shot("75-player-after-film-en")
    }

    @Test
    fun `seen before - asks with the next new episode, once per series`() {
        AppOnFakeServer(compose).use { app ->
            app.addProfile("alex")
            app.jellyfin.addSeries("Grat", seasons = 1, episodes = 3)
            app.jellyfin.episodes("Grat").take(2).forEach { e -> app.jellyfin.setData("alex", e.name) { it.copy(played = true) } }
            val profile = app.container.profiles.profiles.value.first()
            val first = app.jellyfin.episodes("Grat").first()
            val model = AppViewModel(app.container)
            compose.setContent { FoyarrTheme { io.github.blackrelaxoo.foyarr.player.PlayerRoute(app.container, model, profile, PlayRequest(first.id, first.name, 0, seenSeries = first.seriesId)) } }
            app.waitFor("watched-already")
            compose.onNodeWithText("Continue with S1 E3").assertExists()
            compose.onNodeWithTag("watched-continue").assertIsFocused()
            app.shot("76-player-seen-before-en")
        }
    }

    @Test
    fun `languages to search - the app's, the spoken one, English, each once`() {
        assertEquals(listOf("deu", "eng"), findLanguages("de", stream))
        assertEquals(listOf("fra", "eng"), findLanguages("fr", null))
    }
}
