package io.github.blackrelaxoo.foyarr.core.data.library

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Details, seasons, people, the A to Z grid, My list, My media and search against the fake server. */
class DetailsTest {
    private val proxy = FakeProxy()
    private val jellyfin get() = proxy.jellyfin
    private val address = ServerAddress.of(proxy.appUrl)
    private val session = MutableServerSession(ServerSession(address))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val apis = JellyfinApiFactory(client, identity)

    private fun library(user: String = "alex") = SdkLibraryRepository(apis, address, jellyfin.user(user).id, jellyfin.issueToken(user))

    @After
    fun tearDown() = proxy.close()

    @Test
    fun `film details have versions, tracks, badges, chapters, people, trailer, extras and similar titles`() = runBlocking {
        val trailer = FakeJellyfin.Item("a1000000000000000000000000000091", "Perihel trailer", "Trailer", runTimeTicks = 1_200_000_000, extraType = "Trailer")
        val making = FakeJellyfin.Item("a1000000000000000000000000000092", "Making of", "Video", runTimeTicks = 6_000_000_000, extraType = "BehindTheScenes")
        jellyfin.items += listOf(trailer, making)
        val perihel = jellyfin.item("Perihel")
        jellyfin.items[jellyfin.items.indexOf(perihel)] = perihel.copy(
            localTrailers = listOf(trailer.id),
            extras = listOf(making.id),
            people = listOf(FakeJellyfin.Credit("e1000000000000000000000000000001", "Ada Example", "Actor", "Captain"), FakeJellyfin.Credit("e1000000000000000000000000000002", "Ben Example", "Director")),
            chapters = listOf(FakeJellyfin.Chapter("Start", 0), FakeJellyfin.Chapter("Launch", 6_000_000_000)),
            versions = listOf(
                FakeJellyfin.Version("a1000000000000000000000000000001", "4K", 3840, 2160, "hevc", "DOVIWithHDR10"),
                FakeJellyfin.Version("a10000000000000000000000000000a1", "1080p", 1920, 1080, "h264"),
            ),
            audio = listOf(FakeJellyfin.Track("Audio", "truehd", "ger", title = "Deutsch Dolby Atmos", channels = 8, isDefault = true), FakeJellyfin.Track("Audio", "eac3", "eng", channels = 6)),
            subtitles = listOf(FakeJellyfin.Track("Subtitle", "srt", "ger"), FakeJellyfin.Track("Subtitle", "PGSSUB", "eng")),
        )
        jellyfin.items += FakeJellyfin.Item("a1000000000000000000000000000003", "Aphel", year = 2024, genres = listOf("Science Fiction"), libraryId = FakeJellyfin.FILMS_LIBRARY)

        val details = library().details(perihel.id)!!
        assertEquals("Perihel", details.item.name)
        assertEquals(listOf("4K", "1080p"), details.versions.map { it.name })
        val uhd = details.versions.first()
        assertTrue(uhd.is4k)
        assertEquals(VideoRange.DOLBY_VISION, uhd.range)
        assertTrue(uhd.atmos)
        assertEquals(listOf("ger", "eng"), uhd.audio.map { it.language })
        assertEquals(listOf(true, false), uhd.subtitles.map { it.text })
        assertEquals(listOf("Start", "Launch"), details.chapters.map { it.name })
        assertNotNull(details.chapters.first().image)
        assertEquals(listOf("Ada Example", "Ben Example"), details.item.people.map { it.name })
        assertEquals(listOf("Perihel trailer"), details.trailers.map { it.name })
        assertEquals(listOf("Making of"), details.extras.map { it.name })
        assertEquals("BehindTheScenes", details.extras.single().extraType)
        assertEquals(listOf("Aphel"), details.similar.map { it.name })
    }

    @Test
    fun `series details know seasons and the episode to continue with`() = runBlocking {
        val series = jellyfin.addSeries("Stille See", seasons = 2, episodes = 5)
        val episodes = jellyfin.episodes("Stille See")
        episodes.take(8).forEach { e -> jellyfin.setData("alex", e.name) { it.copy(played = true, playCount = 1, lastPlayed = java.time.Instant.parse("2026-12-01T20:00:00Z")) } }

        val details = library().details(series.id)!!
        assertEquals(listOf(1, 2), details.seasons.map { it.seasonNumber })
        assertEquals(2, details.nextUp?.seasonNumber)
        assertEquals(4, details.nextUp?.episodeNumber)
        val second = library().episodes(series.id, details.seasons[1].id)!!
        assertEquals((1..5).toList(), second.map { it.episodeNumber })
        assertEquals(listOf(true, true, true, false, false), second.map { it.played })
        assertTrue(second.all { it.overview != null })

        // Nobody started it yet: the first episode.
        assertEquals(1, library("demo").details(series.id)!!.nextUp?.episodeNumber)
    }

