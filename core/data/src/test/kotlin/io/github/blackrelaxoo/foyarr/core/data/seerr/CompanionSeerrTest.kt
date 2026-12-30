package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.data.library.ImageUrls
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallenge
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion.Download
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion.Release
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion.Season
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion.Title
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The plugin Foyarr Companion, played by a fake that answers exactly as its contract says. */
class CompanionSeerrTest {
    private val setup = SeerrSetup()
    private val plugin = setup.companion.also { setup.jellyfin.companion = it }

    @After fun close() = setup.close()

    @Test
    fun `found by its capabilities, and gone only when the server says so`() = runBlocking {
        val there = (setup.find() as CompanionAnswer.There).plugin
        assertEquals("0.1.0-alpha.1", there.version)
        assertEquals("ok", there.seerr)
        assertEquals("the pictures are no ability of their own", SeerrAbility.entries.toSet(), there.can)

        plugin.features = emptyList()
        plugin.seerr = "not_configured"
        assertTrue("there, but without a Seerr", (setup.find() as CompanionAnswer.There).plugin.can.isEmpty())
        plugin.features = listOf("search", "something-of-later")
        assertEquals(setOf(SeerrAbility.SEARCH), (setup.find() as CompanionAnswer.There).plugin.can)

        plugin.apiVersions = listOf(2)
        assertEquals("only versions this app does not speak", CompanionAnswer.NotThere, setup.find())
        setup.jellyfin.companion = null
        assertEquals(CompanionAnswer.NotThere, setup.find())
        setup.jellyfin.companion = plugin
        assertEquals("not signed in says nothing about the plugin", CompanionAnswer.Unknown, setup.find(token = "old"))
        setup.jellyfin.unreachable = true
        assertEquals(CompanionAnswer.Unknown, setup.find())
    }

    /** Nobody asked for the plugin: only what the person does leads to "Sign in once more". */
    @Test
    fun `looking for it behind an expired proxy session stays quiet, using it does not`() = runBlocking {
        val asked = CopyOnWriteArrayList<ProxyChallenge>()
        val watching = launch(Dispatchers.Unconfined) { setup.monitor.challenges.collect { asked += it } }
        for (mode in listOf(FakeProxy.Mode.CLOUDFLARE_ACCESS, FakeProxy.Mode.PANGOLIN, FakeProxy.Mode.NETBIRD)) {
            setup.jellyfinHost.mode = mode
            asked.clear()
            assertEquals(CompanionAnswer.Unknown, setup.find())
            assertTrue(asked.isEmpty())
            assertEquals(SeerrProblem.PROXY, setup.plugin().search("sternwarte").problem)
            assertEquals(1, asked.size)
            setup.cookies.importFromWebView(setup.jellyfinHost.appUrl, "${setup.jellyfinHost.sessionCookie}=${setup.jellyfinHost.createSession()}")
            plugin.titles += Title("movie", 1, "Sternwarte")
            assertEquals("Sternwarte", setup.plugin().search("sternwarte").value.first().name)
            assertTrue(setup.find() is CompanionAnswer.There)
            setup.jellyfinHost.expireSessions()
        }
        watching.cancel()
    }

    @Test
    fun `search and one title, with everything the contract knows`() = runBlocking {
        val here = setup.film("Sternwarte", 603)
        plugin.titles += Title("movie", 603, "Sternwarte", state = "available")
        plugin.titles += Title(
            "series", 1399, "Sternwarte: Die Serie", state = "downloading",
            seasons = listOf(
                Season(1, "available"),
                Season(3, "downloading", total = 10, here = 5, downloading = 2, download = Download(percent = 40, secondsLeft = 1500, count = 2)),
                Season(4, "not_released", release = Release("2027-03-12", "tv", region = null), requestable = false),
                Season(5, "none", here = null),
            ),
            download = Download(percent = 40, secondsLeft = 1500, count = 2),
        )
        val source = setup.plugin()
        val found = source.search("sternwarte").value
        assertEquals(listOf(SeerrStatus.HERE to here, SeerrStatus.REQUESTED to null), found.map { it.status to it.itemId })
        assertEquals("de-DE", plugin.received.last().url.queryParameter("language"))
        val film = source.title(SeerrKind.FILM, 603).value
        assertEquals(listOf("Drama"), film.genres)
        assertEquals(104, film.runtimeMinutes)
        assertTrue(film.seasons.isEmpty())
        val series = source.title(SeerrKind.SERIES, 1399).value
        assertEquals(SeerrState.DOWNLOADING, series.state)
        assertTrue("season 5 is left to ask for", series.requestable)
        assertEquals(SeerrSeason(3, "Staffel 3", SeerrState.DOWNLOADING, 10, 5, 2, SeerrDownload(percent = 40, secondsLeft = 1500, count = 2)), series.seasons[1])
        assertEquals(SeerrRelease("2027-03-12", SeerrRelease.Kind.TV), series.seasons[2].release)
        assertNull(series.seasons[3].here)
        assertEquals("DE", plugin.received.last().url.queryParameter("region"))
        assertEquals("TMDB is down", SeerrProblem.NOT_ANSWERING, source.title(SeerrKind.FILM, 404).problem)
    }

