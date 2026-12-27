package io.github.blackrelaxoo.foyarr

import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeLiveTv
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeMusic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Device test of 0.4.0-alpha.1: pages scroll fully back to their top, and Back returns to the entry
 * a screen or menu was opened from. In the whole app, with the arrows of a remote, and as a TV:
 * only with the leanback feature does Compose scroll the way it does on a TV.
 */
abstract class FocusOnTv {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    protected val jellyfin = FakeJellyfin().apply {
        generate(films = 80, series = 6)
        addSeries("Xanten", seasons = 2, episodes = 5)
    }
    protected val live = FakeLiveTv(jellyfin.serverId).apply {
        fill()
        enabledUsers += jellyfin.user("demo").id
        recordingUsers += jellyfin.user("demo").id
    }
    protected val songs = FakeMusic(jellyfin.serverId).fill()
    protected val fake = AppOnFakeServer(compose, jellyfin)
    protected val profile = fake.addProfile("demo")
    protected val app get() = ViewModelProvider(compose.activity)[AppViewModel::class.java]

    @Before fun aTv() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>().packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
    }

    @After fun close() {
        compose.runOnUiThread { fake.container.stopMusic() }
        fake.close()
    }

    protected fun start(destination: Destination) {
        fake.show()
        open(destination)
    }

    protected fun open(destination: Destination) {
        compose.runOnUiThread { app.section(profile.id, destination) }
        compose.waitForIdle()
    }

    protected fun focused(tag: String): Boolean = compose.onAllNodes(hasTestTag(tag) and (isFocused() or hasAnyDescendant(isFocused())), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** Moves with [key] until [tag] has the focus, as a person would. */
    protected fun walk(tag: String, key: Key = Key.DirectionDown, limit: Int = 60) {
        repeat(limit) {
            if (focused(tag)) return
            fake.press(key)
        }
        throw AssertionError("$tag not reached")
    }

    /** OK opens [inside]; Back brings back [tag], focused and on screen, at the place it had. */
    protected fun thereAndBack(tag: String, inside: String) {
        val before = bounds(tag)
        fake.press(Key.DirectionCenter)
        fake.waitFor(inside)
        fake.back()
        returned(tag)
        assertEquals("$tag stays where it was", before, bounds(tag))
    }

    protected fun returned(tag: String) {
        compose.waitUntil("the focus back on $tag", 15_000) {
            compose.waitForIdle()
            focused(tag)
        }
        fake.node(tag).assertIsDisplayed()
    }

    protected fun bounds(tag: String): Rect = fake.node(tag).fetchSemanticsNode().let { Rect(it.positionInRoot, androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) }

    /** How far the page [page] is scrolled; 0 is its top. */
    protected fun scrolled(page: String): Float = fake.node(page).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    /** Opened at its top; down through the page and up again, it is fully at its top again. */
    protected fun downAndUp(page: String, first: String, title: String = first, steps: Int = 14) {
        returned(first)
        assertEquals("$page opens at its top", 0f, scrolled(page))
        val opened = bounds(title)
        fake.press(Key.DirectionDown, steps)
        assertTrue("$page scrolls", scrolled(page) > 0f)
        fake.press(Key.DirectionUp, steps + 2)
        assertEquals("$page is back at its top", 0f, scrolled(page))
        assertEquals("$page looks as it did", opened, bounds(title))
    }

    protected fun film() = jellyfin.items.first { it.type == "Movie" && it.people.isNotEmpty() }
}

