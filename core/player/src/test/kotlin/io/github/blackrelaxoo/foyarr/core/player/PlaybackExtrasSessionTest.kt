package io.github.blackrelaxoo.foyarr.core.player

import android.os.Looper
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jellyfin.sdk.model.api.DeviceProfile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** "What did they say?" (W13), chapters (W14), downloaded subtitles (W12) and the suggestion after a film (W21) in the session. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@ConscryptMode(ConscryptMode.Mode.OFF)
class PlaybackExtrasSessionTest {
    /** Stands in for ExoPlayer: a position to set, and the last track choice. */
    private var position = 0L
    private var parameters: TrackSelectionParameters = TrackSelectionParameters.DEFAULT
    private val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExoPlayer::class.java)) { _, method, args ->
        when (method.name) {
            "getCurrentPosition" -> position
            "getDuration" -> 3_600_000L
            "seekTo" -> { position = args.last() as Long; null }
            "getPlayWhenReady" -> true
            "getCurrentTracks" -> Tracks.EMPTY
            "getTrackSelectionParameters" -> parameters
            "setTrackSelectionParameters" -> { parameters = args[0] as TrackSelectionParameters; null }
            "getPlaybackParameters" -> PlaybackParameters.DEFAULT
            "getPlaybackState" -> Player.STATE_READY
            "hashCode" -> 1
            "equals" -> false
            else -> when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                Float::class.javaPrimitiveType -> 1f
                else -> null
            }
        }
    } as ExoPlayer

    private val url = "https://example.com/Videos/1/1/Subtitles/3/0/Stream.srt".toHttpUrl()
    private fun text(index: Int, language: String, forced: Boolean = false) =
        SourceTrack(index, language, language, "srt", forced = forced, external = true, text = true, delivery = SubtitleDelivery.EXTERNAL, deliveryUrl = url)
    private var subtitles = listOf(text(3, "eng"), text(4, "ger", forced = true), text(5, "ger"))
    private var chapters = listOf(0L, 600_000L, 1_200_000L).map { ChapterMark(null, it) }
    private var suggested = 0

    /** The subtitle in every report: Jellyfin remembers it for the next time. */
    private val reported = mutableListOf<Int?>()

    private val api = object : PlaybackApi {
        override suspend fun open(itemId: String, startPositionMs: Long, profile: DeviceProfile, options: PlayOptions) = PlaybackStream(
            itemId, "s", "p", "https://example.com/Videos/1/stream".toHttpUrl(), false, null,
            StreamInfo(Delivery.DIRECT_PLAY, "mkv", "h264", 1920, 1080, "SDR", "ac3", 6, 8_000_000),
            audioTracks = listOf(SourceTrack(1, "Deutsch", "ger", "ac3", 6)), subtitleTracks = subtitles, audioIndex = 1,
            subtitleIndex = options.subtitleIndex?.takeIf { it >= 0 },
        )
        override suspend fun reportStart(stream: PlaybackStream, positionMs: Long, paused: Boolean) = true.also { reported += stream.subtitleIndex }
        override suspend fun reportProgress(stream: PlaybackStream, positionMs: Long, paused: Boolean) = true.also { reported += stream.subtitleIndex }
        override suspend fun reportStopped(stream: PlaybackStream, positionMs: Long) = true.also { reported += stream.subtitleIndex }
        override suspend fun extras(itemId: String) = PlaybackExtras(chapters = chapters, movie = true, name = if (itemId == "film") null else "Titel $itemId")
    }
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val session = PlaybackSession(player, api, { TestCaps.oldBox }, scope, scope, afterFilm = { suggested++; NextEpisode("next", "Teil 2", null, null, null) })

    @After
    fun tearDown() = scope.cancel()

    private fun until(what: String, condition: () -> Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            if (condition()) return
            Thread.sleep(5)
        }
        error("Never happened: $what")
    }

    private val shown get() = (session.state.value as? PlaybackSession.State.Playing)?.stream?.subtitleIndex

    private fun play() {
        session.start("film", 0)
        until("playing") { session.state.value is PlaybackSession.State.Playing && session.extras.value.next != null }
    }

    @Test
    fun `what did they say - back 10 s with full subtitles in the spoken language, off again afterwards`() {
        play()
        position = 100_000
        assertTrue(session.sayAgain(listOf("eng")))
        assertEquals(90_000L, position)
        assertEquals(5, shown)
        position = 101_000
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        assertEquals(5, shown)
        // Pressed again while they show: further back, still the same subtitles.
        assertTrue(session.sayAgain())
        assertEquals(91_000L, position)
        assertEquals(5, shown)
        position = 104_000
        until("subtitles off") { shown == null }
    }

    @Test
    fun `what did they say - jumping away ends it, a choice made meanwhile stays, and none is said`() {
        play()
        position = 100_000
        session.sayAgain()
        position = 500_000
        until("subtitles off") { shown == null }
        session.sayAgain()
        session.selectSubtitle(3)
        position = 900_000
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        assertEquals(3, shown)
        // Subtitles on already: only goes back.
        assertTrue(session.sayAgain())
        assertEquals(890_000L, position)
        assertEquals(3, shown)
        session.selectSubtitle(null)
        subtitles = emptyList()
    }

    @Test
    fun `what did they say - with only the forced lines on, full subtitles for the part, then the forced lines again`() {
        play()
        session.selectSubtitle(4)
        position = 100_000
        assertTrue(session.sayAgain())
        assertEquals(5, shown)
        assertEquals(4, session.chosenSubtitle)
        position = 102_000
        until("forced lines again") { shown == 4 }
    }

    @Test
    fun `what did they say - pressed again it stays on until the place of the first press, then off`() {
        play()
        position = 100_000
        session.sayAgain()
        position = 92_000
        session.sayAgain()
        assertEquals(82_000L, position)
        position = 99_000
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        assertEquals(5, shown)
        position = 101_500
        until("subtitles off") { shown == null }
    }

    @Test
    fun `what did they say - Jellyfin never hears of the subtitles, so the next time starts without`() {
        play()
        position = 100_000
        session.sayAgain()
        assertEquals(5, shown)
        assertNull(session.chosenSubtitle)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(30))
        // Leaving in the middle of the replayed part.
        session.stop()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
        assertTrue(reported.size > 4)
        assertEquals(setOf<Int?>(null), reported.toSet())
    }

    @Test
    fun `what did they say - choosing the track that shows keeps it, choosing off ends it`() {
        play()
        position = 100_000
        session.sayAgain()
        session.selectSubtitle(5)
        assertEquals(5, session.chosenSubtitle)
        position = 200_000
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        assertEquals(5, shown)
        session.selectSubtitle(null)
        session.sayAgain()
        session.selectSubtitle(null)
        assertNull(shown)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        assertNull(shown)
    }

    @Test
    fun `what did they say - a new stream meanwhile comes without the subtitles`() {
        play()
        position = 100_000
        session.sayAgain()
        session.setMaxBitrate(4_000_000)
        until("new stream") { shown == null }
        assertNull(session.chosenSubtitle)
    }

    @Test
    fun `what did they say - no subtitles the player can show, still goes back`() {
        subtitles = listOf(SourceTrack(3, "x", "fra", "srt", delivery = SubtitleDelivery.EXTERNAL, deliveryUrl = url))
        play()
        position = 60_000
        assertFalse(session.sayAgain(listOf("eng")))
        assertEquals(50_000L, position)
        assertNull(shown)
    }

    @Test
    fun `chapters - forward to the next, back to the start of this one, then the one before`() {
        play()
        position = 650_000
        assertTrue(session.nextChapter())
        assertEquals(1_200_000L, position)
        assertFalse(session.nextChapter())
        position = 1_210_000
        assertTrue(session.previousChapter())
        assertEquals(1_200_000L, position)
        assertTrue(session.previousChapter())
        assertEquals(600_000L, position)
    }

    @Test
    fun `after a film the suggestion loads, a queued title goes first`() {
        play()
        assertEquals("Teil 2", session.extras.value.next?.name)
        assertEquals(1, suggested)
    }

    @Test
    fun `a title put next from another device takes the place of the suggestion, also before that has loaded`() {
        play()
        session.setNext("a")
        until("a follows") { session.extras.value.next == NextEpisode("a", "Titel a", null, null, null) }
        session.setNext("b")
        until("b follows") { session.extras.value.next?.itemId == "b" }
        // A new title starts with what is queued for it, here nothing.
        session.start("film", 0)
        until("the suggestion again") { session.extras.value.next?.itemId == "next" }
        session.start("film", 0)
        session.setNext("c")
        until("c follows") { session.extras.value.next?.itemId == "c" }
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3))
        assertEquals("c", session.extras.value.next?.itemId)
    }

    @Test
    fun `a downloaded subtitle shows as soon as the server knows it`() {
        play()
        val result = scope.async { session.showDownloadedSubtitle() }
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3))
        assertFalse(result.isCompleted)
        subtitles = subtitles + text(6, "fra")
        until("new subtitle") { shown == 6 }
    }
}
