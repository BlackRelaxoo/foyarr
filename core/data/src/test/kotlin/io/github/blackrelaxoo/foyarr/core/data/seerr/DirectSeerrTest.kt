package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.network.CustomHeader
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeNetBird
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSeerr
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSeerr.Download
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSeerr.Season
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSeerr.Title
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** IDEAS C5 and S1 to S6 with a Seerr connected directly, against a fake Seerr built after its source. */
class DirectSeerrTest {
    private val setup = SeerrSetup()
    private val seerr get() = setup.seerr
    private val today = LocalDate.now()

    @After fun close() = setup.close()

    private suspend fun DirectSeerr.asked(id: Int) = mine().value.first { it.id == id }

    @Test
    fun `the check tells a wrong key, no Seerr and a proxy apart`() = runBlocking {
        assertEquals(SeerrCheck.OK, setup.direct().check())
        assertEquals(SeerrCheck.WRONG_KEY, setup.direct(setup.config.copy(apiKey = "nope")).check())
        assertEquals("that is Jellyfin", SeerrCheck.NOT_SEERR, setup.direct(setup.config.copy(address = setup.address)).check())
        setup.jellyfinHost.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        assertEquals(SeerrCheck.PROXY, setup.direct(setup.config.copy(address = setup.address)).check())
        setup.close()
        assertEquals(SeerrCheck.UNREACHABLE, setup.direct().check())
    }

    @Test
    fun `search shows what is in the library and what was asked for, in the TV's language`() = runBlocking {
        val here = setup.film("Sternwarte Nord", 9005)
        seerr.titles += listOf(Title(9005, "movie", "Sternwarte Nord", "2024-01-01"), Title(9006, "movie", "Sternwarte Süd", null, status = 3))
        val found = setup.direct().search("sternwarte").value
        assertEquals("people are left out", listOf("Sternwarte", "Sternwarte: Die Serie", "Sternwarte Nord", "Sternwarte Süd"), found.map { it.name })
        assertEquals(listOf(2026, 2025, 2024, null), found.map { it.year })
        assertEquals(listOf(SeerrStatus.NONE, SeerrStatus.NONE, SeerrStatus.HERE, SeerrStatus.REQUESTED), found.map { it.status })
        assertEquals("Seerr has not noticed it, the library knows", here, found[2].itemId)
        assertTrue(seerr.received.filter { it.url.encodedPath.endsWith("/search") }.all { it.url.queryParameter("language") == "de" })
    }

    @Test
    fun `a request counts for the person, and says why it was refused`() = runBlocking {
        val direct = setup.direct()
        assertEquals(SeerrAnswer.Yes(Unit), direct.request(SeerrKind.SERIES, 9002))
        assertEquals(SeerrSetup.SAM, seerr.requests.single().userId)
        assertEquals(listOf(1), seerr.requests.single().seasons)
        assertEquals(SeerrProblem.ALREADY_ASKED, direct.request(SeerrKind.SERIES, 9002).problem)
        assertEquals(SeerrStatus.REQUESTED, direct.search("die serie").value.single().status)

        seerr.titles += Title(9010, "movie", "Gesperrt", "2024-01-01", status = 6)
        assertEquals(SeerrProblem.BLOCKED, direct.request(SeerrKind.FILM, 9010).problem)
        seerr.permissions[SeerrSetup.SAM] = FakeSeerr.REQUEST_SERIES
        assertEquals(SeerrProblem.NOT_ALLOWED, direct.request(SeerrKind.FILM, 9001).problem)
        assertEquals(SeerrMe(known = true, mayFilms = false, maySeries = true), direct.me().value)
        seerr.permissions.clear()
        seerr.filmLimit[SeerrSetup.SAM] = 1
        assertEquals(SeerrAnswer.Yes(Unit), direct.request(SeerrKind.FILM, 9001))
        seerr.titles += Title(9011, "movie", "Einer zu viel", "2024-01-01")
        assertEquals(SeerrAnswer.No(SeerrProblem.QUOTA, SeerrQuota(1, 7, 1, 0)), direct.request(SeerrKind.FILM, 9011))
        assertEquals(SeerrQuota(1, 7, 1, 0), direct.me().value.filmQuota)
        assertNull("no limit", direct.me().value.seriesQuota)
    }

