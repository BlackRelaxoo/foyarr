package io.github.blackrelaxoo.foyarr

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrConfig
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion.Arrival
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion.Download
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion.Person
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion.Quota
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion.Release
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion.Request
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion.Season
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion.Title
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phase D of milestone 5 on screen: S1 to S5 through the plugin, as `docs/API.md` there describes it. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class)
class RequestsOnTvTest : FocusOnTv() {
    private val plugin = FakeCompanion(jellyfin)
    private val sam get() = profile.id
    private val soon = LocalDate.now().plusDays(40).toString()

    @Before fun aPlugin() {
        fake.paint()
        jellyfin.companion = plugin
        plugin.people[sam] = Person()
        plugin.titles += listOf(
            Title("movie", 1, "Nordlicht", state = "downloading", download = Download(percent = 64, secondsLeft = 700), requestable = false),
            Title("movie", 2, "Leuchtfeuer", state = "waiting", requestable = false),
            Title("movie", 3, "Morgenland", date = soon, state = "not_released", release = Release(soon, "digital"), requestable = false),
            Title("movie", 4, "Kaltes Wasser"),
            Title(
                "series", 5, "Hafenstadt", state = "downloading", download = Download(percent = 40), availability = "partly_available", requestable = true,
                seasons = listOf(Season(1, "available", here = 10), Season(2, "downloading", here = 5, downloading = 5, download = Download(percent = 40), requestable = false), Season(3, "none"), Season(4, "none")),
            ),
            Title("movie", 6, "Winterreise", date = soon, availability = "none"),
            Title("series", 7, "Die Bucht", seasons = listOf(Season(1, "none"))),
        )
    }

