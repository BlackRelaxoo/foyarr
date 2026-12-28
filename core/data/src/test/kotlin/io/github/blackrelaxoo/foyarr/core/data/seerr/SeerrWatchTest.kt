package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.network.CustomHeader
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSeerr
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What became of the requests (IDEAS S3): told once, on both ways to Seerr. */
class SeerrWatchTest {
    private val setup = SeerrSetup()
    private val secrets = MapStore()
    private val store = SeerrStore(secrets)
    private var now = Instant.parse("2026-12-28T12:00:00Z")

    @After fun close() = setup.close()

    private fun watch(source: SeerrSource) = SeerrWatch(store, "sam", source) { now.toEpochMilli() }
    private val news get() = store.profiles.value["sam"]!!.news

    @Test
    fun `directly connected - arrived and declined, nothing old and nothing twice`() = runBlocking {
        val seerr = setup.seerr
        seerr.titles += listOf(
            FakeSeerr.Title(1, "movie", "Längst da", "2020-01-01", status = 5), FakeSeerr.Title(2, "movie", "Längst abgelehnt", "2020-01-01"),
            FakeSeerr.Title(3, "movie", "Leuchtturm", "2020-01-01"), FakeSeerr.Title(4, "movie", "Hafen", "2020-01-01"),
            FakeSeerr.Title(5, "tv", "Möwe", "2020-01-01", seasons = listOf(FakeSeerr.Season(1, 8, "2020-01-01"), FakeSeerr.Season(2, 8, "2021-01-01"))),
        )
        seerr.requests += FakeSeerr.Asked(1, SeerrSetup.SAM, "movie", 1, status = 5)
        seerr.requests += FakeSeerr.Asked(2, SeerrSetup.SAM, "movie", 2, status = 3)
        val source = setup.direct(library = null)
        assertTrue("the first time nothing is news", watch(source).check().isEmpty())

        listOf(3, 4).forEach { source.request(SeerrKind.FILM, it) }
        source.request(SeerrKind.SERIES, 5)
        assertTrue(watch(source).check().isEmpty())
        val (film, declined, series) = seerr.requests.drop(2)
        seerr.decide(film, 5)
        seerr.decide(declined, 3)
        series.status = 2
        seerr.title("tv", 5).run { status = 4; seasons[0].status = 5 }
        val told = watch(source).check()
        assertEquals(setOf("Leuchtturm" to false, "Hafen" to true, "Möwe" to false), told.map { it.name to it.declined }.toSet())
        assertEquals(listOf(1), told.first { it.name == "Möwe" }.seasons)
        assertTrue("once", watch(source).check().isEmpty())
        assertEquals(3, news.size)

        // Jellyfin found the film in the meantime.
        val itemId = setup.film("Leuchtturm", 3)
        watch(setup.direct()).check()
        assertEquals(itemId, news.first { it.name == "Leuchtturm" }.itemId)
        store.seen("sam", news.first { it.name == "Leuchtturm" })
        assertEquals(setOf("Hafen", "Möwe"), news.map { it.name }.toSet())
        assertEquals("over a restart", setOf("Hafen", "Möwe"), SeerrStore(secrets).profiles.value["sam"]!!.news.map { it.name }.toSet())
        assertTrue(SeerrWatch(SeerrStore(secrets), "sam", source).check().isEmpty())
    }

    @Test
    fun `through the plugin - the mark is the server's time, overlapping answers are told once`() = runBlocking {
        val plugin = setup.companion.also { setup.jellyfin.companion = it }
        plugin.now = { now }
        plugin.titles += listOf(FakeCompanion.Title("movie", 1, "Alt", state = "available"), FakeCompanion.Title("series", 2, "Möwe", state = "partly_available"))
        plugin.arrivals += FakeCompanion.Arrival("1", setup.sam, "movie", 1, now.minusSeconds(3600))
        val source = setup.plugin()
        assertTrue(watch(source).check().isEmpty())
        assertNull("the first question has no time", plugin.received.first { it.url.encodedPath.endsWith("/arrivals") }.url.queryParameter("since"))

        plugin.arrivals += FakeCompanion.Arrival("2-1", setup.sam, "series", 2, now.plusSeconds(60), seasons = listOf(1), complete = false)
        plugin.arrivals += FakeCompanion.Arrival("3", "somebody-else", "movie", 1, now.plusSeconds(60))
        now = now.plusSeconds(120)
        val told = watch(source).check().single()
        assertEquals("Möwe", told.name)
        assertEquals(listOf(1), told.seasons)
        assertFalse(told.complete)
        now = now.plusSeconds(60)
        assertTrue("the times overlap by two minutes", watch(source).check().isEmpty())

        plugin.trouble = "seerr_unreachable"
        val mark = store.profiles.value["sam"]!!.mark
        plugin.arrivals += FakeCompanion.Arrival("4", setup.sam, "movie", 1, now)
        now = now.plusSeconds(3600)
        assertTrue(watch(source).check().isEmpty())
        assertEquals("nothing gets lost while Seerr is away", mark, store.profiles.value["sam"]!!.mark)
        plugin.trouble = null
        assertEquals("Alt", watch(source).check().single().name)
    }