    @Test
    fun `somebody Seerr does not know never asks as the admin`() = runBlocking {
        val stranger = setup.direct(user = "00000000000000000000000000000009")
        assertFalse(stranger.me().value.known)
        assertEquals(SeerrProblem.USER_UNKNOWN, stranger.request(SeerrKind.FILM, 9001).problem)
        assertEquals(SeerrProblem.USER_UNKNOWN, stranger.mine().problem)
        assertTrue(seerr.requests.isEmpty())
        seerr.old = true
        assertEquals("older versions list their users", SeerrAnswer.Yes(Unit), setup.direct().request(SeerrKind.FILM, 9001))
        assertEquals(SeerrSetup.SAM, seerr.requests.single().userId)
    }

    @Test
    fun `every step of a film from the request to the library`() = runBlocking {
        val film = Title(9020, "movie", "Leuchtturm", "2026-01-10", releases = listOf(Triple("US", 4, today.minusDays(3).toString()), Triple("DE", 4, today.plusDays(20).toString()), Triple("DE", 5, today.plusDays(60).toString())))
        val later = Title(9021, "movie", "Leuchtturm 2", null, releases = listOf(Triple("US", 4, today.plusDays(40).toString()), Triple("DE", 5, today.plusDays(50).toString()), Triple("DE", 4, today.plusDays(45).toString())))
        val cinema = Title(9022, "movie", "Leuchtturm 3", today.plusDays(10).toString(), releases = listOf(Triple("DE", 3, today.plusDays(10).toString())))
        seerr.titles += listOf(film, later, cinema)
        val direct = setup.direct()
        listOf(9020, 9021, 9022).forEach { direct.request(SeerrKind.FILM, it) }

        val waiting = direct.asked(9020)
        assertEquals(SeerrState.WAITING, waiting.state)
        assertEquals("Leuchtturm", waiting.name)
        assertEquals(2026, waiting.year)
        assertTrue(waiting.backdrop!!.path!!.contains("/imageproxy/tmdb/t/p/w1280/b9020.jpg"))

        seerr.requests.forEach { seerr.decide(it, 2) }
        assertEquals("out in another country: it can be found", SeerrState.SEARCHING, direct.asked(9020).state)
        assertEquals(SeerrState.NOT_RELEASED, direct.asked(9021).state)
        assertEquals("digital before disc, in the person's country", SeerrRelease(today.plusDays(45).toString(), SeerrRelease.Kind.DIGITAL), direct.asked(9021).release)
        assertEquals(SeerrRelease(today.plusDays(10).toString(), SeerrRelease.Kind.CINEMA), direct.asked(9022).release)

        film.downloads += Download("d1", "downloading", 1000, 360, "00:12:30")
        assertEquals(SeerrState.DOWNLOADING, direct.asked(9020).state)
        assertEquals(SeerrDownload(SeerrDownload.Status.DOWNLOADING, 64, 750), direct.asked(9020).download)
        film.downloads[0] = Download("d1", "paused", 1000, 360, null)
        assertEquals(SeerrDownload(SeerrDownload.Status.PAUSED, 64), direct.asked(9020).download)
        film.downloads[0] = Download("d1", "warning", 1000, 360, null)
        assertEquals(SeerrDownload.Status.PROBLEM, direct.asked(9020).download!!.status)
        film.downloads[0] = Download("d1", "completed", 1000, 0, "00:00:00")
        assertEquals(SeerrState.PREPARING, direct.asked(9020).state)

        film.downloads.clear()
        val asked = seerr.requests.first { it.id == 9020 }
        seerr.decide(asked, 5, "2026-12-28T10:00:00.000Z")
        assertEquals(SeerrState.HERE, direct.asked(9020).state)
        assertEquals(Instant.parse("2026-12-28T10:00:00Z").toEpochMilli(), direct.asked(9020).availableAtMs)

        seerr.decide(seerr.requests.first { it.id == 9021 }, 3)
        assertEquals(SeerrState.DECLINED, direct.asked(9021).state)
        seerr.requests.first { it.id == 9022 }.status = 4
        assertEquals(SeerrState.FAILED, direct.asked(9022).state)
        film.status = 7
        assertEquals("deleted since", SeerrState.REMOVED, direct.asked(9020).state)
    }