    @Test
    fun `a person has an age and a filmography from the library`() = runBlocking {
        val ada = FakeJellyfin.Credit("e1000000000000000000000000000001", "Ada Example", "Actor")
        jellyfin.birthDates[ada.personId] = "1980-03-15"
        listOf("Perihel", "Nordlicht").forEach { name -> val film = jellyfin.item(name); jellyfin.items[jellyfin.items.indexOf(film)] = film.copy(people = listOf(ada)) }

        val person = library().person(ada.personId)!!
        assertEquals("Ada Example", person.person.name)
        assertEquals(LocalDate.of(1980, 3, 15), person.born)
        assertEquals(46, person.age(LocalDate.of(2026, 12, 16)))
        assertEquals("Hamburg, Germany", person.birthPlace)
        assertEquals(listOf("Perihel", "Nordlicht"), person.filmography.map { it.name })
    }

    @Test
    fun `the A to Z grid pages, jumps to letters, sorts and filters`() = runBlocking {
        jellyfin.generate(films = 300, series = 10, seed = 3)
        val alex = library()
        val all = alex.browse(BrowseQuery(), 0, 60)!!
        assertEquals(300, all.total)
        assertEquals(60, all.items.size)
        val names = (0 until 300 step 100).flatMap { alex.browse(BrowseQuery(), it, 100)!!.items }.map { it.name.lowercase() }
        assertEquals(names.sortedBy { it.removePrefix("the ").removePrefix("der ").removePrefix("die ").removePrefix("das ") }, names)

        val m = alex.letterIndex(BrowseQuery(), 'M')!!
        val atM = alex.browse(BrowseQuery(), m, 1)!!.items.single()
        assertTrue(atM.name, atM.name.lowercase().removePrefix("the ").removePrefix("der ").removePrefix("die ").removePrefix("das ") >= "m")
        if (m > 0) assertTrue(alex.browse(BrowseQuery(), m - 1, 1)!!.items.single().name.lowercase().removePrefix("der ").removePrefix("die ").removePrefix("das ").removePrefix("the ") < "m")

        val byRating = alex.browse(BrowseQuery(sort = BrowseSort.RATING, descending = true), 0, 20)!!.items
        assertEquals(byRating.map { it.communityRating }.sortedByDescending { it }, byRating.map { it.communityRating })

        val drama = alex.browse(BrowseQuery(genre = "Drama"), 0, 500)!!
        assertTrue(drama.items.isNotEmpty() && drama.items.all { "Drama" in it.genres })
        val nineties = alex.browse(BrowseQuery(decade = 1990), 0, 500)!!
        assertTrue(nineties.items.all { it.year in 1990..1999 })
        val uhd = alex.browse(BrowseQuery(uhd = true), 0, 500)!!
        assertEquals(75, uhd.total)
        val hdr = alex.browse(BrowseQuery(hdr = true), 0, 500)!!
        assertEquals(75, hdr.total) // every fourth film is HDR10 or Dolby Vision
        val first = jellyfin.items.first { it.type == "Movie" }
        jellyfin.setData("alex", first.name) { it.copy(played = true, favorite = true) }
        assertEquals(299, alex.browse(BrowseQuery(unseen = true), 0, 1)!!.total)
        assertEquals(listOf(first.name), alex.browse(BrowseQuery(favourites = true), 0, 10)!!.items.map { it.name })
        assertEquals(10, alex.browse(BrowseQuery(films = false), 0, 50)!!.total)
    }

