package io.github.blackrelaxoo.foyarr

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.update.Updates
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeReleases
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeReleases.Release
import io.github.blackrelaxoo.foyarr.update.AppUpdates
import io.github.blackrelaxoo.foyarr.update.REPOSITORY_IS_PUBLIC
import io.github.blackrelaxoo.foyarr.update.UpdateInstaller
import io.github.blackrelaxoo.foyarr.update.UpdateState
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * New versions of the app (IDEAS A2) as a release build offers them: the whole app against a fake
 * GitHub. Only Android's own installer is a stand-in.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class)
class UpdatesOnTvTest : FocusOnTv() {
    private val github = FakeReleases()
    private var now = 1_800_000_000_000L
    private val installer = object : UpdateInstaller {
        var allowed = true
        var refuses = false
        val installed = CopyOnWriteArrayList<ByteArray>()
        override fun allowed() = allowed
        override fun openPermission(): Boolean { allowed = true; return true }
        override suspend fun install(apk: File, failed: () -> Unit) {
            if (refuses) throw SecurityException("not now")
            installed += apk.readBytes()
        }
    }
    private val notes = """
        A test version.

        ## What's new

        - **Every season can be reached.** The tabs of a series scroll now, however many
          seasons there are.
        - **Top 10 from real trends.** With Jellyseerr set up.

        ## Fixed

        - Back leaves the player while a title loads.
    """.trimIndent()

    @After fun closeGithub() = github.close()

    private fun updates(version: String = "0.4.0-alpha.6") = AppUpdates(
        enabled = true, updates = Updates(fake.container.httpClient, version, github.list, github.host), settings = fake.container.settings,
        folder = File(compose.activity.cacheDir, "update"), installer = installer, scope = CoroutineScope(Dispatchers.IO), clock = { now }, testVersion = "-" in version,
    )

    private fun home() {
        fake.container.createUpdates = { updates() }
        start(Destination.Home(profile.id))
        fake.waitFor("row-title")
    }

