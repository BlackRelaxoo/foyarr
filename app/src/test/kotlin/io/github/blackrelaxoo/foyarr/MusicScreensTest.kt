package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.music.MusicList
import io.github.blackrelaxoo.foyarr.core.player.music.MusicState
import io.github.blackrelaxoo.foyarr.core.player.music.QueuePlayer
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeMusic
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Music as a person reaches it, against a server that answers like Jellyfin 12. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class MusicScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val jellyfin = FakeJellyfin()
    private val songs = FakeMusic(jellyfin.serverId).fill()
    private val user = jellyfin.user("demo").id
    private val fake = AppOnFakeServer(compose, jellyfin)
    private val profile = fake.addProfile("demo")
    private val players = mutableListOf<QueuePlayer>()
    private val app get() = ViewModelProvider(compose.activity)[AppViewModel::class.java]
    private val state get() = fake.container.music.state.value

    @After fun close() {
        compose.runOnUiThread { fake.container.stopMusic() }
        fake.close()
    }

    private fun start(destination: Destination = Destination.Music(profile.id)) {
        jellyfin.music = songs
        fake.paint()
        fake.container.settings.updateProfile(profile.id) { it.copy(music = true) }
        fake.container.createMusicPlayer = { QueuePlayer().also { players += it } }
        fake.show()
        compose.runOnUiThread { app.section(profile.id, destination) }
        compose.waitForIdle()
    }

    private fun click(tag: String, action: androidx.compose.ui.semantics.SemanticsPropertyKey<androidx.compose.ui.semantics.AccessibilityAction<() -> Boolean>> = SemanticsActions.OnClick) {
        fake.waitFor(tag)
        compose.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(action)
        compose.waitForIdle()
    }

    private fun until(what: String, condition: () -> Boolean) = compose.waitUntil(what, 15_000) {
        compose.waitForIdle()
        condition()
    }

    private fun album(name: String) = Destination.MusicItem(profile.id, songs.album(name).id)

    private fun player(action: QueuePlayer.() -> Unit) {
        compose.runOnUiThread { players.last().action() }
        compose.waitForIdle()
    }

    @Test
    fun `found on the home screen, in the rail, never for children`() {
        fake.show()
        compose.runOnUiThread { app.section(profile.id, Destination.Search(profile.id)) }
        fake.waitFor("search")
        fake.node("rail-music").assertDoesNotExist()
        jellyfin.music = songs
        compose.runOnUiThread { app.section(profile.id, Destination.Home(profile.id)) }
        until("found") { fake.container.settings.profile(profile.id).value.music }
        fake.waitFor("rail-music")
        fake.node("rail-photos").assertDoesNotExist()
        fake.container.settings.updateProfile(profile.id) { it.copy(kids = true) }
        fake.waitGone("rail-music")
    }

    @Test
    fun `the page - rows, their menu, and the way in and back`() {
        songs.favorites += listOf("$user/${songs.album("Im Flug").id}", "$user/${songs.artist("Kolibri").id}", "$user/${songs.track("Lanterns").id}")
        songs.playCounts["$user/${songs.track("Undertow").id}"] = 3
        start()
        fake.waitFor("row-recent")
        fake.node("button-shuffle-all").assertIsFocused()
        fake.shot("103-music")
        fake.press(Key.DirectionDown)
        fake.node("music-Low Tide").assertExists()
        listOf("row-favourite-songs", "row-favourite-artists", "row-playlists", "row-genres").forEach { compose.onNodeWithTag("music").performScrollToNode(hasTestTag(it)) }
        fake.shot("104-music-rows")
        app.section(profile.id, Destination.Music(profile.id))
        fake.waitFor("music")
        fake.press(Key.DirectionUp, 12)
        fake.press(Key.DirectionDown)
        fake.press(Key.DirectionCenter)
        fake.waitFor("music-play")
        fake.node("music-play").assertIsFocused()
        fake.back()
        fake.waitFor("button-shuffle-all")
    }

    @Test
    fun `an album plays from the song that was chosen`() {
        songs.favorites += "$user/${songs.track("Lanterns").id}"
        start(album("Low Tide"))
        fake.waitFor("line-Open Water")
        fake.shot("105-music-album")
        fake.press(Key.DirectionDown, 2)
        fake.press(Key.DirectionCenter)
        fake.waitFor("now-playing")
        assertEquals("Lanterns" to 8, state.current!!.name to state.queue.size)
        fake.node("music-toggle").assertIsFocused()
        // The rail stays: looking for something else while it plays.
        fake.press(Key.DirectionLeft, 2)
        fake.waitFor("rail-open")
        fake.press(Key.DirectionRight)
        fake.waitGone("rail-open")
        fake.node("music-previous").assertIsFocused()
        fake.press(Key.DirectionRight)
        fake.node("music-toggle").assertIsFocused()
        fake.press(Key.DirectionCenter)
        assertFalse(state.playing)
        fake.press(Key.MediaPlayPause)
        assertTrue(state.playing)
        fake.press(Key.MediaNext)
        assertEquals("Slow Return", state.current!!.name)
        fake.back()
        fake.waitFor("music-item")
        assertTrue("plays on", state.playing)
        compose.runOnUiThread { app.section(profile.id, Destination.Music(profile.id)) }
        fake.waitFor("button-now-playing")
        fake.node("button-now-playing").assertIsFocused()
    }

    @Test
    fun `an artist, a playlist, a genre and two discs`() {
        start(Destination.MusicItem(profile.id, songs.artist("Nora Lindqvist").id))
        fake.waitFor("row-appears-on")
        fake.shot("106-music-artist")
        compose.runOnUiThread { app.open(Destination.MusicItem(profile.id, songs.playlists[0].id)) }
        fake.waitFor("line-Open Water")
        fake.shot("107-music-playlist")
        compose.runOnUiThread { app.open(album("Harbour Lights")) }
        fake.waitFor("line-Open Water 2")
        compose.onNodeWithTag("music-item").performScrollToNode(hasTestTag("line-Undertow 2"))
        fake.shot("108-music-discs")
        fake.back()
        fake.waitFor("line-Open Water")
    }

    @Test
    fun `now playing with lyrics that follow, the queue and its menu`() {
        start(album("Low Tide"))
        click("music-play")
        fake.waitFor("lyrics")
        player { playFor(13_000) }
        until("the line that is sung") { runCatching { fake.node("lyrics-current").assertTextContains("Hold the lantern a little higher") }.isSuccess }
        fake.shot("109-now-playing-lyrics")
        click("music-lyrics")
        fake.waitFor("music-queue")
        assertFalse("remembered", fake.container.settings.profile(profile.id).value.showLyrics)
        fake.shot("110-now-playing-queue")
        // From the buttons up over the time line into the queue, to the song that plays.
        fake.node("music-lyrics").assertExists()
        fake.press(Key.DirectionUp)
        fake.node("music-seek").assertIsFocused()
        fake.press(Key.DirectionRight)
        assertEquals(23_000, fake.container.music.positionMs)
        fake.press(Key.DirectionUp)
        fake.node("queue-0").assertIsFocused()
        fake.press(Key.DirectionDown, 2)
        fake.press(Key.DirectionCenter)
        assertEquals("Slow Return", state.current!!.name)
        click("queue-4", SemanticsActions.OnLongClick)
        fake.waitFor("queue-up")
        fake.shot("111-queue-menu")
        val moved = state.queue[4]
        click("queue-up")
        assertEquals(moved, state.queue[3])
        click("queue-remove")
        assertEquals(7, state.queue.size)
        assertTrue(moved !in state.queue)
        until("focus stays in the app") { runCatching { fake.focusedId() }.isSuccess }
    }

    @Test
    fun `shuffle, repeat, favourite, and stopping leads back`() {
        start(album("Low Tide"))
        click("music-play")
        fake.waitFor("now-playing")
        click("music-shuffle")
        assertTrue(state.shuffle)
        click("music-repeat")
        click("music-repeat")
        assertEquals(io.github.blackrelaxoo.foyarr.core.player.music.RepeatMode.ONE, state.repeat)
        click("music-heart")
        until("on the server") { "$user/${songs.track("Open Water").id}" in songs.favorites }
        click("music-more")
        fake.waitFor("song-mix")
        fake.shot("112-now-playing-more")
        click("music-stop")
        fake.waitFor("music-item")
        assertFalse(state.active)
        assertTrue(players.last().released)
    }

    @Test
    fun `lyrics without times scroll with the keys and let the focus out again`() {
        start(album("Low Tide"))
        fake.waitFor("line-Lanterns")
        click("line-Lanterns")
        fake.waitFor("lyrics")
        fake.node("music-toggle").assertIsFocused()
        fake.press(Key.DirectionUp, 2)
        fake.node("lyrics").assertIsFocused()
        fake.press(Key.DirectionDown, 30)
        assertFalse("out at the end", runCatching { fake.node("lyrics").assertIsFocused() }.isSuccess)
    }

    @Test
    fun `the complete lists, their order and favourites`() {
        songs.favorites += "$user/${songs.track("Undertow").id}"
        start(Destination.MusicLists(profile.id, MusicList.ALBUMS))
        fake.waitFor("music-Blaue Stunde")
        fake.node("music-Blaue Stunde").assertExists()
        fake.shot("113-music-albums")
        click("music-sort")
        click("sort-year")
        fake.waitFor("music-Signal and Moss")
        compose.runOnUiThread { app.open(Destination.MusicLists(profile.id, MusicList.ARTISTS)) }
        fake.waitFor("music-Kolibri")
        fake.shot("114-music-artists")
        compose.runOnUiThread { app.open(Destination.MusicLists(profile.id, MusicList.SONGS)) }
        fake.waitFor("line-Afterglow")
        fake.shot("115-music-songs")
        click("music-favourites-only")
        fake.waitFor("line-Undertow")
        fake.node("line-Afterglow").assertDoesNotExist()
        fake.press(Key.DirectionCenter)
        fake.waitFor("now-playing")
        assertEquals(listOf("Undertow"), state.queue.map { it.song.name })
    }

    @Test
    fun `play next and add to queue from a menu say so`() {
        start(album("Low Tide"))
        click("music-play")
        fake.waitFor("now-playing")
        compose.runOnUiThread { app.open(album("Im Flug")) }
        fake.waitFor("line-Open Water 8")
        click("line-Open Water 8", SemanticsActions.OnLongClick)
        click("song-next")
        fake.waitFor("music-notice")
        assertEquals("Open Water 8", state.queue[1].song.name)
        click("music-more")
        click("item-queue")
        until("queued") { state.queue.size == 17 }
    }

    @Test
    fun `a film pauses the music, the profile picker ends it`() {
        start(album("Low Tide"))
        click("music-play")
        fake.waitFor("now-playing")
        compose.runOnUiThread { app.go(Destination.LivePlayer(profile.id, "x")) }
        compose.waitForIdle()
        assertTrue(state.active)
        assertFalse(state.playing)
        compose.runOnUiThread { app.backToProfiles(null) }
        compose.waitForIdle()
        assertFalse(state.active)
        assertNull(fake.container.music.player)
    }

    @Test
    fun `an expired proxy session pauses and says why`() {
        start(album("Low Tide"))
        click("music-play")
        fake.waitFor("now-playing")
        player { fail(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, IOException(ProxyExpiredException())) }
        fake.waitFor("music-problem")
        assertEquals(MusicState.Problem.EXPIRED, state.problem)
        fake.shot("116-music-expired")
        compose.runOnUiThread { fake.container.musicSignedInAgain() }
        fake.waitGone("music-problem")
        assertTrue(state.playing)
    }

    @Test
    fun `search finds songs, albums and artists`() {
        start(Destination.Search(profile.id, "kolibri"))
        fake.waitFor("results-albums")
        fake.waitFor("results-artists")
        fake.shot("117-search-music")
        compose.runOnUiThread { app.section(profile.id, Destination.Search(profile.id, "undertow")) }
        fake.waitFor("results-songs")
        fake.waitFor("song-Undertow")
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Undertow"), useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        fake.waitFor("now-playing")
        assertEquals("Undertow", state.current!!.name)
    }

    @Test
    fun `a server that does not answer says so and can be asked again`() {
        jellyfin.unreachable = true
        start()
        fake.waitFor("button-retry")
        jellyfin.unreachable = false
        click("button-retry")
        fake.waitFor("row-new")
        fake.waitGone("button-retry")
    }
}