    @Test
    fun `requests - with very many, what is under way is still there`() = runBlocking {
        plugin.titles += listOf(Title("movie", 1, "Lange her", state = "searching"), Title("movie", 2, "Da", state = "available"))
        plugin.requests += FakeCompanion.Request(1, setup.sam, "movie", 1, "searching")
        fun asked() = plugin.received.count { it.url.encodedPath.endsWith("/v1/requests") }
        (2..50).forEach { plugin.requests += FakeCompanion.Request(it, setup.sam, "movie", 2, "available") }
        assertEquals(50, setup.plugin().mine().value.size)
        assertEquals("one question is enough", 1, asked())
        (51..60).forEach { plugin.requests += FakeCompanion.Request(it, setup.sam, "movie", 2, "available") }
        val mine = setup.plugin().mine().value
        assertEquals(3, asked())
        assertEquals((60 downTo 11) + 1, mine.map { it.requestId })
    }

    @Test
    fun `requests - every state, a title Seerr could not name`() = runBlocking {
        val states = SeerrState.entries.filter { it != SeerrState.NONE && it != SeerrState.BLOCKED }
        states.forEachIndexed { index, state ->
            plugin.titles += Title("movie", 100 + index, "Film $index", state = state.code)
            plugin.requests += FakeCompanion.Request(index + 1, setup.sam, "movie", 100 + index, state.code, availableAt = Instant.parse("2026-12-28T10:00:00Z").takeIf { state == SeerrState.HERE }, unnamed = index == 3)
        }
        plugin.titles += Title("movie", 200, "Von Kim", state = "waiting")
        plugin.requests += FakeCompanion.Request(90, "somebody-else", "movie", 200, "waiting")
        plugin.requests += FakeCompanion.Request(91, setup.sam, "movie", 200, "of_a_later_version")
        val mine = setup.plugin().mine().value
        assertEquals("newest first, nobody else's", listOf(91) + (states.size downTo 1), mine.map { it.requestId })
        assertEquals("an unknown state is as good as searching", listOf(SeerrState.SEARCHING) + states.reversed(), mine.map { it.state })
        assertNull(mine.first { it.requestId == 4 }.name)
        assertEquals(Instant.parse("2026-12-28T10:00:00Z").toEpochMilli(), mine.first { it.state == SeerrState.HERE }.availableAtMs)
    }

    @Test
    fun `asking for a film, single seasons and a whole series`() = runBlocking {
        plugin.titles += Title("movie", 1, "Leuchtturm")
        plugin.titles += Title("series", 2, "Hafen", seasons = listOf(Season(0, "none"), Season(1, "none"), Season(2, "none"), Season(3, "none")))
        val source = setup.plugin()
        assertEquals(SeerrAnswer.Yes(Unit), source.request(SeerrKind.FILM, 1))
        assertEquals(SeerrAnswer.Yes(Unit), source.request(SeerrKind.SERIES, 2, listOf(2)))
        assertEquals(listOf(2), plugin.requests.last().seasons!!.map { it.number })
        assertEquals("the rest", SeerrAnswer.Yes(Unit), source.request(SeerrKind.SERIES, 2))
        assertEquals("specials are never part of all", listOf(1, 3), plugin.requests.last().seasons!!.map { it.number })
        assertEquals(SeerrProblem.ALREADY_ASKED, source.request(SeerrKind.SERIES, 2).problem)
        assertEquals(SeerrProblem.ALREADY_ASKED, source.request(SeerrKind.FILM, 1).problem)
        assertTrue(plugin.requests.all { it.userId == setup.sam })
    }