    private fun shown(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** Time in which the notice would have come. */
    private fun rest() {
        repeat(20) {
            Thread.sleep(20)
            compose.mainClock.advanceTimeBy(200)
            compose.waitForIdle()
        }
    }

    @Test
    fun `on start a notice says what is new, and Update now installs it`() {
        github.releases += Release("0.4.0-alpha.7", notes)
        home()
        fake.waitFor("update-notice")
        fake.waitFor("update-news")
        listOf("Foyarr 0.4.0-alpha.7 is here", "• Every season can be reached", "• Top 10 from real trends").forEach { compose.onNode(hasText(it), useUnmergedTree = true).assertExists() }
        compose.onNodeWithTag("update-now").assertIsFocused()
        fake.shot("125-update-notice")
        // The rail stays closed under it.
        fake.press(Key.DirectionLeft)
        assertFalse(shown("rail-open"))
        fake.press(Key.DirectionCenter)
        fake.waitFor("update")
        compose.idleUntil { installer.installed.isNotEmpty() }
        assertArrayEquals(github.apk, installer.installed.single())
        compose.idleUntil { fake.container.updates.state.value.step == UpdateState.Step.INSTALLING }
        fake.back()
        fake.waitFor("home")
        rest()
        assertFalse("asked once", shown("update-notice"))
    }

    @Test
    fun `Later leaves the entry in the rail, which installs it from any screen`() {
        github.releases += Release("0.4.0-alpha.7", notes)
        home()
        fake.waitFor("update-notice")
        fake.press(Key.DirectionRight)
        compose.onNodeWithTag("update-later").assertIsFocused()
        fake.press(Key.DirectionCenter)
        fake.waitGone("update-notice")
        assertTrue("the focus is back on Home", compose.onAllNodes(hasTestTag("home"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        open(Destination.Page(profile.id, PageScope.FILMS))
        fake.waitFor("page-films")
        fake.press(Key.Menu)
        compose.onNodeWithTag("rail-settings").assertIsSelected()
        fake.press(Key.DirectionUp)
        compose.onNodeWithTag("rail-together").assertIsSelected()
        fake.press(Key.DirectionUp)
        compose.onNodeWithTag("rail-update").assertIsSelected()
        fake.shot("125-update-rail")
        fake.press(Key.DirectionCenter)
        fake.waitFor("update")
        compose.idleUntil { installer.installed.isNotEmpty() }
        fake.shot("125-update-installing")
        fake.back()
        fake.waitFor("page-films")
    }

    @Test
    @Config(qualifiers = "de-w960dp-h540dp-land-television-xhdpi")
    fun `the notice in German, Back means later, and a day of rest for this version only`() {
        github.releases += Release("0.4.0-alpha.7", notes)
        home()
        fake.waitFor("update-notice")
        compose.onNodeWithTag("update-now").assertTextContains("Jetzt aktualisieren", substring = true)
        compose.onNodeWithTag("update-later").assertTextContains("Später", substring = true)
        fake.shot("125-update-notice-de")
        fake.back()
        fake.waitGone("update-notice")
        assertFalse("Back closed the notice, nothing else", shown("leave-notice"))
        fake.press(Key.DirectionLeft)
        compose.onNodeWithTag("rail-update").assertExists()
        fake.shot("125-update-rail-de")

        fun due(after: Long): Boolean {
            now += after
            val again = updates()
            again.checkDaily()
            compose.idleUntil { again.state.value.available != null }
            return again.state.value.notice
        }
        assertFalse("the next start, an hour later", due(60 * 60 * 1000L))
        assertTrue("two days later", due(48 * 60 * 60 * 1000L))
        github.releases += Release("0.4.0-alpha.8")
        now -= 48 * 60 * 60 * 1000L
        assertTrue("a newer one is news", due(0))
    }

    @Test
    fun `long notes leave the buttons on the screen, in the notice and after it`() {
        github.releases += Release("0.4.0-alpha.7", "## What's new\n" + "- Something that takes more than one line on every television there is. ".plus("And it goes on and on. ".repeat(8)).plus("\n").repeat(15))
        installer.refuses = true
        home()
        fun onScreen(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().let { assertTrue("$tag at $it", it.top > 0.dp && it.bottom < 520.dp && it.bottom - it.top > 30.dp) }
        fake.waitFor("update-notice")
        onScreen("update-now")
        fake.press(Key.DirectionCenter)
        fake.waitFor("update-notes")
        compose.idleUntil { fake.container.updates.state.value.step == UpdateState.Step.FAILED }
        fake.shot("125-update-long-notes")
        onScreen("update-go")
        val notes = fake.node("update-notes").getUnclippedBoundsInRoot()
        assertTrue("$notes", notes.top > 0.dp && notes.bottom < compose.onNodeWithTag("update-go").getUnclippedBoundsInRoot().top)
    }

    @Test
    fun `the notice waits until nobody presses anything`() {
        github.releases += Release("0.4.0-alpha.7", notes)
        fake.container.createUpdates = { updates() }
        // From the first moment on, the clock only moves with the presses.
        fake.show()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { app.section(profile.id, Destination.Home(profile.id)) }
        var pressed = 0
        while (pressed < 12) {
            fake.press(if (pressed % 2 == 0) Key.DirectionDown else Key.DirectionUp)
            compose.mainClock.advanceTimeBy(300)
            Thread.sleep(20)
            if (fake.container.updates.state.value.notice) pressed++
            assertFalse("while moving", shown("update-notice"))
        }
        compose.mainClock.autoAdvance = true
        fake.waitFor("update-notice")
    }

    @Test
    fun `nothing newer, no notice and no entry`() {
        github.releases += listOf(Release("0.4.0-alpha.6"), Release("0.4.0-alpha.5"))
        home()
        compose.idleUntil { github.received.isNotEmpty() }
        rest()
        assertFalse(shown("update-notice"))
        assertFalse(shown("rail-update"))
    }

    @Test
    fun `a kids' profile hears nothing of it`() {
        fake.container.settings.updateProfile(profile.id) { it.copy(kids = true) }
        github.releases += Release("0.4.0-alpha.7", notes)
        home()
        compose.idleUntil { fake.container.updates.state.value.available != null }
        rest()
        assertFalse(shown("update-notice"))
        fake.press(Key.DirectionLeft)
        fake.waitFor("rail-open")
        assertFalse(shown("rail-update"))
        compose.runOnUiThread { app.enter(profile); app.go(Destination.Update(profile.id)) }
        assertFalse("not by any way", app.destination.value is Destination.Update)
    }

    private fun settings() {
        open(Destination.Settings(profile.id, Destination.Home(profile.id)))
        fake.waitFor("settings")
        compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("setting-updates"))
    }

    private fun click(tag: String) {
        val action = compose.onNodeWithTag(tag).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
        compose.runOnUiThread { action() }
        compose.waitForIdle()
    }

    @Test
    fun `the settings look when asked - no answer, nothing new, then one with permission first`() {
        github.private = true
        home()
        settings()
        compose.onNodeWithTag("setting-updates").assertTextContains("Check for updates")
        fake.shot("125-update-setting")
        click("setting-updates")
        fake.waitFor("update")
        compose.idleUntil { fake.container.updates.state.value.step == UpdateState.Step.NO_ANSWER }
        github.private = false
        click("update-go")
        compose.idleUntil { fake.container.updates.state.value.step == UpdateState.Step.UP_TO_DATE }

        github.releases += Release("0.4.0-alpha.7", notes)
        installer.allowed = false
        click("update-go")
        fake.waitFor("update-notes")
        fake.shot("91-update")
        click("update-go")
        fake.waitFor("update-allow")
        fake.shot("92-update-allow")
        click("update-allow")

        // Broken on the way, then refused by Android: a message each, and nothing installed.
        val right = github.checksum
        github.checksum = "0".repeat(64)
        click("update-go")
        compose.idleUntil { fake.container.updates.state.value.step == UpdateState.Step.FAILED }
        github.checksum = right
        installer.refuses = true
        click("update-go")
        compose.idleUntil { fake.container.updates.state.value.let { it.step == UpdateState.Step.FAILED && it.progress == 1f } }
        assertTrue(installer.installed.isEmpty())
        installer.refuses = false
        click("update-go")
        compose.idleUntil { installer.installed.isNotEmpty() }
        assertArrayEquals(github.apk, installer.installed.single())

        fake.back()
        fake.waitFor("settings")
        assertFalse("who looked for it needs no notice", fake.container.updates.state.value.notice)
    }

    @Test
    fun `test versions for whoever runs one, until switched off`() {
        github.releases += Release("0.5.0-alpha.1")
        fun found(version: String): String? = updates(version).let { again ->
            again.check()
            compose.idleUntil { again.state.value.step !in setOf(UpdateState.Step.CHECKING) && (again.state.value.available != null || again.state.value.step == UpdateState.Step.UP_TO_DATE) }
            again.state.value.available?.version
        }
        assertEquals("0.5.0-alpha.1", found("0.4.0-alpha.6"))
        assertNull(found("0.4.0"))
        fake.container.settings.updateDevice { it.copy(updatePreReleases = false) }
        assertNull(found("0.4.0-alpha.6"))
        fake.container.settings.updateDevice { it.copy(updatePreReleases = true) }
        assertEquals("0.5.0-alpha.1", found("0.4.0"))
    }

    @Test
    fun `switched on, but not in a debug build like this one, and the settings say why`() {
        assertTrue(REPOSITORY_IS_PUBLIC)
        assertTrue(BuildConfig.DEBUG)
        assertFalse(fake.container.updates.enabled)
        start(Destination.Home(profile.id))
        fake.waitFor("home")
        settings()
        compose.onNodeWithTag("setting-updates").assertTextContains("Check for updates")
        compose.onNodeWithTag("setting-updates").assertTextContains("Off in debug builds", substring = true)
        click("setting-updates")
        fake.node("update").assertDoesNotExist()
        assertTrue("nobody was asked", github.received.isEmpty())
    }
}