    @Test
    fun `a series says which seasons are here, how many episodes, and what can still be asked for`() = runBlocking {
        val show = Title(
            9030, "tv", "Hafen", "2020-01-10", status = 4,
            seasons = listOf(Season(0, 3, "2020-01-01"), Season(1, 8, "2020-01-10", status = 5), Season(2, 10, "2022-01-10", status = 4), Season(3, 6, today.plusDays(30).toString()), Season(4, 0, null)),
        )
        seerr.titles += show
        setup.series("Hafen", 9030, seasons = 2, episodes = 5)
        val direct = setup.direct()
        assertEquals(SeerrAnswer.Yes(Unit), direct.request(SeerrKind.SERIES, 9030, listOf(3)))
        // A season pack is in the queue once per episode, with the same download.
        (6..10).forEach { show.downloads += Download("pack", "downloading", 5000, 2500, "1.02:00:00", season = 2, episode = it) }

        val details = direct.title(SeerrKind.SERIES, 9030).value
        assertEquals("specials are switched off, an empty season is only announced", listOf(1, 2, 3), details.seasons.map { it.number })
        assertEquals(listOf(SeerrState.HERE, SeerrState.DOWNLOADING, SeerrState.WAITING), details.seasons.map { it.state })
        val second = details.seasons[1]
        assertEquals(listOf(10, 5, 5), listOf(second.total, second.here, second.downloading))
        assertEquals(SeerrDownload(SeerrDownload.Status.DOWNLOADING, 50, 26 * 3600L), details.download)
        assertEquals(SeerrRelease(today.plusDays(30).toString(), SeerrRelease.Kind.TV), details.seasons[2].release)
        assertEquals(SeerrState.DOWNLOADING, details.state)
        assertFalse(details.requestable)
        assertEquals(listOf("Drama"), details.genres)
        assertEquals(48, details.runtimeMinutes)

        val asked = direct.asked(9030)
        assertEquals("only what was asked for", listOf(3), asked.seasons.map { it.number })
        seerr.specials = true
        assertEquals(listOf(0, 1, 2, 3), direct.title(SeerrKind.SERIES, 9030).value.seasons.map { it.number })
        seerr.partialRequests = false
        assertTrue(direct.me().value.wholeSeriesOnly)
    }

    @Test
    fun `other people's requests are not told, their downloads are`() = runBlocking {
        seerr.titles += listOf(Title(9040, "movie", "Von Kim", "2024-01-01", status = 3), Title(9041, "movie", "Abgelehnt", "2024-01-01"))
        seerr.requests += FakeSeerr.Asked(1, 8, "movie", 9040, status = 2)
        seerr.requests += FakeSeerr.Asked(2, 8, "movie", 9041, status = 3)
        val direct = setup.direct()
        assertTrue(direct.mine().value.isEmpty())
        val others = direct.title(SeerrKind.FILM, 9040).value
        assertEquals(SeerrState.SEARCHING, others.state)
        assertFalse(others.requestable)
        val declined = direct.title(SeerrKind.FILM, 9041).value
        assertEquals("not this person's business", SeerrState.NONE, declined.state)
        assertTrue(declined.requestable)
    }

    @Test
    fun `the lists of the Discover page leave out what is here`() = runBlocking {
        setup.film("Schon da", 9050)
        seerr.titles += listOf(
            Title(9050, "movie", "Schon da", "2024-01-01", services = setOf(8)), Title(9051, "movie", "Fehlt", "2024-01-01", services = setOf(8, 9)),
            Title(9052, "tv", "Kommt", today.plusDays(9).toString()), Title(9053, "movie", "Gesperrt", "2024-01-01", status = 6, services = setOf(8)),
        )
        seerr.trending += listOf("movie" to 9050, "person" to 1, "movie" to 9051, "tv" to 9052, "movie" to 9053) + (1..30).map { "movie" to it }
        seerr.upcoming += listOf("tv" to 9052, "movie" to 9051)
        seerr.services += mapOf(8 to "Netflix", 9 to "Prime Video", 337 to "Disney+")
        val direct = setup.direct()
        val first = direct.trending().value
        assertEquals(listOf("Fehlt", "Kommt"), first.titles.take(2).map { it.name })
        assertEquals(2, first.next)
        assertNull(direct.trending(2).value.next)
        assertEquals(listOf("Kommt"), direct.comingSoon(SeerrKind.SERIES).value.titles.map { it.name })
        assertEquals("the most important first", listOf("Netflix", "Prime Video", "Disney+"), direct.services(SeerrKind.FILM).value.map { it.name })
        assertEquals("here ones too, blocked ones never", listOf("Schon da", "Fehlt"), direct.popularOn(8, SeerrKind.FILM).value.titles.map { it.name })
        assertEquals("DE", seerr.received.last().url.queryParameter("watchRegion"))
        setup.direct(region = null).services(SeerrKind.FILM)
        assertEquals("else the region set in Seerr", "DE", seerr.received.last().url.queryParameter("watchRegion"))
    }