    @Test
    fun `My list, My media and search`() = runBlocking {
        val series = jellyfin.addSeries("Stille See", seasons = 1, episodes = 3)
        jellyfin.libraries += FakeJellyfin.Library("aa000000000000000000000000000001", "Heimvideos", "homevideos")
        jellyfin.setData("alex", "Perihel") { it.copy(favorite = true) }
        jellyfin.setData("alex", "Stille See") { it.copy(favorite = true) }
        val alex = library()

        assertEquals(setOf("Perihel", "Stille See"), alex.favorites()!!.map { it.name }.toSet())
        val libraries = alex.libraries()!!
        assertEquals(listOf("Filme", "Serien", "Heimvideos"), libraries.map { it.name })
        assertEquals("homevideos", libraries.last().collectionType)
        assertEquals(setOf("Perihel", "Nordlicht"), alex.children(libraries.first(), 0, 50)!!.items.map { it.name }.toSet())
        assertEquals(listOf("Stille See"), alex.children(libraries[1], 0, 50)!!.items.map { it.name })

        val results = alex.search("stille")!!
        assertEquals(listOf("Stille See"), results.series.map { it.name })
        assertEquals(3, results.episodes.size)
        assertTrue(results.films.isEmpty())
        val perihel = jellyfin.item("Perihel")
        jellyfin.items[jellyfin.items.indexOf(perihel)] = perihel.copy(people = listOf(FakeJellyfin.Credit("e1000000000000000000000000000003", "Perihel Person", "Actor")))
        val both = alex.search("perihel")!!
        assertEquals(listOf("Perihel"), both.films.map { it.name })
        assertEquals(listOf("Perihel Person"), both.people.map { it.name })
        assertTrue(alex.search("   ")!!.isEmpty)
        assertEquals("Stille See", series.name)
    }

    @Test
    fun `an expired proxy session during details is reported`() = runBlocking {
        val alex = library()
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        try {
            alex.details(jellyfin.item("Perihel").id)
            fail("expected ProxyExpiredException")
        } catch (_: ProxyExpiredException) {
        }
    }

    @Test
    fun `after a film - the next unseen part of its series, on new and old servers`() = runBlocking {
        val films = (1..3).map { FakeJellyfin.Item("a200000000000000000000000000000$it", "Orbit $it", year = 2010 + it, genres = listOf("Drama"), libraryId = FakeJellyfin.FILMS_LIBRARY) }
        jellyfin.items += films
        jellyfin.items += FakeJellyfin.Item("a2000000000000000000000000000009", "Orbit Collection", "BoxSet", children = films.map { it.id }, images = emptySet())
        val library = library()
        val next = library.afterFilm(films[0].id)!!
        assertEquals("Orbit 2", next.play.name)
        assertEquals(Suggestion(Suggestion.Reason.FILM_SERIES, "Orbit Collection"), next.why)
        jellyfin.setData("alex", "Orbit 2") { it.copy(played = true) }
        assertEquals("Orbit 3", library.afterFilm(films[0].id)!!.play.name)
        jellyfin.knowsCollectionsOfItem = false
        assertEquals("Orbit 3", library.afterFilm(films[0].id)!!.play.name)
    }

    @Test
    fun `after a film without a series - something like it, never seen before, a series from its first episode`() = runBlocking {
        val film = FakeJellyfin.Item("a3000000000000000000000000000001", "Alone", genres = listOf("Western"), libraryId = FakeJellyfin.FILMS_LIBRARY)
        val seen = FakeJellyfin.Item("a3000000000000000000000000000002", "Seen", genres = listOf("Western"), libraryId = FakeJellyfin.FILMS_LIBRARY)
        val like = FakeJellyfin.Item("a3000000000000000000000000000003", "Prairie", genres = listOf("Western"), libraryId = FakeJellyfin.FILMS_LIBRARY)
        jellyfin.items += listOf(film, seen, like)
        jellyfin.setData("alex", "Seen") { it.copy(played = true) }
        val library = library()
        val next = library.afterFilm(film.id)
        assertEquals(Suggestion(Suggestion.Reason.SIMILAR, "Alone"), next?.why)
        assertEquals("Prairie", next?.play?.name)
        // Nothing like it left: well rated, never seen, a series from its first episode.
        jellyfin.setData("alex", "Prairie") { it.copy(played = true) }
        jellyfin.addSeries("Best of all", seasons = 1, episodes = 2)
        val best = jellyfin.item("Best of all")
        jellyfin.items[jellyfin.items.indexOf(best)] = best.copy(communityRating = 9.9f)
        val rated = library.afterFilm(film.id)
        assertEquals(Suggestion.Reason.WELL_RATED, rated?.why?.reason)
        assertEquals("Best of all", rated?.title?.name)
        assertEquals(1, rated?.play?.episodeNumber)
    }

    @Test
    fun `next to watch - the first unseen episode, none when all are seen`() = runBlocking {
        val series = jellyfin.addSeries("Stille See", seasons = 2, episodes = 2)
        val episodes = jellyfin.episodes("Stille See")
        episodes.take(3).forEach { e -> jellyfin.setData("alex", e.name) { it.copy(played = true) } }
        assertEquals(episodes[3].id, library().nextToWatch(series.id)?.id)
        assertEquals(2, library().seasons(series.id)!!.size)
        jellyfin.setData("alex", episodes[3].name) { it.copy(played = true) }
        assertNull(library().nextToWatch(series.id))
    }
}
