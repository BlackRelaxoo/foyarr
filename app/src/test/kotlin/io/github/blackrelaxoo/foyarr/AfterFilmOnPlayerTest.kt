package io.github.blackrelaxoo.foyarr

import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind
import io.github.blackrelaxoo.foyarr.core.data.settings.SkipMode
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.player.PlayerRoute
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin.Item
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TalkClip
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowMediaCodecList

/**
 * The end of a film in the real player route with the real ExoPlayer and a server: the credits card,
 * then the suggestion, then the film it suggested. For films with and without a credits segment, in
 * a film series (a Jellyfin collection) and not in one (device test of 0.4.0-alpha.2).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class AfterFilmOnPlayerTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val film = "af000000000000000000000000000001"
    private val second = "af000000000000000000000000000002"
    private val similar = "af000000000000000000000000000003"

    /** A box that decodes H.264 and AAC, so the server sends the film as it is. */
    @Before
    fun decoders() {
        fun add(name: String, format: MediaFormat) {
            val type = format.getString(MediaFormat.KEY_MIME)!!
            val video = type.startsWith("video/")
            val caps = MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder().setMediaFormat(format)
            if (video) {
                caps.setColorFormats(intArrayOf(CodecCapabilities.COLOR_FormatYUV420Flexible))
                    .setProfileLevels(arrayOf(CodecProfileLevel().apply { profile = CodecProfileLevel.AVCProfileHigh; level = CodecProfileLevel.AVCLevel51 }))
            }
            ShadowMediaCodecList.addCodec(MediaCodecInfoBuilder.newBuilder().setName(name).setCapabilities(caps.build()).build())
        }
        add("test.avc.decoder", MediaFormat.createVideoFormat("video/avc", 1920, 1080))
        add("test.aac.decoder", MediaFormat.createAudioFormat("audio/mp4a-latm", 48_000, 2))
    }

    @After
    fun noDecoders() = ShadowMediaCodecList.reset()

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun says(text: String) = compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** The player runs on Android's clock, the screen on Compose's: both go on together. */
    private fun until(what: String, condition: () -> Boolean) {
        repeat(2_000) {
            if (condition()) return
            shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(50)
            Thread.sleep(2)
        }
        error("never: $what")
    }

    private fun end(segment: Boolean, series: Boolean, mode: SkipMode = SkipMode.ASK, startMs: Long, cast: Boolean = true, block: AppOnFakeServer.(AppViewModel) -> Unit) {
        AppOnFakeServer(compose).use { app ->
            app.jellyfin.items.clear()
            val credits = if (segment) listOf(FakeJellyfin.Segment("Outro", 1_900_000_000, TalkClip.RUNTIME_TICKS)) else emptyList()
            val people = if (!cast) emptyList() else listOf(FakeJellyfin.Credit("af0000000000000000000000000000f1", "Ida Holm", "Actor"))
            TalkClip.add(app.jellyfin, Item(film, "Perihel", year = 2001, genres = listOf("Drama"), people = people, segments = credits, libraryId = FakeJellyfin.FILMS_LIBRARY))
            TalkClip.add(app.jellyfin, Item(second, "Perihel II", year = 2004, genres = listOf("Western"), libraryId = FakeJellyfin.FILMS_LIBRARY))
            TalkClip.add(app.jellyfin, Item(similar, "Nordlicht", year = 2010, genres = listOf("Drama"), libraryId = FakeJellyfin.FILMS_LIBRARY))
            if (series) app.jellyfin.addCollection("Perihel-Reihe", listOf(film, second))
            app.addProfile("alex")
            val profile = app.container.profiles.profiles.value.first()
            app.container.settings.updateProfile(profile.id) { it.copy(skip = it.skip + (SegmentKind.OUTRO to mode)) }
            val model = AppViewModel(app.container)
            compose.setContent {
                val input = LocalInputModeManager.current
                remember { input.requestInputMode(InputMode.Keyboard) }
                FoyarrTheme { PlayerRoute(app.container, model, profile, PlayRequest(film, "Perihel", startMs)) }
            }
            app.block(model)
        }
    }

    private val AppViewModel.playing get() = (destination.value as? Destination.Player)?.request?.itemId

    private fun toTheEnd(segment: Boolean, series: Boolean) = end(segment, series, startMs = if (segment) 183_000 else 203_000) { model ->
        until("the credits card") { has("credits-card") }
        assertFalse("credits first, the suggestion later", has("next-card"))
        assertTrue(says("Ida Holm"))
        // The button to skip them only where the server knows them.
        assertEquals(segment, has("skip"))
        until("the suggestion") { has("next-card") }
        assertTrue("side by side", has("credits-card"))
        assertTrue(says(if (series) "Next in Perihel-Reihe" else "Because you watched Perihel"))
        until("the suggested film") { model.playing != null }
        assertEquals(if (series) second else similar, model.playing)
        assertTrue(model.suggestedAlone)
    }

    @Test fun `credits segment, film series`() = toTheEnd(segment = true, series = true)

    @Test fun `credits segment, no film series`() = toTheEnd(segment = true, series = false)

    @Test fun `no credits segment, film series`() = toTheEnd(segment = false, series = true)

    @Test fun `no credits segment, no film series`() = toTheEnd(segment = false, series = false)

    @Test
    fun `credits skipped with OK - the suggestion shows and can be refused`() = end(segment = true, series = true, startMs = 183_000) { model ->
        until("the skip button") { has("skip") }
        press(Key.DirectionCenter)
        until("the suggestion") { has("next-card") }
        assertEquals("not started at once", null, model.playing)
        back()
        until("no suggestion") { !has("next-card") }
        assertEquals(null, model.playing)
    }

    @Test
    fun `credits skipped automatically - the suggestion shows before anything starts`() = end(segment = true, series = false, mode = SkipMode.AUTO, startMs = 183_000) { model ->
        until("the suggestion") {
            check(model.playing == null) { "started without its card" }
            has("next-card")
        }
        until("the suggested film") { model.playing != null }
        assertEquals(similar, model.playing)
    }

    @Test
    fun `nobody known for the film - the card still says what comes next`() = end(segment = false, series = true, startMs = 203_000, cast = false) {
        until("the credits card") { has("credits-card") }
        assertTrue(says("Perihel II"))
    }
}
