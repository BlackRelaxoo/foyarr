package io.github.blackrelaxoo.foyarr

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsSelected
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Device test of 0.4.0-alpha.5: on a series' page the season selector ended at season 10, and from
 * there the focus could not get back to "Resume". With 25 seasons, the arrows of a remote and as a TV.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class)
class SeasonSelectorTest : FocusOnTv() {
    private val series = "Langstrecke"

    @Before fun manySeasons() {
        jellyfin.addSeries(series, seasons = SEASONS, episodes = 6)
    }

    private fun openSeries() {
        start(Destination.Details(profile.id, jellyfin.item(series).id))
        fake.waitFor("details-episodes")
        returned("details-play")
    }

    /** The tab has the focus, all of it is on the screen, and its season is the chosen one. */
    private fun onTab(index: Int) {
        returned("season-$index")
        fake.node("season-$index").assertIsSelected()
        val tab = bounds("season-$index")
        val page = bounds("details")
        assertTrue("season-$index has a size: $tab", tab.width > 20f && tab.height > 10f)
        assertTrue("season-$index is on the screen: $tab", tab.left >= 0f && tab.right <= page.right)
    }

    @Test
    fun `every season is reached with Right, and Left leads all the way back`() {
        openSeries()
        fake.press(Key.DirectionDown)
        onTab(0)
        for (index in 1 until SEASONS) {
            fake.press(Key.DirectionRight)
            onTab(index)
        }
        fake.press(Key.DirectionRight)
        onTab(SEASONS - 1)
        fake.shot("122-season-selector-last")
        for (index in SEASONS - 2 downTo 0) {
            fake.press(Key.DirectionLeft)
            onTab(index)
        }
        assertEquals("the rail stays closed on the way", 0, compose.onAllNodes(androidx.compose.ui.test.hasTestTag("rail-open")).fetchSemanticsNodes().size)
    }

    @Test
    fun `from every season Up leads to Resume and Down to its episodes`() {
        openSeries()
        fake.press(Key.DirectionDown)
        onTab(0)
        for (index in 0 until SEASONS) {
            if (index > 0) fake.press(Key.DirectionRight)
            onTab(index)
            fake.press(Key.DirectionUp)
            returned("details-play")
            fake.press(Key.DirectionDown)
            onTab(index)
            compose.idleUntil { jellyfin.itemsShown(index + 1) }
            fake.press(Key.DirectionDown)
            returned("details-episodes")
            fake.press(Key.DirectionUp)
            onTab(index)
        }
    }

    private fun io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin.itemsShown(season: Int): Boolean =
        episodes(series).first { it.seasonNumber == season }.let { first ->
            compose.onAllNodes(androidx.compose.ui.test.hasTestTag("tile-${first.name}"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }

    @Test
    fun `a series continued in season 23 opens with that season in sight`() {
        val episode = jellyfin.episodes(series).first { it.seasonNumber == 22 && it.episodeNumber == 6 }
        jellyfin.setData("demo", episode.name) { it.copy(played = true, playCount = 1, lastPlayed = java.time.Instant.now()) }
        openSeries()
        fake.press(Key.DirectionDown)
        onTab(22)
        fake.press(Key.DirectionUp)
        returned("details-play")
    }

    private companion object {
        const val SEASONS = 25
    }
}
