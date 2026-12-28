package io.github.blackrelaxoo.foyarr

import android.content.Context
import android.media.AudioManager
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.player.music.QueuePlayer
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin.Item
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeLiveTv
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeMusic
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TalkClip
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
 * The TV under the control of the Jellyfin dashboard and other apps: the whole app with the real
 * player, a real WebSocket, and the messages Jellyfin 12 sends.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class RemoteControlTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val film = "af000000000000000000000000000001"
    private val second = "af000000000000000000000000000002"
    private val third = "af000000000000000000000000000003"
    private val jellyfin = FakeJellyfin()
    private val remote = jellyfin.remote
    private val fake = AppOnFakeServer(compose, jellyfin)
    private val container = fake.container
    private lateinit var profile: Profile
    private val user get() = profile.id
    private val app get() = ViewModelProvider(compose.activity)[AppViewModel::class.java]
    private val audio = ApplicationProvider.getApplicationContext<Context>().getSystemService(AudioManager::class.java)

    @Before
    fun library() {
        fun decoder(name: String, format: MediaFormat, video: Boolean) {
            val caps = MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder().setMediaFormat(format)
            if (video) {
                caps.setColorFormats(intArrayOf(CodecCapabilities.COLOR_FormatYUV420Flexible))
                    .setProfileLevels(arrayOf(CodecProfileLevel().apply { profile = CodecProfileLevel.AVCProfileHigh; level = CodecProfileLevel.AVCLevel51 }))
            }
            ShadowMediaCodecList.addCodec(MediaCodecInfoBuilder.newBuilder().setName(name).setCapabilities(caps.build()).build())
        }
        decoder("test.avc.decoder", MediaFormat.createVideoFormat("video/avc", 1920, 1080), video = true)
        decoder("test.aac.decoder", MediaFormat.createAudioFormat("audio/mp4a-latm", 48_000, 2), video = false)
        jellyfin.items.clear()
        listOf(film to "Perihel", second to "Nordlicht", third to "Die lange Nacht").forEach { (id, name) ->
            TalkClip.add(jellyfin, Item(id, name, year = 2001, genres = listOf("Drama"), libraryId = FakeJellyfin.FILMS_LIBRARY))
        }
        profile = fake.addProfile("demo")
        container.settings.updateProfile(profile.id) { it.copy(afterFilm = false, cinemaMode = false) }
    }

    @After
    fun close() {
        compose.runOnUiThread { container.stopMusic() }
        ShadowMediaCodecList.reset()
        fake.close()
    }

    /** The player runs on Android's clock, the screen on Compose's: both go on together. */
    private fun until(what: String, condition: () -> Boolean) {
        repeat(1_500) {
            if (condition()) return
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(20)
            Thread.sleep(2)
        }
        error("never: $what")
    }

    /** Long enough for a message to arrive and be dealt with. */
    private fun settle() = repeat(40) {
        shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(20)
        Thread.sleep(5)
    }

    private fun connected(id: String = user) = until("connected") { remote.open(id) != null && remote.capabilities.any { it.first == id } }

    private fun start() {
        fake.show()
        connected()
    }

    private val playing get() = (app.destination.value as? Destination.Player)?.request
    private val now get() = container.nowPlaying.value
    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun says(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** What the server was told last about what plays. */
    private fun reported(name: String): String? = jellyfin.reports.lastOrNull { it.kind == "Progress" }?.let { Json.parseToJsonElement(it.body).jsonObject[name]?.jsonPrimitive?.contentOrNull }

    @Test
    fun `a film from the dashboard - play, pause, seek, tracks, stop`() {
        start()
        remote.play(user, listOf(film), startTicks = 600_000_000)
        until("the film plays") { now?.playing == true }
        assertEquals(film to 60_000L, playing!!.itemId to playing!!.startMs)
        assertTrue(now!!.positionMs in 60_000..75_000)

        remote.playstate(user, "Pause")
        until("paused") { now?.playing == false }
        remote.playstate(user, "Unpause")
        until("goes on") { now?.playing == true }
        remote.playstate(user, "PlayPause")
        until("paused by the dashboard's one button") { now?.playing == false }
        remote.playstate(user, "Seek", seekTicks = 1_200_000_000)
        until("two minutes in") { now?.positionMs == 120_000L }
        remote.playstate(user, "FastForward")
        until("ahead by the TV's own step") { now?.positionMs == 120_000L + container.settings.device.value.seekSeconds * 1_000L }
        remote.playstate(user, "Rewind")
        until("and back") { now?.positionMs == 120_000L }

        remote.general(user, "SetSubtitleStreamIndex", "Index" to "4")
        until("German subtitles") { reported("SubtitleStreamIndex") == "4" }
        remote.general(user, "SetSubtitleStreamIndex", "Index" to "77")
        remote.general(user, "SetSubtitleStreamIndex", "Index" to "-1")
        until("none") { reported("SubtitleStreamIndex") == "-1" }

        remote.playstate(user, "Stop")
        until("back home") { app.destination.value is Destination.Home }
        until("the server knows where it stopped") { jellyfin.reports.any { it.kind == "Stopped" } }
        // Nothing plays now: nothing happens, and nothing breaks.
        listOf("Pause", "Unpause", "Stop", "NextTrack").forEach { remote.playstate(user, it) }
        settle()
        assertTrue(app.destination.value is Destination.Home)
    }

    @Test
    fun `another sound track, and the same film once more from the beginning`() {
        val one = jellyfin.items.indexOfFirst { it.id == film }
        jellyfin.items[one] = jellyfin.items[one].copy(audio = TalkClip.audio + FakeJellyfin.Track("Audio", "aac", "eng", channels = 1), subtitles = emptyList())
        start()
        remote.play(user, listOf(film), audioIndex = 1)
        until("the film plays") { now?.playing == true }
        remote.general(user, "SetAudioStreamIndex", "Index" to "2")
        until("the other sound") { reported("AudioStreamIndex") == "2" }
        remote.general(user, "SetAudioStreamIndex", "Index" to "9")
        until("runs on") { (now?.positionMs ?: 0) > 3_000 }
        assertEquals("2", reported("AudioStreamIndex"))
        remote.play(user, listOf(film), audioIndex = 1)
        until("from the start") { (now?.positionMs ?: Long.MAX_VALUE) < 2_000 }
        assertEquals(film, playing!!.itemId)
    }

    @Test
    fun `titles join what plays, and a list plays one after the other`() {
        start()
        remote.play(user, listOf(film, second), startIndex = 0)
        until("the film plays") { now?.playing == true }
        assertEquals(listOf(second), playing!!.queue)
        remote.play(user, listOf(third), command = "PlayNext")
        settle()
        remote.playstate(user, "NextTrack")
        until("what was put next") { playing?.itemId == third && now?.playing == true }
        assertEquals("what was to come still comes", listOf(second), playing!!.queue)
        remote.play(user, listOf(film), command = "PlayLast")
        settle()
        remote.playstate(user, "NextTrack")
        until("then the second") { playing?.itemId == second }
        assertEquals(listOf(film), playing!!.queue)
        until("it plays") { now?.playing == true }
        remote.playstate(user, "Stop")
        until("back where it began, not in the title before") { app.destination.value is Destination.Home }

        remote.play(user, listOf(third), command = "PlayLast")
        until("with nothing playing it starts") { playing?.itemId == third }
    }

    @Test
    fun `episodes - next, previous, and an answer to the question whether anybody is there`() {
        jellyfin.addSeries("Leuchtfeuer", seasons = 1, episodes = 4)
        val episodes = jellyfin.episodes("Leuchtfeuer")
        episodes.forEach { episode ->
            jellyfin.items.remove(episode)
            TalkClip.add(jellyfin, episode)
        }
        val ids = episodes.map { it.id }
        start()
        remote.play(user, listOf(ids[0]))
        until("the first plays") { now?.playing == true }
        settle()
        remote.playstate(user, "NextTrack")
        until("the second") { playing?.itemId == ids[1] && now?.playing == true }
        settle()
        remote.playstate(user, "PreviousTrack")
        until("the first again") { playing?.itemId == ids[0] && now?.playing == true }
        settle()
        // Three episodes in a row without a sign of anybody.
        compose.runOnUiThread { app.idleEpisodes = 3 }
        remote.sendRaw(user, "{}")
        compose.runOnUiThread { now!!.seekTo(239_500) }
        until("asks") { has("still-watching") }
        remote.playstate(user, "Unpause")
        until("somebody is") { playing?.itemId == ids[1] && now?.playing == true }
        assertEquals(0, app.idleEpisodes)
    }

    @Test
    fun `a message over the film, over the menus, and two one after the other`() {
        fake.paint()
        start()
        fake.waitFor("home")
        remote.message(user, "Das Essen ist fertig!", header = "Küche")
        until("the message") { has("remote-notice") }
        assertTrue(says("Küche") && says("Das Essen ist fertig!"))
        fake.shot("132-remote-message-home")
        until("gone after its time") { !has("remote-notice") }

        remote.play(user, listOf(film))
        until("the film plays") { now?.playing == true }
        remote.message(user, "Der Server startet in zehn Minuten neu.")
        remote.message(user, "Und zwar wirklich.", timeoutMs = null)
        until("the first") { says("Der Server startet in zehn Minuten neu.") }
        assertTrue("the server's own header in the app's language", says("Message from the server"))
        assertFalse("one at a time", says("Und zwar wirklich."))
        fake.shot("133-remote-message-film")
        // The keys belong to the film as ever.
        fake.press(Key.MediaPlayPause)
        until("paused with the remote") { now?.playing == false }
        until("the second") { says("Und zwar wirklich.") }
        assertFalse(says("Der Server startet in zehn Minuten neu."))
        until("gone") { !has("remote-notice") }
        assertTrue(app.destination.value is Destination.Player)
    }

    @Test
    @Config(sdk = [35], qualifiers = "de-w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
    fun `a long message in German, without a time of its own`() {
        fake.paint()
        start()
        fake.waitFor("home")
        remote.message(user, "Heute Abend ab 22 Uhr bekommt der Server neue Festplatten. Filme und Serien sind dann für etwa zwei Stunden nicht da. ".repeat(4), timeoutMs = null)
        until("the message") { has("remote-notice") }
        assertTrue(says("Nachricht vom Server"))
        fake.shot("134-remote-message-long-de")
        settle()
        assertTrue("long enough to read it", has("remote-notice"))
        until("gone") { !has("remote-notice") }
    }

    @Test
    fun `music - a list from a song on, the buttons, the queue, a film in between`() {
        val songs = FakeMusic(jellyfin.serverId).fill()
        jellyfin.music = songs
        val players = mutableListOf<QueuePlayer>()
        container.createMusicPlayer = { QueuePlayer().also { players += it } }
        val state = { container.music.state.value }
        val album = songs.album("Low Tide").let { album -> songs.tracks.filter { it.album == album }.map { it.id } }
        start()
        remote.play(user, album, startIndex = 1)
        until("the page of what plays") { app.destination.value is Destination.NowPlaying }
        assertEquals(album, state().queue.map { it.song.id })
        assertEquals(1, state().index)
        remote.playstate(user, "Pause")
        until("paused") { !state().playing }
        remote.playstate(user, "PlayPause")
        until("goes on") { state().playing }
        remote.playstate(user, "NextTrack")
        until("next") { state().index == 2 }
        remote.playstate(user, "PreviousTrack")
        until("previous") { state().index == 1 }
        remote.playstate(user, "Seek", seekTicks = 300_000_000)
        until("half a minute in") { container.music.positionMs == 30_000L }
        val extra = songs.tracks.filter { it.id !in album }.take(2).map { it.id }
        remote.play(user, listOf(extra[0]), command = "PlayNext")
        until("next in the queue") { state().queue[2].song.id == extra[0] }
        remote.play(user, listOf(extra[1]), command = "PlayLast")
        until("last in the queue") { state().queue.last().song.id == extra[1] }
        remote.play(user, listOf(film), command = "PlayLast")
        settle()
        assertEquals("a film does not join the music", album.size + 2, state().queue.size)

        remote.play(user, listOf(film))
        until("the film") { now?.playing == true }
        assertFalse("music makes room", state().playing)
        remote.play(user, album)
        until("the film makes room") { app.destination.value is Destination.NowPlaying && state().playing }
        remote.playstate(user, "Stop")
        until("silence") { !state().active }
    }

    @Test
    fun `a channel - next, pause, stop`() {
        val live = FakeLiveTv(jellyfin.serverId).apply {
            fill()
            enabledUsers += user
        }
        jellyfin.liveTv = live
        container.settings.updateProfile(profile.id) { it.copy(liveTv = true) }
        start()
        val channels = live.channels.filter { !it.radio }
        remote.play(user, listOf(channels[0].id))
        until("the channel") { (app.destination.value as? Destination.LivePlayer)?.channelId == channels[0].id }
        until("its card") { has("live-card") && says(channels[0].name.let { "${channels[0].number}  $it" }) || container.nowPlaying.value?.title == channels[0].name }
        remote.playstate(user, "NextTrack")
        until("the next one") { container.nowPlaying.value?.title == channels[1].name }
        remote.play(user, listOf(film), command = "PlayLast")
        settle()
        assertTrue("a channel has no end to queue for", app.destination.value is Destination.LivePlayer)
        remote.playstate(user, "Stop")
        until("left") { app.destination.value is Destination.Home }
    }

    @Test
    fun `shows a title and types text, but never into a film`() {
        start()
        remote.general(user, "DisplayContent", "ItemName" to "Perihel", "ItemId" to film, "ItemType" to "Movie")
        until("its page") { (app.destination.value as? Destination.Details)?.itemId == film }
        remote.general(user, "DisplayContent", "ItemId" to film)
        settle()
        fake.back()
        until("one step back, not two") { app.destination.value is Destination.Home }
        remote.general(user, "SendString", "String" to "nordl")
        until("the search") { (app.destination.value as? Destination.Search)?.query == "nordl" }

        remote.play(user, listOf(film))
        until("the film plays") { now?.playing == true }
        remote.general(user, "DisplayContent", "ItemId" to second)
        remote.general(user, "SendString", "String" to "stoer")
        settle()
        assertEquals(film, playing!!.itemId)
    }

    @Test
    fun `the TV's volume`() {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val volume = { audio.getStreamVolume(AudioManager.STREAM_MUSIC) }
        start()
        assertTrue(remote.capabilities.last().second.contains("SetVolume"))
        remote.general(user, "SetVolume", "Volume" to "100")
        until("loud") { volume() == max }
        remote.general(user, "SetVolume", "Volume" to "0")
        until("silent") { volume() == 0 }
        remote.play(user, listOf(film))
        until("the film plays") { now?.playing == true }
        until("the server hears how loud it is") { reported("VolumeLevel") == "0" }
    }

    @Test
    fun `a kids' profile gets films, no music, no channel, no library, and no question for a PIN`() {
        val songs = FakeMusic(jellyfin.serverId).fill()
        jellyfin.music = songs
        val live = FakeLiveTv(jellyfin.serverId).apply {
            fill()
            enabledUsers += user
        }
        jellyfin.liveTv = live
        val adult = fake.addProfile("alex")
        container.profiles.setPin(adult.id, "1234")
        container.settings.updateProfile(profile.id) { it.copy(kids = true) }
        container.settings.updateDevice { it.copy(kidsInside = profile.id) }
        start()
        assertFalse(remote.capabilities.last().second.contains("Audio\""))
        val home = app.destination.value
        remote.play(user, listOf(songs.tracks.first().id))
        remote.play(user, listOf(songs.tracks.first().id), command = "PlayLast")
        remote.play(user, listOf(live.channels.first().id))
        remote.general(user, "DisplayContent", "ItemId" to songs.albums.first().id)
        settle()
        assertEquals(home, app.destination.value)
        assertFalse(container.musicActive.value)
        remote.play(user, listOf(film))
        until("the film plays") { now?.playing == true }
    }

    @Test
    fun `only the person who is in, and nobody on the picker`() {
        val other = fake.addProfile("alex", colorIndex = 1)
        container.settings.updateDevice { it.copy(startScreen = io.github.blackrelaxoo.foyarr.core.data.settings.StartScreen.ALWAYS_ASK) }
        fake.show()
        settle()
        assertTrue("nobody is there to be controlled", remote.connections.isEmpty())
        compose.runOnUiThread { app.enter(profile) }
        connected()
        remote.message(user, "Nur für dich", timeoutMs = 60_000)
        until("shown") { has("remote-notice") }
        compose.runOnUiThread { app.backToProfiles(null) }
        until("the connection ends") { remote.open(user) == null }
        until("the message was not for the others") { !has("remote-notice") }
        compose.runOnUiThread { app.enter(other) }
        connected(other.id)
        assertNull(remote.open(user))
    }

    @Test
    fun `wakes the menus from their screensaver, and is gone when the app leaves the screen`() {
        fake.paint()
        container.settings.updateProfile(profile.id) { it.copy(screensaverMinutes = 1) }
        start()
        fake.waitFor("home")
        // Its pictures move all the time, so there is no quiet moment to wait for; [until] moves the clock.
        compose.mainClock.autoAdvance = false
        until("the screensaver") {
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            compose.mainClock.advanceTimeBy(1_000)
            has("screensaver")
        }
        remote.general(user, "DisplayContent", "ItemId" to film)
        until("the page") { app.destination.value is Destination.Details }
        until("without the screensaver") { !has("screensaver") }
        compose.mainClock.autoAdvance = true
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        until("disconnected") { remote.open(user) == null }
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        connected()
    }
}
