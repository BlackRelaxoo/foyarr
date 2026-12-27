package io.github.blackrelaxoo.foyarr

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrConfig
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSeerr
import java.net.InetAddress
import mockwebserver3.Dispatcher
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** IDEAS S6 in the whole app: the Top 10 from the trends on Home, Films and Series, each its own. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class)
class TrendsScreensTest : FocusOnTv() {
    private val seerr = FakeSeerr()
    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = seerr.handle(request)
        }
        start(InetAddress.getByName("127.0.0.1"), 0)
    }

    @After fun closeSeerr() = web.close()

    @Before fun trends() {
        fake.paint()
        (1..14).forEach { jellyfin.addSeries("Trendserie $it", seasons = 1, episodes = 2) }
        var film = 0
        var series = 0
        jellyfin.items.replaceAll { item ->
            when {
                item.type == "Movie" -> item.copy(tmdb = 1000 + ++film)
                item.name.startsWith("Trendserie") && item.type == "Series" -> item.copy(tmdb = 2000 + ++series)
                else -> item
            }
        }
        // The server has every third film and every second series of what is trending.
        for (rank in 1..60) {
            seerr.trending += "movie" to if (rank % 3 == 0) 1040 - rank / 3 else 9000 + rank
            seerr.trending += "tv" to if (rank % 2 == 0 && rank <= 28) 2000 + rank / 2 else 9000 + rank
        }
        fake.container.seerrStore.save(fake.container.servers.server.value!!.key, SeerrConfig(ServerAddress.parse("http://127.0.0.1:${web.port}")!!, seerr.apiKey))
    }

    private fun title(row: String) = compose.onAllNodes(hasTestTag("row-title") and hasAnyAncestor(hasTestTag(row)), useUnmergedTree = true).fetchSemanticsNodes()
        .joinToString { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") }

    /** Down to the Top 10, and the titles it shows, first first. */
    private fun topTen(shot: String?): List<String> {
        // While rows still load, the way down is not all there yet.
        compose.idleUntil {
            if (!focused("row-top-ten")) fake.press(Key.DirectionDown)
            focused("row-top-ten")
        }
        compose.waitForIdle()
        shot?.let(fake::shot)
        val tile = SemanticsMatcher("a tile") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("tile-") == true }
        return compose.onAllNodes(tile and hasAnyAncestor(hasTestTag("row-top-ten")), useUnmergedTree = true).fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.left }.map { it.config[SemanticsProperties.TestTag].removePrefix("tile-") }
    }

    private fun open(page: PageScope) = open(Destination.Page(profile.id, page))
    private fun films(vararg numbers: Int) = numbers.map { number -> jellyfin.items.first { it.tmdb == number }.name }

    @Test
    fun `Home mixes, Films and Series have their own, and the title says what it is based on`() {
        start(Destination.Home(profile.id))
        fake.waitFor("home")
        // The first visit does not wait for Jellyseerr; from the next one on it is there.
        compose.waitUntil(20_000) { fake.store.has("trends-${profile.id}") }
        open(PageScope.FILMS)
        assertEquals(films(1039, 1038, 1037, 1036), topTen("123-top-ten-trends-films").take(4))
        assertEquals("Top 10 films trending worldwide", title("row-top-ten"))
        open(PageScope.SERIES)
        assertEquals((1..4).map { "Trendserie $it" }, topTen("123-top-ten-trends-series").take(4))
        assertEquals("Top 10 series trending worldwide", title("row-top-ten"))
        open(Destination.Home(profile.id))
        assertEquals(listOf("Trendserie 1", films(1039).single(), "Trendserie 2"), topTen("123-top-ten-trends-home").take(3))
        assertEquals("Top 10 trending worldwide", title("row-top-ten"))
        val asked = seerr.received.count { it.url.encodedPath.endsWith("/trending") }
        open(PageScope.FILMS)
        topTen(shot = null)
        assertEquals("asked once a day", asked, seerr.received.count { it.url.encodedPath.endsWith("/trending") })
    }

    @Test
    @Config(qualifiers = "de-w960dp-h540dp-land-television-xhdpi")
    fun `German titles`() {
        start(Destination.Home(profile.id))
        compose.waitUntil(20_000) { fake.store.has("trends-${profile.id}") }
        open(PageScope.FILMS)
        topTen("123-top-ten-trends-films-de")
        assertEquals("Top 10 Filme – weltweit im Trend", title("row-top-ten"))
        open(Destination.Home(profile.id))
        topTen(shot = null)
        assertEquals("Top 10 – weltweit im Trend", title("row-top-ten"))
    }

    @Test
    fun `a kids' profile never asks Jellyseerr`() {
        fake.container.settings.updateProfile(profile.id) { it.copy(kids = true) }
        start(Destination.Home(profile.id))
        fake.waitFor("home")
        open(PageScope.FILMS)
        fake.press(Key.DirectionDown, 4)
        assertTrue(seerr.received.isEmpty())
    }
}
