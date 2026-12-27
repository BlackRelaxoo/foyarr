package io.github.blackrelaxoo.foyarr

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.music.MusicList
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.settings.StartScreen
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * docs/AUDIT.md, L11, as the owner decided: after Android closed the app in the background the
 * picker always comes first. The same profile returns to where that person was, another one starts
 * at its home. In a kids' profile an adult's PIN stays before everyone else.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class ReopenedTest : FocusOnTv() {
    private val other: Profile by lazy {
        jellyfin.users += io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin.User("7b2d2e6f9c3e4d8fa01b2c3d4e5f6071", "sam", "")
        fake.addProfile("sam", colorIndex = 1)
    }
    private var on: AppOnFakeServer.Reopened? = null

    private fun reopen(before: () -> Unit = {}): AppOnFakeServer.Reopened {
        val last = on
        return fake.closedByAndroid(last?.activity ?: compose.activity, before).also {
            last?.close?.invoke()
            on = it
        }
    }

    @org.junit.After fun closeAgain() { on?.close?.invoke() }

    /** Signed in as the first person, on [destination]. */
    private fun inside(destination: Destination) {
        fake.show()
        compose.runOnUiThread { app.enter(profile) }
        open(destination)
    }

    private val where get() = on!!.app.destination.value
    private fun back() {
        compose.waitForIdle()
        compose.runOnUiThread { on!!.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun pin(digits: String) {
        fake.waitFor("key-0")
        digits.forEach { fake.node("key-$it").performClick() }
        // Checked on another thread.
        compose.idleUntil { where !is Destination.Pin }
    }

    private fun profile(id: String) = on!!.container.profiles.profiles.value.first { it.id == id }

    private fun focusedTag(): String = compose.onNode(isFocused(), useUnmergedTree = true).fetchSemanticsNode().let { node ->
        generateSequence(node) { it.parent }.firstNotNullOf { it.config.getOrNull(SemanticsProperties.TestTag) }
    }

    /** Locked for the first person, or a child's profile for the second one, with an adult's PIN on the TV. */
    private fun lockFirst() = fake.container.profiles.setPin(profile.id, "1234")

    private fun childInside(own: String? = null) {
        lockFirst()
        fake.container.settings.updateProfile(other.id) { it.copy(kids = true) }
        if (own != null) fake.container.profiles.setPin(other.id, own)
        fake.show()
        compose.runOnUiThread { app.enter(fake.container.profiles.profiles.value.first { it.id == other.id }) }
        fake.waitFor("home")
        compose.runOnUiThread { app.section(other.id, Destination.Page(other.id, PageScope.FILMS)) }
        fake.waitFor("page-films")
    }

    @Test
    fun `the same profile returns to where it was, with the way back and the focus`() {
        other
        inside(Destination.Page(profile.id, PageScope.FILMS))
        fake.waitFor("button-genres")
        compose.runOnUiThread { app.open(Destination.Browse(profile.id, films = true)) }
        fake.waitFor("grid")
        fake.press(Key.DirectionDown, 6)
        fake.press(Key.DirectionRight, 2)
        val tile = focusedTag()
        fake.press(Key.DirectionCenter)
        fake.waitFor("details-more")
        val details = app.destination.value as Destination.Details

        reopen()
        assertEquals(Destination.Profiles(profile.id), where)
        returned("profile-Demo")
        assertNull("nobody is in yet", on!!.container.activeProfileId)
        assertNull(on!!.container.session.current()?.accessToken)
        fake.press(Key.DirectionCenter)

        fake.waitFor("details-more")
        assertEquals(details.copy(preview = null), where)
        assertEquals(profile.id, on!!.container.activeProfileId)
        back()
        assertEquals(Destination.Browse(profile.id, films = true), where)
        returned(tile)
        back()
        assertEquals(Destination.Page(profile.id, PageScope.FILMS), where)
        back()
        assertEquals(Destination.Home(profile.id), where)
    }

    @Test
    fun `another profile starts at its home, and the first one's place is gone`() {
        other
        inside(Destination.Search(profile.id, "Xanten"))
        reopen()
        returned("profile-Demo")
        fake.press(Key.DirectionRight)
        returned("profile-Sam")
        fake.press(Key.DirectionCenter)
        fake.waitFor("home")
        assertEquals(Destination.Home(other.id), where)
        back() // opens the rail: nothing of the other person lies below
        assertEquals(Destination.Home(other.id), where)

        compose.runOnUiThread { on!!.app.backToProfiles(profile.id) }
        returned("profile-Demo")
        fake.press(Key.DirectionCenter)
        assertEquals("chosen later, it starts at home as well", Destination.Home(profile.id), where)
    }

    @Test
    fun `a locked profile asks for its PIN before it returns`() {
        lockFirst()
        inside(Destination.MyList(profile.id))
        reopen()
        returned("profile-Demo")
        fake.press(Key.DirectionCenter)
        assertEquals(Destination.Pin(profile.id, PinPurpose.UNLOCK), where)
        assertNull("not before the PIN", on!!.container.activeProfileId)
        back()
        assertEquals(Destination.Profiles(profile.id), where)
        fake.press(Key.DirectionCenter)
        pin("1234")
        fake.waitFor("home")
        assertEquals(Destination.MyList(profile.id), where)
    }

    @Test
    fun `the picker comes first whatever the app opens with, and only then`() {
        StartScreen.entries.forEach { setting ->
            fake.container.settings.updateDevice { it.copy(startScreen = setting) }
            if (on == null) inside(Destination.MyList(profile.id))
            reopen()
            assertEquals("$setting", Destination.Profiles(profile.id), where)
        }
        // Closed again before anyone chose: the place waits on.
        returned("profile-Demo")
        fake.press(Key.DirectionCenter)
        assertEquals(Destination.MyList(profile.id), where)
        // Started from nothing, as after a restart of the TV, the setting counts.
        val fresh = AppViewModel(AppContainer(androidx.test.core.app.ApplicationProvider.getApplicationContext(), fake.store))
        assertEquals(Destination.Home(profile.id), fresh.destination.value)
    }

    @Test
    fun `at home the focus returns to its row and tile`() {
        inside(Destination.Home(profile.id))
        fake.waitFor("home")
        fake.waitFor("home-backdrop")
        fake.press(Key.DirectionDown, 2)
        fake.press(Key.DirectionRight, 3)
        val before = homeFocus()
        assertTrue("moved: $before", before.isNotEmpty())
        reopen()
        returned("profile-Demo")
        fake.press(Key.DirectionCenter)
        fake.waitFor("home")
        compose.idleUntil { homeFocus() == before }
    }

    /** The tile the page says has the focus. */
    private fun homeFocus(): List<String> = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }.filter { it.startsWith("tile-") }

    @Test
    fun `what was playing leads back to the title at home`() {
        fake.show()
        compose.runOnUiThread {
            app.section(profile.id, Destination.Home(profile.id))
            app.play(profile.id, PlayRequest(film().id, film().name, 0))
        }
        reopen()
        compose.runOnUiThread { on!!.app.choose(profile) }
        assertEquals(Destination.Home(profile.id, film().id), where)
    }

    @Test
    fun `the search has its text and results again`() {
        inside(Destination.Search(profile.id))
        val type = fake.container.phoneRemote.text!!
        compose.runOnUiThread { type("Xant"); Unit }
        fake.waitFor("tile-Xanten")
        fake.press(Key.DirectionDown, 3)
        val found = focusedTag()
        reopen()
        returned("profile-Demo")
        fake.press(Key.DirectionCenter)
        returned(found)
    }

    @Test
    fun `a child returns, and everyone else is behind an adult's PIN`() {
        childInside()
        val third = Profile("9c3e4d8fa01b2c3d4e5f60717b2d2e6f", jellyfin.serverId, "Alex", colorIndex = 2).also { fake.container.profiles.save(it, "token-alex") }
        val ask = Destination.Pin(other.id, PinPurpose.LEAVE_KIDS)
        reopen()
        assertEquals(Destination.Profiles(other.id), where)
        // Neither a profile without a PIN, nor the way to other servers, options or new profiles.
        val ways: List<AppViewModel.() -> Unit> = listOf(
            { choose(profile(third.id)) }, { addProfile() }, { options(profile(other.id)) }, { options(profile(third.id)) }, { options(profile(profile.id)) },
            { go(Destination.Servers) }, { go(Destination.Home(third.id)) }, { go(Destination.Pin(third.id, PinPurpose.UNLOCK)) },
        )
        ways.forEachIndexed { index, way ->
            compose.runOnUiThread { on!!.app.way() }
            assertEquals("way $index", ask, where)
            back()
            assertTrue("back on the picker, not inside", where is Destination.Profiles)
            assertNull(on!!.container.activeProfileId)
        }
        compose.runOnUiThread { on!!.app.choose(profile(other.id)) }
        assertEquals(Destination.Page(other.id, PageScope.FILMS), where)
        assertEquals(other.id, on!!.container.settings.device.value.kidsInside)
        compose.runOnUiThread { on!!.app.backToProfiles(null) }
        assertEquals("inside again, the way out asks as always", ask, where)
    }

    @Test
    fun `an adult's PIN opens the profile that was chosen`() {
        childInside()
        val third = Profile("9c3e4d8fa01b2c3d4e5f60717b2d2e6f", jellyfin.serverId, "Alex", colorIndex = 2).also { fake.container.profiles.save(it, "token-alex") }
        reopen()
        compose.runOnUiThread { on!!.app.choose(profile(third.id)) }
        pin("1234")
        assertEquals(Destination.Home(third.id), where)
        assertNull(on!!.container.settings.device.value.kidsInside)
    }

    @Test
    fun `an adult's own PIN is enough for their profile`() {
        childInside()
        reopen()
        compose.runOnUiThread { on!!.app.choose(profile(profile.id)) }
        assertEquals(Destination.Pin(profile.id, PinPurpose.UNLOCK), where)
        pin("1234")
        assertEquals(Destination.Home(profile.id), where)
        assertNull(on!!.container.settings.device.value.kidsInside)
    }

    @Test
    fun `a child's own PIN cannot be walked around with Back`() {
        childInside(own = "5678")
        val locked = Destination.Pin(other.id, PinPurpose.UNLOCK)
        reopen()
        compose.runOnUiThread { on!!.app.choose(profile(other.id)) }
        assertEquals(locked, where)
        back()
        assertEquals(Destination.Profiles(other.id), where)
        assertNull(on!!.container.activeProfileId)
    }

    @Test
    fun `a series returns to its season and episode`() {
        inside(Destination.Details(profile.id, jellyfin.item("Xanten").id))
        fake.waitFor("details-episodes")
        walk("season-0")
        fake.press(Key.DirectionRight)
        returned("season-1")
        fake.waitFor("tile-Xanten 2.1")
        fake.press(Key.DirectionDown)
        fake.press(Key.DirectionRight, 2)
        val episode = focusedTag()
        assertTrue(episode, episode.startsWith("tile-Xanten 2."))
        reopen()
        returned("profile-Demo")
        fake.press(Key.DirectionCenter)
        returned(episode)
    }

    @Test
    fun `Android is left little to keep, however deep someone went`() {
        inside(Destination.Home(profile.id))
        jellyfin.items.filter { it.type == "Movie" }.take(40).forEach { film ->
            compose.runOnUiThread { app.open(Destination.Details(profile.id, film.id)) }
            compose.waitForIdle()
        }
        val saved = reopen().savedBytes
        assertTrue("$saved bytes; Android allows about 500,000", saved < 150_000)
    }

    @Test
    fun `every kind of page returns with its focus`() {
        jellyfin.liveTv = live
        jellyfin.music = songs
        live.recordings += jellyfin.items.filter { it.type == "Movie" }.take(12).map { it.id }
        val shows = jellyfin.items.filter { it.type == "Series" }
        jellyfin.items += (0 until 12).map { n ->
            val series = shows[n % shows.size]
            FakeJellyfin.Item(
                "e9$n".padEnd(32, '0'), "Folge $n", type = "Episode", seriesId = series.id, seasonNumber = 9, episodeNumber = n, missing = true,
                premiere = LocalDate.now().plusDays(n / 2L).atTime(12, 0).toInstant(ZoneOffset.UTC), libraryId = series.libraryId,
            )
        }
        repeat(6) { n ->
            live.seriesTimers["s$n"] = buildJsonObject {
                put("Id", "s$n")
                put("Name", "Series $n")
                put("ChannelId", live.channels.first().id)
                put("ChannelName", live.channels.first().name)
            }
        }
        fake.show()
        compose.runOnUiThread { app.enter(profile) }
        val film = film()
        val album = songs.album("Harbour Lights")
        val pages = listOf(
            Destination.Page(profile.id, PageScope.SERIES),
            Destination.Genres(profile.id, films = true),
            Destination.ComingSoon(profile.id),
            Destination.Details(profile.id, film.id),
            Destination.Person(profile.id, film.people.first().personId, film.people.first().name),
            Destination.MyMedia(profile.id),
            Destination.LiveTv(profile.id),
            Destination.Guide(profile.id),
            Destination.Recordings(profile.id),
            Destination.Music(profile.id),
            Destination.MusicLists(profile.id, MusicList.ALBUMS),
            Destination.MusicItem(profile.id, album.id),
            Destination.Settings(profile.id, Destination.Home(profile.id)),
        )
        val lost = pages.mapNotNull { page ->
            val now = on?.app ?: app
            compose.runOnUiThread { now.section(profile.id, page) }
            repeat(20) { Thread.sleep(50); compose.waitForIdle() }
            fake.press(Key.DirectionDown, 3)
            fake.press(Key.DirectionRight, 1)
            val before = where()
            assertTrue("no focus on $page", before.isNotEmpty())
            reopen()
            compose.runOnUiThread { on!!.app.choose(profile) }
            val back = runCatching { compose.idleUntil { where() == before } }.isSuccess
            page.takeUnless { back }
        }
        assertEquals(emptyList<Destination>(), lost)
    }

    /** Every tag around the focus, from the inside out: a title can be in two rows. */
    private fun where(): List<String> = compose.onAllNodes(isFocused(), useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
        generateSequence(node) { it.parent }.mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
    }
}
