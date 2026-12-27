package io.github.blackrelaxoo.foyarr

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Owner, 2026-12-25: Back goes step by step to the top of Home; there the first asks and the second closes the app. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class)
class LeaveAppTest : FocusOnTv() {
    private val closed get() = compose.activity.isFinishing
    private fun noticed() = compose.onAllNodes(hasTestTag("leave-notice"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun home() {
        jellyfin.setData("demo", jellyfin.items.first { it.type == "Movie" }.name) { it.copy(positionTicks = 6_000_000_000, lastPlayed = java.time.Instant.now()) }
        start(Destination.Home(profile.id))
        fake.waitFor("row-title")
    }

    /** Back asks and closes nothing yet. */
    private fun asks() {
        fake.back()
        compose.waitForIdle()
        assertTrue("the notice is there", noticed())
        assertFalse(closed)
    }

    /** Back as often as this screen has something to close; none of it is the question. */
    private fun backHome() {
        repeat(4) { if (app.destination.value !is Destination.Home) fake.back() }
        fake.waitFor("home")
        assertFalse(noticed())
        assertFalse(closed)
    }

    @Test
    fun `further down Back leads to the top, then it asks, then it closes`() {
        home()
        fake.press(Key.DirectionDown, 2)
        fake.back()
        compose.waitForIdle()
        assertFalse("first back to the top", noticed())
        asks()
        fake.node("leave-notice").assertTextEquals("Press Back again to close Foyarr")
        fake.shot("124-leave-notice")
        fake.back()
        assertTrue(closed)
    }

    @Test
    @Config(qualifiers = "de-w960dp-h540dp-land-television-xhdpi")
    fun `the question goes after two seconds, and the next Back asks again`() {
        home()
        asks()
        fake.node("leave-notice").assertTextEquals("Nochmal Zurück zum Beenden")
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue("still there after a second", noticed())
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        assertFalse("gone soon after two", noticed())
        asks()
        fake.back()
        assertTrue(closed)
    }

    @Test
    fun `whoever moves on or opens the rail stays`() {
        home()
        asks()
        fake.press(Key.DirectionRight)
        compose.mainClock.advanceTimeBy(300)
        assertFalse(noticed())
        asks()
        fake.press(Key.DirectionLeft, 2)
        fake.waitFor("rail-open")
        fake.back()
        fake.waitGone("rail-open")
        assertFalse("Back closed the rail, not the app", closed)
        asks()
        fake.press(Key.Menu)
        fake.waitFor("rail-open")
        fake.back()
        fake.waitGone("rail-open")
        assertFalse(closed)
        asks()
    }

    @Test
    fun `from other pages and the player Back leads home first`() {
        home()
        fake.press(Key.DirectionCenter)
        fake.waitFor("player")
        backHome()
        open(Destination.Page(profile.id, PageScope.FILMS))
        fake.waitFor("page-films")
        backHome()
        asks()
        assertEquals(Destination.Home(profile.id), app.destination.value)
    }
}