/** With the focus on the top row, a page is scrolled fully to its top. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class)
class PageTopTest : FocusOnTv() {
    @Test
    fun `a film's page is back at its top`() {
        start(Destination.Details(profile.id, film().id))
        fake.waitFor("details-info")
        downAndUp("details-page", "details-play", "details-facts")
    }

    @Test
    fun `a series' page is back at its top`() {
        start(Destination.Details(profile.id, jellyfin.item("Xanten").id))
        fake.waitFor("details-episodes")
        downAndUp("details-page", "details-play", "details-facts")
    }

    @Test
    fun `a person's page is back at its top`() {
        val person = film().people.first()
        // Enough films for several lines.
        jellyfin.items.replaceAll { if (it.type == "Movie") it.copy(people = listOf(person)) else it }
        start(Destination.Person(profile.id, person.personId, person.name))
        fake.waitFor("person-page")
        compose.idleUntil { focused("person-page") }
        downAndUp("person-page", "person-page", "person-name", steps = 6)
    }

    @Test
    fun `the Live TV page is back at its top`() {
        jellyfin.liveTv = live
        start(Destination.LiveTv(profile.id))
        fake.waitFor("row-on-now")
        downAndUp("live-tv", "button-guide")
    }

    @Test
    fun `the music page and an album are back at their top`() {
        jellyfin.music = songs
        songs.favorites += "${jellyfin.user("demo").id}/${songs.track("Lanterns").id}"
        start(Destination.Music(profile.id))
        fake.waitFor("row-new")
        downAndUp("music", "button-shuffle-all")
        open(Destination.MusicItem(profile.id, songs.album("Harbour Lights").id))
        fake.waitFor("line-Open Water 2")
        downAndUp("music-item", "music-play")
    }

    @Test
    fun `settings - back at the top line the title shows again`() {
        start(Destination.Settings(profile.id, Destination.Home(profile.id)))
        fake.waitFor("settings")
        downAndUp("settings", "setting-reduce-motion", steps = 20)
    }
}

/** Back returns to the entry a screen or menu was opened from. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class)
class FocusReturnTest : FocusOnTv() {
    @Test
    fun `settings - every sub-page returns to its line`() {
        start(Destination.Settings(profile.id, Destination.Home(profile.id)))
        fake.waitFor("settings")
        for (line in listOf("setting-advanced", "setting-home-sections", "setting-audio-key", "setting-phone-remote", "setting-licences")) {
            walk(line)
            val before = bounds(line)
            fake.press(Key.DirectionCenter)
            fake.waitGone(line)
            fake.back()
            returned(line)
            assertEquals("$line stays where it was", before, bounds(line))
        }
        walk("setting-diagnostics", Key.DirectionUp)
        thereAndBack("setting-diagnostics", "diag-back")
        // Leaving the settings and opening them again starts at the top.
        fake.back()
        fake.waitGone("settings")
        open(Destination.Settings(profile.id, Destination.Home(profile.id)))
        returned("setting-reduce-motion")
    }

    @Test
    fun `settings - lists inside lists`() {
        start(Destination.Settings(profile.id, Destination.Home(profile.id)))
        fake.waitFor("settings")
        walk("setting-home-sections")
        fake.press(Key.DirectionCenter)
        fake.waitFor("section-continue")
        walk("section-recent_series")
        thereAndBack("section-recent_series", "item-menu")
        fake.back()
        returned("setting-home-sections")
        walk("setting-licences")
        fake.press(Key.DirectionCenter)
        fake.waitFor("licence-Foyarr")
        fake.press(Key.DirectionDown, 12)
        val line = compose.onNode(isFocused()).fetchSemanticsNode().config[SemanticsProperties.TestTag]
        thereAndBack(line, "licence-text")
        fake.back()
        returned("setting-licences")
        // A sub-page opened again starts at its top.
        fake.press(Key.DirectionCenter)
        returned("licence-Foyarr")
    }

    @Test
    fun `details - menus, a similar title and a person return to where they were opened`() {
        start(Destination.Details(profile.id, film().id))
        fake.waitFor("details-info")
        returned("details-play")
        walk("details-more", Key.DirectionRight)
        thereAndBack("details-more", "item-menu")
        fake.press(Key.DirectionDown)
        walk("details-subtitles", Key.DirectionRight)
        thereAndBack("details-subtitles", "item-menu")
        // Down to the last line of the page, and one to the right.
        fake.press(Key.DirectionDown, 6)
        fake.press(Key.DirectionRight)
        val at = compose.onNode(isFocused()).fetchSemanticsNode().positionInRoot
        val before = app.destination.value
        fake.press(Key.DirectionCenter)
        compose.idleUntil { app.destination.value != before }
        fake.waitFor("details-page")
        fake.press(Key.DirectionDown, 2)
        fake.back()
        compose.waitUntil("back at the same tile", 15_000) {
            compose.waitForIdle()
            compose.onAllNodes(isFocused()).fetchSemanticsNodes().singleOrNull()?.positionInRoot == at
        }
    }

    @Test
    fun `library - a title far down, the filters and the view return to where they were opened`() {
        start(Destination.Browse(profile.id, films = true))
        fake.waitFor("browse-view")
        compose.waitUntil("tiles", 15_000) { compose.waitForIdle(); compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
        fake.press(Key.DirectionUp, 3)
        walk("browse-view", Key.DirectionRight)
        thereAndBack("browse-view", "item-menu")
        // The view button is above the letters: a step left leads to the tiles.
        fake.press(Key.DirectionDown)
        fake.press(Key.DirectionLeft, 2)
        fake.press(Key.DirectionDown, 5)
        val at = compose.onNode(isFocused()).fetchSemanticsNode().positionInRoot
        fake.press(Key.DirectionCenter)
        fake.waitFor("details-play")
        fake.back()
        compose.waitUntil("back at the same tile", 15_000) {
            compose.waitForIdle()
            compose.onAllNodes(isFocused()).fetchSemanticsNodes().singleOrNull()?.positionInRoot == at
        }
    }

    @Test
    fun `Live TV and music - Back returns to the button or row`() {
        jellyfin.liveTv = live
        jellyfin.music = songs
        start(Destination.LiveTv(profile.id))
        returned("button-guide")
        walk("button-recordings", Key.DirectionRight)
        thereAndBack("button-recordings", "recordings")
        thereAndBack("button-recordings", "recordings")
        open(Destination.Music(profile.id))
        returned("button-shuffle-all")
        walk("button-albums", Key.DirectionRight)
        thereAndBack("button-albums", "music-list")
        fake.waitFor("row-new")
        fake.press(Key.DirectionDown)
        fake.press(Key.DirectionRight)
        val at = compose.onNode(isFocused()).fetchSemanticsNode().positionInRoot
        fake.press(Key.DirectionCenter)
        fake.waitFor("music-item")
        fake.back()
        compose.waitUntil("back at the same tile", 15_000) {
            compose.waitForIdle()
            compose.onAllNodes(isFocused()).fetchSemanticsNodes().singleOrNull()?.positionInRoot == at
        }
    }

    @Test
    fun `profile menu - the PIN, diagnostics and Cancel return to their button`() {
        fake.show()
        compose.runOnUiThread { app.options(profile) }
        returned("menu-pin")
        thereAndBack("menu-pin", "key-1")
        walk("menu-remove", Key.DirectionRight)
        thereAndBack("menu-remove", "remove-cancel")
        fake.press(Key.DirectionCenter)
        returned("remove-cancel")
        fake.press(Key.DirectionCenter)
        returned("menu-remove")
        walk("menu-diagnostics", Key.DirectionRight)
        thereAndBack("menu-diagnostics", "diag-back")
        fake.back()
        returned("profile-Demo")
    }

    @Test
    fun `servers - rename, add and diagnostics return to their line, Back to the plus`() {
        fake.show()
        compose.runOnUiThread { app.go(Destination.Servers) }
        fake.waitFor("settings")
        walk("servers-add")
        thereAndBack("servers-add", "use-remote")
        walk("servers-diagnostics")
        thereAndBack("servers-diagnostics", "diag-back")
        val rename = "server-rename-${fake.container.servers.server.value!!.key}"
        walk(rename, Key.DirectionUp)
        thereAndBack(rename, "server-name")
        fake.back()
        returned("profile-new")
    }

    @Test
    fun `adding a profile - Back and the address entry return to where they were opened`() {
        fake.show()
        compose.runOnUiThread { app.go(Destination.Profiles(profile.id)) }
        returned("profile-Demo")
        fake.press(Key.DirectionRight)
        returned("profile-new")
        fake.press(Key.DirectionCenter)
        fake.waitFor("use-remote")
        fake.back()
        returned("profile-new")
    }

    @Test
    fun `screens Back can no longer lead to are forgotten`() {
        fake.show()
        val a = Destination.Details(profile.id, film().id)
        val b = Destination.Details(profile.id, jellyfin.item("Xanten").id)
        open(a)
        val first = app.screenKey(a)
        compose.runOnUiThread { app.open(b) }
        compose.waitForIdle()
        compose.runOnUiThread { app.back(profile.id) }
        compose.waitForIdle()
        assertEquals("the same visit", first, app.screenKey(a))
        open(a)
        compose.runOnUiThread { app.section(profile.id, Destination.Home(profile.id)) }
        compose.waitForIdle()
        open(a)
        assertTrue("a new visit", first != app.screenKey(a))
    }

    @Test
    fun `home - after playing something, Back returns to the title opened since`() {
        start(Destination.Home(profile.id))
        fake.waitFor("home-backdrop")
        val played = homeTile()
        compose.runOnUiThread { app.play(profile.id, PlayRequest(jellyfin.items.first { it.name == played }.id, played, 0)) }
        compose.runOnUiThread { app.playbackEnded(profile.id, jellyfin.items.first { it.name == played }.id, null) }
        fake.waitFor("home")
        fake.press(Key.DirectionRight, 3)
        val opened = homeTile()
        assertTrue("moved on from $played", opened != played)
        fake.press(Key.DirectionCenter)
        fake.waitFor("details-more")
        fake.back()
        fake.waitFor("home")
        repeat(5) { Thread.sleep(50); compose.waitForIdle() }
        assertEquals(opened, homeTile())
    }

    /** The title of the tile with the focus on the home screen. */
    private fun homeTile(): String = compose.onNode(isFocused(), useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.TestTag].removePrefix("tile-")

    @Test
    fun `library filters - Back from genre and decade returns to their line, then to the button`() {
        start(Destination.Browse(profile.id, films = true))
        fake.waitFor("browse-view")
        compose.waitUntil("tiles", 15_000) { compose.waitForIdle(); compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
        fake.press(Key.DirectionUp, 3)
        walk("browse-filter", Key.DirectionRight)
        fake.press(Key.DirectionCenter)
        walk("filter-decade")
        fake.press(Key.DirectionCenter)
        fake.waitFor("decade-any")
        fake.back()
        returned("filter-decade")
        fake.back()
        returned("browse-filter")
    }

    @Test
    fun `my media - a library returns to its tile, also with a menu opened inside`() {
        start(Destination.MyMedia(profile.id))
        fake.waitFor("tile-Serien")
        walk("tile-Serien", Key.DirectionRight)
        val before = app.destination.value
        fake.press(Key.DirectionCenter)
        compose.idleUntil { app.destination.value != before }
        fake.waitGone("tile-Serien")
        fake.back()
        returned("tile-Serien")
    }

    /** A receiver that takes Dolby, which Robolectric's device does not report. */
    private fun withReceiver() {
        val reported = fake.container.capabilities.copy(audioPassthrough = setOf("ac3", "eac3"))
        AppContainer::class.java.getDeclaredField("capabilities\$delegate").apply { isAccessible = true }.set(fake.container, lazyOf(reported))
    }

    @Test
    fun `sound check - Back returns to the format, then to its line, then to Advanced playback`() {
        withReceiver()
        start(Destination.Settings(profile.id, Destination.Home(profile.id)))
        fake.waitFor("settings")
        walk("setting-advanced")
        fake.press(Key.DirectionCenter)
        fake.waitFor("setting-tv-scales")
        walk("setting-sound-check")
        val line = bounds("setting-sound-check")
        fake.press(Key.DirectionCenter)
        fake.waitFor("soundcheck-eac3")
        walk("soundcheck-eac3")
        fake.press(Key.DirectionCenter)
        fake.waitFor("item-menu")
        fake.back()
        returned("soundcheck-eac3")
        fake.back()
        returned("setting-sound-check")
        assertEquals("the list stays where it was", line, bounds("setting-sound-check"))
        fake.back()
        returned("setting-advanced")
        // Opened again, Advanced playback starts at its top.
        fake.press(Key.DirectionCenter)
        returned("setting-tv-scales")
        assertEquals(0f, scrolled("settings"))
    }

    @Test
    fun `search - a result returns to its tile`() {
        start(Destination.Search(profile.id, "Xanten"))
        fake.waitFor("tile-Xanten")
        walk("tile-Xanten")
        fake.press(Key.DirectionCenter)
        fake.waitFor("details-play")
        fake.back()
        returned("tile-Xanten")
    }
}