    @Test
    fun `the key goes only to Seerr, Jellyfin's token never does`() = runBlocking {
        setup.direct().search("sternwarte")
        assertTrue(seerr.received.all { it.headers["Authorization"] == null && it.headers["X-Api-Key"] == seerr.apiKey })
        assertTrue(setup.jellyfinHost.appRequests.all { it.headers["X-Api-Key"] == null })
        val moved = setup.config.copy(address = setup.address)
        setup.jellyfinHost.mode = FakeProxy.Mode.REDIRECT_ONLY
        assertEquals(SeerrProblem.PROXY, setup.direct(moved, library = null).search("sternwarte").problem)
        assertTrue("no redirect is followed", setup.jellyfinHost.loginRequests.isEmpty())
        assertFalse(setup.config.toString().contains(seerr.apiKey))
    }

    /** Seerr on a host of its own, behind a proxy that has nothing to do with Jellyfin's. */
    @Test
    fun `behind another proxy than Jellyfin its own headers let it in, and go nowhere else`() = runBlocking {
        FakeProxy().use { own ->
            own.upstream = seerr::handle
            own.mode = FakeProxy.Mode.PANGOLIN
            own.serviceHeaders = mapOf("P-Access-Token-Id" to "seerr-id", "P-Access-Token" to "seerr-token")
            // Jellyfin here: 127.0.0.1 without a proxy; Seerr: localhost behind one.
            val headers = own.serviceHeaders.map { (name, value) -> CustomHeader(name, value) }
            val config = SeerrConfig(ServerAddress.of(own.appUrl), seerr.apiKey, headers)
            setup.session.set(null)
            setup.session.setSaved(listOf(ServerSession(config.address)))
            assertEquals(SeerrProblem.PROXY, setup.direct(config, library = null).search("sternwarte").problem)
            setup.session.setSaved(listOf(ServerSession(config.address, customHeaders = config.headers), ServerSession(setup.config.address)))
            assertEquals(2, setup.direct(config, library = null).search("sternwarte").value.size)
            assertEquals("seerr-token", own.appRequests.last().headers["P-Access-Token"])
            setup.direct(library = null).search("sternwarte")
            assertNull("another host never sees them", seerr.received.last().headers["P-Access-Token"])
        }
    }

    /** Unlike Jellyfin, Seerr has no use for `Authorization`: NetBird's "Basic Auth" works here. */
    @Test
    fun `behind NetBird with a header, also Basic Auth`() = runBlocking {
        FakeProxy().use { own ->
            own.upstream = seerr::handle
            own.mode = FakeProxy.Mode.NETBIRD
            own.netBird.methods = setOf(FakeNetBird.Method.HEADER)
            for (name in listOf("X-Foyarr-Token", "Authorization")) {
                own.netBird.headerName = name
                own.netBird.headerValues += "Basic c2FtOnNlY3JldA=="
                val config = SeerrConfig(ServerAddress.of(own.appUrl), seerr.apiKey, listOf(CustomHeader(name, "Basic c2FtOnNlY3JldA==")))
                setup.session.set(null)
                setup.session.setSaved(listOf(ServerSession(config.address)))
                assertEquals(SeerrProblem.PROXY, setup.direct(config, library = null).search("sternwarte").problem)
                setup.session.setSaved(listOf(ServerSession(config.address, customHeaders = config.headers)))
                assertEquals(name, 2, setup.direct(config, library = null).search("sternwarte").value.size)
                assertNull(seerr.received.last().headers[name])
            }
        }
    }

    @Test
    fun `behind a proxy one silent sign-in is enough, also after the session expired`() = runBlocking {
        FakeProxy().use { own ->
            own.upstream = seerr::handle
            own.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
            val config = setup.config.copy(address = ServerAddress.of(own.appUrl))
            setup.session.set(null)
            setup.session.setSaved(listOf(ServerSession(config.address)))
            var signIns = 0
            val behind = setup.direct(config, library = null, signIn = { url ->
                signIns++
                setup.cookies.importFromWebView(url, "${FakeProxy.SESSION_COOKIE}=${own.createSession()}")
                true
            })
            repeat(2) { assertEquals(2, behind.search("sternwarte").value.size) }
            assertEquals(1, signIns)
            own.expireSessions()
            assertEquals(2, behind.search("sternwarte").value.size)
            assertEquals(2, signIns)
            own.expireSessions()
            assertEquals("the proxy wants a person: no endless tries", SeerrProblem.PROXY, setup.direct(config, library = null).search("sternwarte").problem)
        }
    }

    @Test
    fun `time left as Radarr writes it`() {
        assertEquals(750L, SeerrRules.seconds("00:12:30"))
        assertEquals(26 * 3600L, SeerrRules.seconds("1.02:00:00"))
        assertNull(SeerrRules.seconds("soon"))
    }
}