    @Test
    fun `every refusal has its reason`() = runBlocking {
        plugin.titles += listOf(Title("movie", 1, "Da", state = "available"), Title("movie", 2, "Gesperrt", state = "blocked"), Title("movie", 3, "Fehlt"))
        var troubles = 0
        val source = setup.plugin(onTrouble = { troubles++ })
        assertEquals(SeerrProblem.ALREADY_HERE, source.request(SeerrKind.FILM, 1).problem)
        assertEquals(SeerrProblem.BLOCKED, source.request(SeerrKind.FILM, 2).problem)
        plugin.people[setup.sam] = FakeCompanion.Person(movieQuota = FakeCompanion.Quota(3, 3))
        assertEquals(SeerrAnswer.No(SeerrProblem.QUOTA, SeerrQuota(3, 7, 3, 0)), source.request(SeerrKind.FILM, 3))
        assertEquals(SeerrQuota(3, 7, 3, 0), source.me().value.filmQuota)
        plugin.people[setup.sam] = FakeCompanion.Person(movies = false, wholeSeriesOnly = true)
        assertEquals(SeerrProblem.NOT_ALLOWED, source.request(SeerrKind.FILM, 3).problem)
        assertEquals(SeerrMe(known = true, mayFilms = false, maySeries = true, wholeSeriesOnly = true), source.me().value)
        plugin.people.clear()
        assertEquals(SeerrProblem.USER_UNKNOWN, source.request(SeerrKind.FILM, 3).problem)
        assertFalse(source.me().value.known)
        assertEquals(0, troubles)

        plugin.people[setup.sam] = FakeCompanion.Person()
        val expected = mapOf("seerr_not_configured" to SeerrProblem.NOT_SET_UP, "seerr_unreachable" to SeerrProblem.NOT_ANSWERING, "seerr_key_rejected" to SeerrProblem.KEY_REJECTED, "seerr_error" to SeerrProblem.NOT_ANSWERING)
        for ((code, problem) in expected) {
            plugin.trouble = code
            assertEquals(problem, source.search("da").problem)
        }
        assertEquals("time to ask what it can do", 4, troubles)
        plugin.trouble = null
        setup.jellyfin.companion = null
        assertEquals("uninstalled meanwhile", SeerrProblem.NOT_SET_UP, source.search("da").problem)
        assertEquals(5, troubles)
    }

    @Test
    fun `too many questions - waits as long as it is told, once`() = runBlocking {
        plugin.titles += Title("movie", 1, "Leuchtturm")
        plugin.tooMany = 1
        assertEquals(1, setup.plugin().search("leucht").value.size)
        plugin.tooMany = 1
        plugin.retryAfter = 600
        assertEquals("ten minutes are too long", SeerrProblem.BUSY, setup.plugin().search("leucht").problem)
    }

    @Test
    fun `pictures come through Jellyfin with its sign-in, larger where the tile is`() = runBlocking {
        plugin.titles += Title("movie", 1, "Leuchtturm")
        val title = setup.plugin().search("leucht").value.single()
        val images = ImageUrls(setup.address)
        val small = images.url(title.poster!!, 200)
        assertEquals(setup.address.resolve("FoyarrCompanion/v1/images/poster/p1.jpg").toString(), small)
        assertTrue(images.url(title.poster!!, 500).endsWith("/poster-large/p1.jpg"))
        assertTrue(images.url(title.backdrop!!, 1920).endsWith("/backdrop-large/b1.jpg"))
        assertEquals("the token is added like for every other question", 200, setup.client.newCall(Request.Builder().url(small).build()).execute().use { it.code })
        plugin.features = plugin.features - "images"
        assertNull("the title is on the tile then", setup.plugin().search("leucht").value.single().poster)
        assertNull("only the plugin's own pictures", OutsideImages.ofPlugin("https://example.com/p1.jpg"))
        assertNull(OutsideImages.ofPlugin("/FoyarrCompanion/v1/images/../../../Users"))
    }

    @Test
    fun `discover and trends`() = runBlocking {
        val here = setup.film("Schon da", 1)
        plugin.titles += listOf(Title("movie", 1, "Schon da", state = "available"), Title("movie", 2, "Fehlt"), Title("series", 3, "Kommt", date = "2027-03-01", seasons = listOf(Season(1, "none"))))
        plugin.trending += listOf("movie" to 1, "movie" to 2, "series" to 3)
        plugin.comingSoon += "series" to 3
        plugin.services += mapOf(8 to "Netflix", 9 to "Prime Video")
        plugin.popular[8] = listOf("movie" to 1, "series" to 3)
        plugin.trends += listOf("series" to 3, "movie" to 1)
        val source = setup.plugin()
        assertEquals(listOf("Fehlt", "Kommt"), source.trending().value.titles.map { it.name })
        assertEquals(listOf("Kommt"), source.comingSoon(SeerrKind.SERIES).value.titles.map { it.name })
        assertEquals("2027-03-01", source.comingSoon(SeerrKind.SERIES).value.titles.single().releaseDate)
        assertEquals(listOf(SeerrService(8, "Netflix"), SeerrService(9, "Prime Video")), source.services(SeerrKind.FILM).value)
        assertEquals(listOf("Schon da"), source.popularOn(8, SeerrKind.FILM).value.titles.map { it.name })
        assertEquals(SeerrTrends(films = listOf(here), series = emptyList(), mixed = listOf(here)), source.trends(setup.library))
    }
}
