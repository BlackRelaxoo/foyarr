package io.github.blackrelaxoo.foyarr

import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin.Item
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeMusic
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSyncPlay
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TalkClip
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.math.abs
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

/** Watching together as a person meets it: the menu, the player in a group, and the ways out, with the real player. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class TogetherTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val film = "af000000000000000000000000000001"
    private val second = "af000000000000000000000000000002"
    private val jellyfin = FakeJellyfin()
    private val syncPlay = jellyfin.syncPlay
    private val fake = AppOnFakeServer(compose, jellyfin)
    private val container = fake.container
    private lateinit var profile: Profile
    private val app get() = ViewModelProvider(compose.activity)[AppViewModel::class.java]
    private val playing get() = (app.destination.value as? Destination.Player)?.request
    private val now get() = container.nowPlaying.value
    private val group get() = container.together.group.value

    @Before
    fun library() {
        // Films, the app and the server all go by the clock the test moves.
        syncPlay.clock = { Instant.ofEpochMilli(1_798_000_000_000 + SystemClock.elapsedRealtime()) }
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
        listOf(film to "Perihel", second to "Nordlicht").forEach { (id, name) ->
            TalkClip.add(jellyfin, Item(id, name, year = 2001, genres = listOf("Drama"), libraryId = FakeJellyfin.FILMS_LIBRARY, officialRating = "FSK-6".takeIf { id == film }))
        }
        profile = fake.addProfile("demo", name = "Sam")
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
            step()
        }
        error("never: $what (group ${syncPlay.state} of ${syncPlay.members}, player ${now?.playing} at ${now?.positionMs}, asked: ${syncPlay.requests.takeLast(8)})")
    }

    private fun step() {
        shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(20)
        Thread.sleep(2)
    }

    private fun settle(times: Int = 40) = repeat(times) { step(); Thread.sleep(3) }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun says(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun start(waitForEntry: Boolean = true) {
        fake.show()
        until("connected") { jellyfin.remote.open(profile.id) != null }
        until("home") { has("home") }
        if (waitForEntry) until("Jellyfin allows it") { has("rail-together") }
        settle(10)
    }

    private fun menu() {
        compose.runOnUiThread { app.togetherMenu = true }
        until("the menu") { has("item-menu") }
        settle(5)
    }

    private fun choose(tag: String) {
        until("$tag is there") { has(tag) }
        repeat(8) {
            if (compose.onAllNodes(hasTestTag(tag).and(androidx.compose.ui.test.isFocused())).fetchSemanticsNodes().isNotEmpty()) {
                fake.press(Key.DirectionCenter)
                return
            }
            fake.press(Key.DirectionDown)
        }
        error("$tag cannot be reached")
    }

    /** The film runs here and is where the server says the group is. */
    private fun inStep() {
        until("plays") { now?.playing == true && syncPlay.state == FakeSyncPlay.State.Playing }
        until("in step") { now?.let { abs(it.positionMs - syncPlay.positionMs) < 400 } == true }
    }

    private fun play(id: String) = compose.runOnUiThread { app.play(profile.id, PlayRequest(id, jellyfin.items.first { it.id == id }.name, 0)) }

    @Test
    fun `a group from the rail - start a film, pause it, and stop it for everybody`() {
        fake.paint()
        start()
        fake.press(Key.Menu)
        until("the rail is open") { has("rail-open") }
        fake.press(Key.DirectionUp)
        settle()
        fake.shot("137-together-rail")
        fake.press(Key.DirectionCenter)
        until("the menu") { has("item-menu") }
        assertTrue(says("Everyone in a group sees the same at the same time, on another TV or in a Jellyfin app."))
        fake.shot("138-together-no-group")
        choose("together-new")
        until("in a group") { group != null }
        assertEquals(listOf("Sam's group"), syncPlay.groupNames)
        until("says so") { says("The group is ready. Whatever you start plays for everyone in it.") }

        val guest = syncPlay.Guest("Robin")
        guest.join()
        until("a notice, once the first had its time") { says("Robin is watching too") }
        play(film)
        inStep()
        assertEquals(film, syncPlay.playing)
        fake.press(Key.DirectionUp)
        until("the mark") { says("Together · 2") }
        fake.press(Key.DirectionCenter)
        until("paused for both") { now?.playing == false && syncPlay.state == FakeSyncPlay.State.Paused && "Pause" in guest.received }
        fake.shot("139-together-player")
        guest.resume()
        inStep()
        guest.seek(120_000)
        until("follows") { (now?.positionMs ?: 0) >= 120_000 }
        inStep()

        // First the controls go, then the question.
        until("the controls are gone") { !has("player-together") }
        fake.back()
        until("the question") { says("Stop watching together?") }
        fake.shot("140-together-question")
        fake.back()
        until("no: it goes on") { !has("item-menu") }
        inStep()
        fake.press(Key.DirectionCenter)
        until("the keys are the player's again") { now?.playing == false }
        fake.press(Key.DirectionCenter)
        inStep()
        until("the controls are gone") { !has("player-together") }
        fake.back()
        choose("together-stop")
        until("home") { app.destination.value is Destination.Home }
        until("for everybody") { syncPlay.state == FakeSyncPlay.State.Idle && guest.received.last { it == "Stop" } == "Stop" }
        settle()
        assertTrue(app.destination.value is Destination.Home)
        assertEquals("the group is still there", listOf("Robin", "demo"), group?.members?.sortedBy { it.lowercase() }?.reversed())
    }

    @Test
    fun `joining opens the film where the others are, and leaving keeps it for oneself`() {
        fake.paint()
        val guest = syncPlay.Guest("Robin")
        guest.create("Robin's group")
        guest.play(film, startMs = 90_000)
        until("the guest watches") { syncPlay.state == FakeSyncPlay.State.Playing }
        start()
        menu()
        assertTrue(says("Robin's group · Robin"))
        fake.shot("141-together-groups")
        choose("together-join-0")
        until("the film opens") { playing?.itemId == film }
        inStep()
        assertTrue(now!!.positionMs >= 90_000)
        assertEquals("nobody started it again", 1, guest.received.count { it == "PlayQueue" })

        // The next title of the group, then something this TV has no player for.
        guest.play(second)
        until("the next one") { playing?.itemId == second }
        inStep()
        fake.press(Key.Menu)
        until("the panel") { has("menu-together") }
        assertFalse("one speed for everybody", has("menu-speed"))
        fake.shot("142-together-more")
        choose("menu-together")
        until("the group") { has("together-leave") }
        assertTrue(says("Robin, demo\nOn now: Nordlicht"))
        fake.shot("143-together-in-group")
        choose("together-leave")
        until("alone") { group == null && syncPlay.members == listOf("Robin") }
        val position = now!!.positionMs
        until("the film goes on here") { now?.playing == true && now!!.positionMs > position + 2_000 }
        guest.pause()
        settle()
        assertEquals("others no longer matter", true, now?.playing)
        fake.press(Key.DirectionCenter)
        until("one's own pause") { now?.playing == false }
        assertEquals("nor does the group hear of it", 0, syncPlay.requests.count { it == "demo Pause" })
    }

    @Test
    fun `made while watching, the group gets this film, and waits when somebody loads`() {
        fake.paint()
        start()
        play(film)
        until("plays") { now?.playing == true && now!!.positionMs > 2_000 }
        menu()
        choose("together-new")
        until("the film is the group's") { syncPlay.playing == film }
        inStep()
        assertTrue("from where it was", syncPlay.positionMs > 1_500)
        val guest = syncPlay.Guest("Robin")
        guest.ready = false
        guest.join()
        until("waits") { says("Waiting for the others …") }
        assertEquals(false, now?.playing)
        fake.shot("144-together-waiting")
        guest.sayReady()
        inStep()
        until("no longer") { !says("Waiting for the others …") }
        guest.leave()
        until("a notice") { says("Robin left the group") }
        inStep()
        // Nobody else is there: Back asks nothing.
        until("the controls are gone") { !has("player-together") }
        fake.back()
        until("home") { app.destination.value is Destination.Home }
        until("stopped") { syncPlay.state == FakeSyncPlay.State.Idle }
    }

    @Test
    fun `a series goes on with the next episode for everybody, and at the end everybody is back`() {
        jellyfin.addSeries("Leuchtfeuer", seasons = 1, episodes = 2)
        val ids = jellyfin.episodes("Leuchtfeuer").onEach { episode ->
            jellyfin.items.remove(episode)
            TalkClip.add(jellyfin, episode)
        }.map { it.id }
        start()
        menu()
        choose("together-new")
        until("in a group") { group != null }
        val guest = syncPlay.Guest("Robin")
        guest.join()
        play(ids[0])
        inStep()
        until("the rest of the season is the queue") { syncPlay.queue == ids }
        compose.runOnUiThread { now!!.seekTo(238_000) }
        until("the next one") { playing?.itemId == ids[1] }
        inStep()
        assertEquals(ids[1], syncPlay.playing)
        compose.runOnUiThread { now!!.seekTo(238_000) }
        until("over") { app.destination.value is Destination.Home }
        until("for all") { syncPlay.state == FakeSyncPlay.State.Idle }
        settle()
        assertFalse("nobody stopped it", says("Stopped for everybody"))
    }

    @Test
    fun `the film was stopped elsewhere, or is not for everybody`() {
        start()
        menu()
        choose("together-new")
        until("in a group") { group != null }
        val guest = syncPlay.Guest("Robin")
        guest.join()
        play(film)
        inStep()
        guest.stop()
        until("back home") { app.destination.value is Destination.Home }
        until("and why") { says("Stopped for everybody") }

        // A user with an age limit joins; the second film has no rating, so it does not exist for them.
        jellyfin.users.replaceAll { if (it.name == "alex") it.copy(maxAge = 12) else it }
        syncPlay.Guest("alex", jellyfin.user("alex").id).join()
        until("joined") { group?.count == 3 }
        play(second)
        until("says so") { says("Not everyone in the group can watch this title.") }
        until("back home") { app.destination.value is Destination.Home }
        assertTrue("still together", group != null)
    }

    @Test
    fun `music in the group is nothing for this player, and nobody waits for it`() {
        val songs = FakeMusic(jellyfin.serverId).fill()
        jellyfin.music = songs
        start()
        menu()
        choose("together-new")
        until("in a group") { group != null }
        val guest = syncPlay.Guest("Robin")
        guest.join()
        guest.play(songs.tracks.first().id)
        until("says so") { says("This TV cannot play what the group has on. It joins in again with the next title.") }
        until("the guest listens") { syncPlay.state == FakeSyncPlay.State.Playing }
        assertTrue(app.destination.value is Destination.Home)
        guest.play(film)
        until("with it again") { playing?.itemId == film }
        inStep()
    }

    @Test
    fun `the connection breaks and nobody else held the group`() {
        start()
        menu()
        choose("together-new")
        until("in a group") { group != null }
        play(film)
        inStep()
        jellyfin.remote.open(profile.id)!!.breakOff()
        until("says so") { says("The group has ended. Here it plays on.") }
        assertNull(group)
        val position = now!!.positionMs
        until("plays on") { now!!.positionMs > position + 1_000 }
    }

    @Test
    fun `what did they say - only here, and afterwards back to the others`() {
        start()
        menu()
        choose("together-new")
        until("in a group") { group != null }
        val guest = syncPlay.Guest("Robin")
        guest.join()
        play(film)
        inStep()
        until("something was said") { now!!.positionMs > 14_000 }
        container.settings.updateDevice { it.copy(sayAgainKey = android.view.KeyEvent.KEYCODE_PROG_RED) }
        settle(10)
        val before = now!!.positionMs
        fake.press(Key.ProgramRed)
        until("back a little") { now!!.positionMs < before - 4_000 }
        settle()
        assertEquals("the others watch on", FakeSyncPlay.State.Playing, syncPlay.state)
        assertEquals(0, syncPlay.requests.count { it == "demo Seek" || it == "demo Buffering" })
        assertTrue(syncPlay.positionMs > before)
        inStep()
        assertEquals(0, guest.received.count { it == "Seek" })
    }

    /** As if the proxy had answered a request with its sign-in page. */
    private fun proxyExpires(): Destination {
        // Otherwise the sign-in finds the way free and is over at once.
        jellyfin.unreachable = true
        val report = container.proxyMonitor.javaClass.declaredMethods.first { it.name.startsWith("report") }.apply { isAccessible = true }
        report.invoke(container.proxyMonitor, io.github.blackrelaxoo.foyarr.core.network.ProxyChallenge.CloudflareAccess(null))
        until("asked") { app.destination.value is Destination.SignInAgain }
        return (app.destination.value as Destination.SignInAgain).returnTo
    }

    private fun signedIn(returnTo: Destination) {
        jellyfin.unreachable = false
        compose.runOnUiThread { if (app.destination.value is Destination.SignInAgain) app.returnAfterSignIn(returnTo) }
    }

    @Test
    fun `the proxy asks to sign in during a film watched alone - it goes on where it was`() {
        start()
        play(film)
        until("some of it was watched") { (now?.positionMs ?: 0) > 10_000 }
        val back = proxyExpires()
        assertTrue("$back", (back as Destination.Player).request.startMs > 9_000)
        signedIn(back)
        until("the film") { now?.playing == true }
        assertTrue("goes on at ${now!!.positionMs}", now!!.positionMs > 9_000)
    }

    @Test
    fun `the proxy asks to sign in - back in the same film, or in what the group watches by then`() {
        start()
        menu()
        choose("together-new")
        until("in a group") { group != null }
        val guest = syncPlay.Guest("Robin")
        guest.join()
        play(film)
        inStep()
        var back = proxyExpires()
        settle()
        assertEquals("the guest watches on", FakeSyncPlay.State.Playing, syncPlay.state)
        signedIn(back)
        until("the film") { playing?.itemId == film }
        inStep()

        back = proxyExpires()
        guest.play(second)
        settle()
        assertTrue("not over the sign-in", app.destination.value is Destination.SignInAgain)
        signedIn(back)
        until("what the group watches now") { playing?.itemId == second }
        inStep()
        assertEquals("nobody was taken back to the first film", 1, syncPlay.requests.count { it == "demo SetNewQueue" })
    }

    @Test
    fun `the app goes to the background, and the others watch on`() {
        start()
        menu()
        choose("together-new")
        until("in a group") { group != null }
        val guest = syncPlay.Guest("Robin")
        guest.join()
        play(film)
        inStep()
        compose.runOnUiThread { (compose.activity.lifecycle as androidx.lifecycle.LifecycleRegistry).currentState = androidx.lifecycle.Lifecycle.State.CREATED }
        until("left") { syncPlay.members == listOf("Robin") }
        assertNull(group)
        assertEquals(FakeSyncPlay.State.Playing, syncPlay.state)
    }

    @Test
    fun `with everything a server can have, the rail still fits`() {
        container.settings.updateProfile(profile.id) { it.copy(liveTv = true, music = true, photos = true) }
        val all = io.github.blackrelaxoo.foyarr.rail.RailEntry.standard(liveTv = true, music = true, photos = true, update = true, together = true)
        assertEquals(io.github.blackrelaxoo.foyarr.rail.RailEntry.entries.size, all.size)
        val height = with(io.github.blackrelaxoo.foyarr.rail.RailLayout) { (row(all.size) + Gap) * all.size + Edge * 2 }
        assertTrue("$height", height.value <= 540f)
    }

    @Test
    fun `a kids' profile has none of it`() {
        container.settings.updateProfile(profile.id) { it.copy(kids = true, together = io.github.blackrelaxoo.foyarr.core.data.together.TogetherAccess.CREATE) }
        start(waitForEntry = false)
        settle()
        assertFalse(has("rail-together"))
        compose.runOnUiThread { app.togetherMenu = true }
        settle()
        assertFalse(has("item-menu"))
        assertEquals("nothing was asked", 0, syncPlay.requests.count { it.startsWith("demo") })
    }

    @Test
    fun `only what Jellyfin allows`() {
        syncPlay.access[profile.id] = "None"
        start(waitForEntry = false)
        settle()
        assertFalse(has("rail-together"))
        play(film)
        until("plays") { now?.playing == true }
        fake.press(Key.Menu)
        until("the panel") { has("menu-info") }
        assertFalse(has("menu-together"))
    }

    @Test
    @Config(sdk = [35], qualifiers = "de-w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
    fun `joining is allowed and creating is not, in German`() {
        fake.paint()
        syncPlay.access[profile.id] = "JoinGroups"
        start()
        menu()
        assertTrue(says("Gerade gibt es keine Gruppe. Dieses Profil kann bei einer Gruppe mitmachen, aber keine starten."))
        assertFalse(has("together-new"))
        fake.shot("145-together-join-only-de")
        val guest = syncPlay.Guest("Robin")
        guest.create("Gruppe von Robin")
        choose("together-retry")
        until("now there is one") { has("together-join-0") }
        choose("together-join-0")
        until("in") { group != null }
        until("and what that means") { says("Du bist in der Gruppe. Was jemand startet, läuft für alle.") }
        guest.play(film)
        inStep()
        until("the controls are gone") { !has("player-together") }
        fake.back()
        until("the question") { says("Nicht mehr gemeinsam schauen?") }
        fake.shot("146-together-question-de")
        choose("together-leave")
        until("home") { app.destination.value is Destination.Home }
        assertNull(group)
        until("the guest watches on") { syncPlay.members == listOf("Robin") && syncPlay.state == FakeSyncPlay.State.Playing }
    }
}