    private fun texts(tag: String): String = compose.onAllNodes(hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes()
        .joinToString(" | ") { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") }

    private fun request(id: Int, tmdb: Int, state: String, type: String = "movie", edit: (Request) -> Request = { it }) {
        plugin.requests += edit(Request(id, sam, type, tmdb, state))
    }

    /** Home with the plugin known from an earlier start, as it is on every day but the first. */
    private fun home() {
        kotlinx.coroutines.runBlocking { fake.container.checkPlugin(profile) }
        start(Destination.Home(sam))
        fake.waitFor("home")
    }

    private fun waitText(tag: String, part: String) {
        val said = runCatching { compose.idleUntil { part in texts(tag) } }
        assertTrue("$tag says “$part”, not: ${texts(tag)}", said.isSuccess)
    }

    private fun page(kind: SeerrKind, id: Int) {
        compose.runOnUiThread { app.open(Destination.Outside(sam, kind, id)) }
        fake.waitFor("outside")
    }

    private fun allRequests() {
        request(9, 1, "downloading") { it.copy(download = Download(percent = 64, secondsLeft = 700)) }
        request(2, 2, "waiting")
        request(3, 3, "not_released") { it.copy(release = Release(soon, "digital")) }
        request(4, 5, "partly_available", "series") { it.copy(seasons = listOf(Season(1, "available", here = 10), Season(2, "partly_available", here = 5))) }
    }

    @Test
    fun `your requests on Home - each with what is going on`() {
        allRequests()
        home()
        fake.waitFor("row-requests")
        walk("row-requests")
        waitText("row-requests", "Downloading · 64 % · about 12 min left")
        waitText("row-requests", "Waiting for approval")
        waitText("row-requests", "Out digitally on")
        fake.shot("201-home-requests")
        fake.press(Key.DirectionCenter)
        fake.waitFor("outside-progress")
        fake.shot("202-outside-downloading")
        fake.back()
        returned("row-requests")
    }

    @Test
    @Config(qualifiers = "de-w960dp-h540dp-land-television-xhdpi")
    fun `your requests in German`() {
        allRequests()
        home()
        fake.waitFor("row-requests")
        walk("row-requests")
        waitText("row-requests", "Wird geladen · 64 %")
        fake.shot("201-home-requests-de")
        page(SeerrKind.SERIES, 5)
        waitText("outside-status", "Staffel 1 da")
        fake.shot("204-outside-series-de")
    }

    @Test
    fun `the plugin is new - its row and button come without moving what has the focus`() {
        allRequests()
        start(Destination.Home(sam))
        fake.waitFor("button-discover")
        fake.press(Key.DirectionDown)
        open(Destination.Search(sam))
        open(Destination.Home(sam))
        fake.waitFor("row-requests")
    }

    @Test
    fun `asked again every minute only while something downloads and the row is to be seen`() {
        allRequests()
        home()
        fake.waitFor("row-requests")
        walk("row-requests")
        fun asked() = plugin.received.count { it.url.encodedPath.endsWith("/v1/requests") }
        compose.waitForIdle()
        val before = asked()
        plugin.change(9) { it.copy(download = Download(percent = 71, secondsLeft = 300)) }
        compose.mainClock.advanceTimeBy(61_000)
        waitText("row-requests", "71 %")
        assertEquals(before + 1, asked())
        plugin.change(9) { it.copy(state = "searching", download = null) }
        compose.mainClock.advanceTimeBy(61_000)
        waitText("row-requests", "Searching")
        // Only the look for news every five minutes asks now.
        val still = asked()
        compose.mainClock.advanceTimeBy(5 * 60_000L)
        compose.waitForIdle()
        assertTrue("nothing downloads any more", asked() - still <= 1)
    }

    @Test
    fun `a missing film is asked for with one press`() {
        home()
        page(SeerrKind.FILM, 4)
        waitText("outside-status", "Missing")
        returned("outside-request")
        fake.shot("203-outside-missing")
        fake.press(Key.DirectionCenter)
        waitText("outside-note", "Requested.")
        waitText("outside-status", "Waiting for approval")
        returned("outside-back")
        assertEquals(sam, plugin.requests.single().userId)
        fake.press(Key.DirectionCenter)
        fake.waitFor("row-requests")
        walk("row-requests")
        waitText("row-requests", "Waiting for approval")
    }

    @Test
    fun `a series asks which seasons`() {
        home()
        page(SeerrKind.SERIES, 5)
        waitText("outside-status", "Season 1 here")
        returned("outside-request")
        fake.shot("204-outside-series")
        fake.press(Key.DirectionCenter)
        fake.waitFor("season-4")
        fake.node("season-2").assertDoesNotExist()
        fake.shot("205-outside-seasons")
        walk("season-4")
        fake.press(Key.DirectionCenter)
        waitText("outside-note", "Requested.")
        assertEquals(listOf(4), plugin.requests.single().seasons?.map { it.number })
    }

    @Test
    fun `whole series only - nothing to choose`() {
        plugin.people[sam] = Person(wholeSeriesOnly = true)
        home()
        page(SeerrKind.SERIES, 7)
        waitText("outside-status", "Season 1")
        returned("outside-request")
        fake.press(Key.DirectionCenter)
        waitText("outside-note", "Requested.")
    }

    @Test
    fun `a press before Seerr said what the person may - it waits, and asks for the whole series`() {
        plugin.people[sam] = Person(wholeSeriesOnly = true)
        home()
        val held = java.util.concurrent.CountDownLatch(1)
        plugin.beforeMe = { held.await(20, java.util.concurrent.TimeUnit.SECONDS) }
        page(SeerrKind.SERIES, 5)
        waitText("outside-status", "Season 1 here")
        returned("outside-request")
        fake.press(Key.DirectionCenter)
        compose.waitForIdle()
        fake.node("season-3").assertDoesNotExist()
        assertTrue(plugin.requests.isEmpty())
        held.countDown()
        waitText("outside-note", "Requested.")
        fake.node("season-3").assertDoesNotExist()
        assertEquals(1, plugin.requests.size)
    }

    @Test
    fun `limits and refusals are said before the press`() {
        plugin.people[sam] = Person(movieQuota = Quota(3, 1))
        home()
        page(SeerrKind.FILM, 4)
        waitText("outside-note", "Requested so far: 1 of 3 films in 7 days")
        fake.shot("206-outside-quota")
        plugin.people[sam] = Person(movieQuota = Quota(3, 3))
        fake.back()
        page(SeerrKind.FILM, 6)
        waitText("outside-note", "limit")
        returned("outside-back")
        plugin.people[sam] = Person(movies = false)
        fake.back()
        page(SeerrKind.FILM, 4)
        waitText("outside-note", "may not request films")
        fake.node("outside-request").assertDoesNotExist()
        plugin.people.remove(sam)
        fake.back()
        page(SeerrKind.FILM, 6)
        waitText("outside-note", "Seerr does not know")
    }

    @Test
    fun `Seerr is away - the page says so and tries again`() {
        home()
        plugin.trouble = "seerr_unreachable"
        page(SeerrKind.FILM, 4)
        fake.waitFor("outside-retry")
        fake.shot("207-outside-no-answer")
        returned("outside-retry")
        plugin.trouble = null
        fake.press(Key.DirectionCenter)
        waitText("outside-status", "Missing")
        returned("outside-request")
    }

    @Test
    fun `it arrived - a quiet notice, also over a film, and a button on Home that plays it`() {
        request(1, 1, "downloading")
        home()
        fake.waitFor("row-requests")
        compose.idleUntil { fake.container.seerrStore.profiles.value[sam]?.declined != null }
        val film = jellyfin.items.first { it.type == "Movie" }
        jellyfin.items.replaceAll { if (it.id == film.id) it.copy(tmdb = 1) else it }
        plugin.change("movie", 1) { it.copy(state = "available", download = null) }
        plugin.change(1) { it.copy(state = "available", availableAt = Instant.now()) }
        plugin.arrivals += Arrival("9-done", sam, "movie", 1, Instant.now().plusSeconds(1))
        compose.mainClock.advanceTimeBy(5 * 60_000L)
        waitText("remote-notice", "“Nordlicht” is here now")
        fake.waitFor("button-arrived")
        waitText("row-requests", "Ready")
        fake.shot("208-arrived")
        compose.mainClock.advanceTimeBy(20_000)
        fake.press(Key.DirectionUp)
        walk("button-arrived", Key.DirectionRight)
        fake.press(Key.DirectionCenter)
        compose.waitUntil(15_000) { app.destination.value is Destination.Player }
        assertTrue(fake.container.seerrStore.profiles.value.getValue(sam).news.isEmpty())
    }

    @Test
    fun `declined - only a button on Home`() {
        request(2, 2, "waiting")
        home()
        fake.waitFor("row-requests")
        compose.idleUntil { fake.container.seerrStore.profiles.value[sam]?.declined != null }
        plugin.change(2) { it.copy(state = "declined") }
        compose.mainClock.advanceTimeBy(5 * 60_000L)
        waitText("button-arrived", "Leuchtfeuer")
        fake.node("remote-notice").assertDoesNotExist()
    }

    @Test
    fun `Discover - what is coming, what the world watches and each service`() {
        plugin.comingSoon += listOf("movie" to 6, "movie" to 3)
        plugin.trending += listOf("movie" to 4, "series" to 7, "movie" to 2)
        plugin.services[8] = "Beispielflix"
        plugin.popular[8] = listOf("movie" to 4, "movie" to 1)
        home()
        fake.waitFor("button-discover")
        fake.press(Key.DirectionUp)
        walk("button-discover", Key.DirectionRight)
        fake.press(Key.DirectionCenter)
        fake.waitFor("discover")
        compose.waitUntil("a row of films", 15_000) { compose.waitForIdle(); "Winterreise" in texts("discover") || focused("discover") && texts("home-title-block").isNotBlank() }
        fake.shot("209-discover")
        // A film straight from the menu: hold OK, "Request".
        val requests = plugin.requests.size
        compose.waitUntil("Kaltes Wasser in focus", 20_000) {
            if ("Kaltes Wasser" !in texts("home-title-block")) fake.press(Key.DirectionDown)
            "Kaltes Wasser" in texts("home-title-block")
        }
        compose.holdOk()
        fake.waitFor("menu-request")
        fake.shot("210-discover-menu")
        fake.press(Key.DirectionCenter)
        waitText("remote-notice", "Requested.")
        assertEquals(requests + 1, plugin.requests.size)
        // Details and back: the focus is where it was.
        fake.press(Key.DirectionCenter)
        fake.waitFor("outside")
        fake.back()
        fake.waitFor("discover")
        compose.waitUntil("the same film again", 15_000) { compose.waitForIdle(); "Kaltes Wasser" in texts("home-title-block") }
        fake.back()
        fake.waitFor("home")
        returned("button-discover")
    }

    @Test
    fun `a series of the library says which seasons are missing and asks for them`() {
        val series = jellyfin.items.first { it.type == "Series" && it.name == "Xanten" }
        jellyfin.items.replaceAll { if (it.id == series.id) it.copy(tmdb = 5) else it }
        home()
        compose.runOnUiThread { app.open(Destination.Details(sam, series.id)) }
        waitText("details-outside", "Season 1 here")
        fake.shot("211-details-seasons")
        walk("details-more", Key.DirectionRight)
        fake.press(Key.DirectionCenter)
        fake.waitFor("more-seasons")
        walk("more-seasons")
        fake.press(Key.DirectionCenter)
        fake.waitFor("seasons-all")
        fake.press(Key.DirectionCenter)
        waitText("remote-notice", "Requested.")
        assertEquals(listOf(3, 4), plugin.requests.single().seasons?.map { it.number })
        returned("details-more")
    }

    @Test
    fun `a kids' profile sees and asks nothing`() {
        allRequests()
        fake.container.settings.updateProfile(sam) { it.copy(kids = true) }
        start(Destination.Home(sam))
        fake.waitFor("home")
        compose.runOnUiThread { app.open(Destination.Discover(sam)) }
        compose.waitForIdle()
        fake.node("discover").assertDoesNotExist()
        fake.node("button-discover").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(6 * 60_000L)
        compose.waitForIdle()
        assertTrue("the plugin hears nothing from a kids' profile", plugin.received.isEmpty())
    }

    @Test
    fun `settings - the plugin was found, nothing to enter`() {
        start(Destination.Home(sam))
        compose.idleUntil { fake.container.seerr(profile) != null }
        plugin.features = emptyList()
        plugin.seerr = "not_configured"
        compose.runOnUiThread { app.go(Destination.Settings(sam, Destination.Home(sam), seerr = true)) }
        fake.waitFor("seerr-plugin")
        waitText("seerr-plugin-state", "connected")
        fake.shot("212-settings-plugin")
        returned("seerr-plugin-check")
        fake.press(Key.DirectionCenter)
        waitText("seerr-plugin-state", "not set up")
        assertEquals("nothing left that asks Seerr", null, fake.container.seerr(profile))
    }

    @Test
    fun `without the plugin the direct connection is asked, and the plugin comes first once it is there`() {
        jellyfin.companion = null
        fake.container.seerrStore.save(fake.container.servers.server.value!!.key, SeerrConfig(ServerAddress.parse("http://127.0.0.1:9")!!, "key"))
        start(Destination.Home(sam))
        fake.waitFor("home")
        compose.waitForIdle()
        val direct = fake.container.seerr(profile)
        assertTrue(direct is io.github.blackrelaxoo.foyarr.core.data.seerr.DirectSeerr)
        jellyfin.companion = plugin
        kotlinx.coroutines.runBlocking { fake.container.checkPlugin(profile) }
        assertTrue(fake.container.seerr(profile) is io.github.blackrelaxoo.foyarr.core.data.seerr.CompanionSeerr)
        assertFalse(fake.container.seerrStore.configs.value.isEmpty())
    }
}