    @Test
    fun `from the direct connection to the plugin - no old news again`() = runBlocking {
        setup.seerr.titles += FakeSeerr.Title(1, "movie", "Leuchtturm", "2020-01-01", status = 5)
        setup.seerr.requests += FakeSeerr.Asked(1, SeerrSetup.SAM, "movie", 1, status = 5)
        watch(setup.direct(library = null)).check()
        val plugin = setup.companion.also { setup.jellyfin.companion = it }
        plugin.now = { now }
        plugin.titles += FakeCompanion.Title("movie", 1, "Leuchtturm", state = "available")
        plugin.arrivals += FakeCompanion.Arrival("1", setup.sam, "movie", 1, now.minusSeconds(60))
        assertTrue(watch(setup.plugin()).check().isEmpty())
        assertTrue("the other one's mark is not used", plugin.received.none { it.url.queryParameter("since") != null })
    }

    @Test
    fun `the row shows what is open, and for three days what is ready or was declined`() {
        fun asked(id: Int, state: SeerrState, availableAtMs: Long? = null) = SeerrAsked(id, SeerrKind.FILM, id, "Film $id", state = state, availableAtMs = availableAtMs)
        val clock = 100 * SeerrSetup.DAY
        val mine = listOf(
            asked(1, SeerrState.WAITING), asked(2, SeerrState.HERE, clock - SeerrSetup.DAY), asked(3, SeerrState.HERE, clock - 4 * SeerrSetup.DAY), asked(4, SeerrState.HERE),
            asked(5, SeerrState.DECLINED), asked(6, SeerrState.DECLINED), asked(7, SeerrState.DECLINED), asked(8, SeerrState.REMOVED), asked(9, SeerrState.FAILED), asked(10, SeerrState.PARTLY_HERE),
        )
        val memory = SeerrMemory(declined = mapOf(5 to clock - SeerrSetup.DAY, 6 to 0L))
        assertEquals(listOf("Film 1", "Film 2", "Film 5", "Film 9", "Film 10"), SeerrWatch.row(mine, memory, clock).map { it.name })
        assertEquals(listOf("Film 1", "Film 2", "Film 9", "Film 10"), SeerrWatch.row(mine, null, clock).map { it.name })
    }

    @Test
    fun `address, key, headers and the plugin survive a restart, per server`() {
        val config = setup.config.copy(headers = listOf(CustomHeader("P-Access-Token", "seerr-token")))
        store.save("one", config)
        store.savePlugin("two", SeerrPlugin("0.1.0", setOf("search"), "ok"))
        val again = SeerrStore(secrets)
        assertEquals(config, again.configs.value["one"])
        assertEquals(setOf(SeerrAbility.SEARCH), again.plugins.value["two"]!!.can)
        again.removeServer("one")
        again.removeServer("two")
        assertTrue(SeerrStore(secrets).run { configs.value.isEmpty() && plugins.value.isEmpty() })
    }

    @Test
    fun `what older versions stored is still read`() {
        secrets.put("seerr", """{"servers":{"one":{"address":"https://seerr.example.com","apiKey":"k"}},"asked":{"sam":[{"kind":"FILM","id":1,"name":"Alt","atMs":5}]}}""".toByteArray())
        assertEquals("seerr.example.com", SeerrStore(secrets).configs.value["one"]!!.address.host)
    }
}
