package io.github.blackrelaxoo.foyarr.core.data.home

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.SdkLibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.profiles.PinHasher
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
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
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Milestone 3, phase C: the new curated rows (IDEAS N1, N2, N4, N7, N8, N10) against the fake Jellyfin. */
class CuratedRowsTest {
    private val proxy = FakeProxy()
    private val jellyfin get() = proxy.jellyfin
    private val address = ServerAddress.of(proxy.appUrl)
    private val session = MutableServerSession(ServerSession(address))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val apis = JellyfinApiFactory(client, identity)
    private val now = Instant.parse("2026-12-16T18:00:00Z")

    private fun library(user: String) = SdkLibraryRepository(apis, address, jellyfin.user(user).id, jellyfin.issueToken(user)) { now }

    @After
    fun tearDown() = proxy.close()

    private fun film(name: String, genres: List<String>, rating: Float = 7f, minutes: Int = 95, tags: List<String> = emptyList(), year: Int = 2010, premiere: Instant? = null, countries: List<String> = emptyList()) =
        FakeJellyfin.Item(
            id = "f" + (jellyfin.items.size + 1).toString().padStart(31, '0'), name = name, genres = genres, communityRating = rating,
            runTimeTicks = minutes * 60L * 10_000_000, tags = tags, year = year, premiere = premiere, countries = countries,
            libraryId = FakeJellyfin.FILMS_LIBRARY, dateCreated = Instant.parse("2026-01-01T00:00:00Z"),
        ).also { jellyfin.items += it }

    private fun signals(genres: List<String>, tags: List<String> = emptyList(), household: Household = Household()) =
        HomeSignals(emptyList(), genres, emptyMap(), tags = tags, household = household)

    @Test
    fun `moods come only from data the library has, and to laugh replaces the comedy row`() {
        val plan = HomePlanner.plan(signals(listOf("Comedy", "Horror", "Drama")), LocalDate.of(2026, 3, 4), "p")
        val moods = plan.filterIsInstance<RowSpec.InMood>().map { it.mood }.toSet()
        assertEquals(setOf(Mood.FEEL_GOOD, Mood.NOT_FOR_THE_FAINT_HEARTED, Mood.TO_LAUGH, Mood.SWITCH_OFF), moods)
        assertFalse(plan.any { it is RowSpec.OneGenre && it.name == "Comedy" })
        assertTrue(plan.any { it is RowSpec.OneGenre && it.name == "Horror" })

        // True stories only with a fitting tag (or a biography genre).
        val tagged = HomePlanner.plan(signals(listOf("Drama"), tags = listOf("based on a true story", "space")), LocalDate.of(2026, 3, 4), "p")
        assertEquals(listOf("based on a true story"), tagged.filterIsInstance<RowSpec.InMood>().single { it.mood == Mood.TRUE_STORIES }.tags)
        assertTrue(HomePlanner.plan(signals(listOf("Drama")), LocalDate.of(2026, 3, 4), "p").none { it is RowSpec.InMood })
    }

    @Test
    fun `rows for the time of day lead, then the top 10`() {
        val household = Household(profiles = 2, topTen = (1..8).map { "t$it" })
        val evening = HomePlanner.plan(signals(listOf("Thriller", "Family"), household = household), LocalDate.of(2026, 3, 4), "p", time = LocalTime.of(20, 30))
        assertEquals(RowSpec.ForTime(TimeSlot.EVENING), evening[0])
        assertEquals(RowSpec.TopTen((1..8).map { "t$it" }, server = false), evening[1])
        val noon = HomePlanner.plan(signals(listOf("Thriller", "Family"), household = household), LocalDate.of(2026, 3, 4), "p", time = LocalTime.NOON)
        assertTrue(noon.none { it is RowSpec.ForTime })
        // Sunday afternoon: family films; Sunday is also weekend, the first slot wins.
        val sunday = HomePlanner.plan(signals(listOf("Family"), household = household), LocalDate.of(2026, 3, 8), "p", time = LocalTime.of(15, 0))
        assertEquals(RowSpec.ForTime(TimeSlot.WEEKEND), sunday[0])
        // Fewer than 6 titles: no Top 10 (no filler).
        assertTrue(HomePlanner.plan(signals(listOf("Drama"), household = Household(topTen = listOf("a", "b"))), LocalDate.of(2026, 3, 4), "p").none { it is RowSpec.TopTen })
    }

    @Test
    fun `for the whole family only with several profiles, instead of the family genre row`() {
        val one = HomePlanner.plan(signals(listOf("Family", "Drama")), LocalDate.of(2026, 3, 4), "p")
        assertTrue(one.none { it == RowSpec.WholeFamily })
        assertTrue(one.any { it is RowSpec.OneGenre && it.name == "Family" })
        val two = HomePlanner.plan(signals(listOf("Family", "Drama"), household = Household(profiles = 2)), LocalDate.of(2026, 3, 4), "p")
        assertTrue(two.any { it == RowSpec.WholeFamily })
        assertTrue(two.none { it is RowSpec.OneGenre && it.name == "Family" })
    }

    @Test
    fun `a thumbs down keeps a title out of every mixed row`() {
        val items = (1..8).map { MediaItem("i$it", "T$it", ItemKind.MOVIE, likes = if (it == 3) false else null) }
        val row = HomePlanner.accept(RowSpec.HiddenGems, items, mutableMapOf())!!
        assertFalse(row.items.any { it.id == "i3" })
    }

    @Test
    fun `thumbs are stored in jellyfin and a liked title gets its row`() = runBlocking {
        jellyfin.generate(films = 60, seed = 4)
        val alex = library("alex")
        val liked = jellyfin.items.first { it.type == "Movie" }
        assertTrue(alex.setLikes(liked.id, true))
        assertEquals(true, alex.item(liked.id)!!.likes)
        val signals = alex.homeSignals()!!
        assertEquals(listOf(liked.id), signals.liked.map { it.id })
        assertTrue(HomePlanner.plan(signals, LocalDate.of(2026, 3, 4), "alex").any { it == RowSpec.BecauseYouLiked(liked.id, liked.name) })
        assertTrue(alex.setLikes(liked.id, false))
        assertEquals(false, alex.item(liked.id)!!.likes)
        assertTrue(alex.setLikes(liked.id, null))
        assertNull(alex.item(liked.id)!!.likes)
    }

    @Test
    fun `next up leaves out series not watched within the chosen days`() = runBlocking {
        jellyfin.generate(films = 10, series = 6, seed = 7)
        val series = jellyfin.items.filter { it.type == "Series" }.take(2)
        series.forEachIndexed { index, show ->
            val first = jellyfin.items.filter { it.type == "Episode" && it.seriesId == show.id }.minWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
            jellyfin.setData("alex", first.name) { it.copy(played = true, lastPlayed = now.minus(if (index == 0) 10L else 200L, ChronoUnit.DAYS)) }
        }
        fun library(days: Int) = SdkLibraryRepository(apis, address, jellyfin.user("alex").id, jellyfin.issueToken("alex"), { io.github.blackrelaxoo.foyarr.core.data.library.NextUpOptions(days) }) { now }
        assertEquals(setOf(series[0].id), library(90).homeRow(RowSpec.NextUp, 1, PageScope.HOME)!!.mapNotNull { it.seriesId }.toSet())
        assertEquals(series.map { it.id }.toSet(), library(0).homeRow(RowSpec.NextUp, 1, PageScope.HOME)!!.mapNotNull { it.seriesId }.toSet())
    }

    @Test
    fun `surprise me picks an unwatched title that fits, never a thumbs down or a started one`() = runBlocking {
        jellyfin.items.clear()
        val long = film("Long", listOf("Drama"), minutes = 150)
        val short = film("Short", listOf("Drama"), minutes = 85)
        val seen = film("Seen", listOf("Drama"), minutes = 80)
        val started = film("Started", listOf("Drama"), minutes = 70)
        val disliked = film("Disliked", listOf("Drama"), minutes = 60)
        jellyfin.setData("alex", seen.name) { it.copy(played = true) }
        jellyfin.setData("alex", started.name) { it.copy(positionTicks = 10_000_000) }
        val alex = library("alex")
        assertTrue(alex.setLikes(disliked.id, false))
        assertEquals(short.id, alex.surprise(90)?.id)
        assertNull(alex.surprise(30))
        assertTrue(alex.surprise(null)?.id in setOf(long.id, short.id))
        repeat(5) { assertTrue(alex.surprise(null, PageScope(Category.FILMS))?.id in setOf(long.id, short.id)) }
        assertNull(alex.surprise(null, PageScope(Category.SERIES)))
    }

    @Test
    fun `mood rows keep to their genres, tags and length`() = runBlocking {
        jellyfin.items.clear()
        repeat(8) { film("Fun $it", listOf("Comedy"), minutes = 90) }
        repeat(3) { film("Sad fun $it", listOf("Comedy", "Drama")) }
        repeat(4) { film("True $it", listOf("Drama"), tags = listOf("based on a true story")) }
        film("Long fun", listOf("Comedy"), minutes = 150)
        val alex = library("alex")
        val laugh = alex.homeRow(RowSpec.InMood(Mood.TO_LAUGH), 1)!!.map { it.name }
        assertEquals(9, laugh.size)
        assertTrue(laugh.none { it.startsWith("Sad") })
        val switchOff = alex.homeRow(RowSpec.InMood(Mood.SWITCH_OFF), 1)!!.map { it.name }
        assertFalse("Long fun" in switchOff)
        assertTrue(switchOff.none { it.startsWith("Sad") })
        val stories = alex.homeRow(RowSpec.InMood(Mood.TRUE_STORIES, listOf("based on a true story")), 1)!!.map { it.name }
        assertEquals((0 until 4).map { "True $it" }.toSet(), stories.toSet())
    }

    @Test
    fun `countries, anniversaries and classics`() = runBlocking {
        jellyfin.items.clear()
        repeat(10) { film("Seoul $it", listOf("Drama"), countries = listOf("South Korea")) }
        repeat(20) { film("Home $it", listOf("Drama"), countries = listOf("Germany")) }
        film("Thirty", listOf("Drama"), year = 1996, premiere = Instant.parse("1996-12-17T00:00:00Z"))
        film("Not today", listOf("Drama"), year = 1996, premiere = Instant.parse("1996-05-01T00:00:00Z"))
        film("Old and good", listOf("Drama"), year = 1962, rating = 8.1f)
        film("Old and bad", listOf("Drama"), year = 1962, rating = 5f)
        val alex = library("alex")
        val signals = alex.homeSignals()!!
        assertEquals(mapOf("Germany" to 20, "South Korea" to 10), signals.countries)
        val plan = HomePlanner.plan(signals, LocalDate.of(2026, 12, 16), "alex")
        // The most common country is the library's normal case; the other gets a row.
        assertEquals(listOf(RowSpec.FromCountry("South Korea")), plan.filterIsInstance<RowSpec.FromCountry>())
        assertEquals(10, alex.homeRow(RowSpec.FromCountry("South Korea"), 1)!!.size)
        assertEquals(listOf("Thirty"), alex.homeRow(RowSpec.Anniversaries, 1)!!.map { it.name })
        assertEquals(listOf("Old and good"), alex.homeRow(RowSpec.Classics(emptyList()), 1)!!.map { it.name })
    }

    @Test
    fun `continue the film series, collections in order`() = runBlocking {
        jellyfin.items.clear()
        val parts = (1..4).map { film("Part $it", listOf("Action"), year = 2000 + it) }
        val set = jellyfin.addCollection("Saga", parts.reversed().map { it.id })
        jellyfin.setData("alex", "Part 1") { it.copy(played = true, lastPlayed = now) }
        val alex = library("alex")
        assertEquals(listOf("Part 2"), alex.homeRow(RowSpec.ContinueTheSeries, 1)!!.map { it.name })
        assertEquals(listOf("Part 1", "Part 2", "Part 3", "Part 4"), alex.homeRow(RowSpec.CollectionInOrder(set.id, "Saga"), 1)!!.map { it.name })
    }

    @Test
    fun `new episodes for you, season premieres and recently added`() = runBlocking {
        jellyfin.items.clear()
        val followed = jellyfin.addSeries("Followed", seasons = 1, episodes = 2, dateCreated = now.minus(30, ChronoUnit.DAYS))
        jellyfin.setData("alex", "Followed 1.1") { it.copy(played = true, lastPlayed = now.minus(10, ChronoUnit.DAYS)) }
        jellyfin.setData("alex", "Followed 1.2") { it.copy(played = true, lastPlayed = now.minus(10, ChronoUnit.DAYS)) }
        // A new episode arrived after alex last watched.
        val season = jellyfin.items.first { it.type == "Season" && it.seriesId == followed.id }
        jellyfin.items += FakeJellyfin.Item(
            "d" + "9".repeat(31), "Followed 1.3", "Episode", runTimeTicks = 1, seriesId = followed.id, seasonId = season.id, seasonNumber = 1, episodeNumber = 3,
            libraryId = FakeJellyfin.SERIES_LIBRARY, dateCreated = now.minus(1, ChronoUnit.DAYS), premiere = now.minus(1, ChronoUnit.DAYS),
        )
        val untouched = jellyfin.addSeries("Untouched", seasons = 1, episodes = 2, dateCreated = now.minus(2, ChronoUnit.DAYS))
        jellyfin.items.replaceAll { if (it.seriesId == untouched.id && it.type == "Episode") it.copy(premiere = now.minus(3, ChronoUnit.DAYS)) else it }
        val alex = library("alex")
        assertEquals(listOf("Followed"), alex.homeRow(RowSpec.NewForYou, 1)!!.map { it.name })
        assertEquals(listOf("Followed"), alex.newEpisodes()!!.map { it.name })
        // Only first episodes, one per series, not seen yet.
        assertEquals(listOf("Untouched 1.1"), alex.homeRow(RowSpec.SeasonPremieres, 1)!!.map { it.name })
    }

    @Test
    fun `top 10 from the activity log for admins, from this tv's profiles for everyone else`() = runBlocking {
        jellyfin.generate(films = 30, seed = 2)
        val films = jellyfin.items.filter { it.type == "Movie" }
        // Plays of the last week by both users of this TV; film 0 most often.
        listOf(0, 0, 0, 1, 1, 2, 3, 4, 5, 6).forEachIndexed { i, index ->
            jellyfin.setData(if (i % 2 == 0) "alex" else "demo", films[index].name) { it.copy(played = true, lastPlayed = now.minus(i.toLong(), ChronoUnit.HOURS)) }
        }
        val demo = Profile(jellyfin.user("demo").id, "s", "Demo")
        val alexProfile = Profile(jellyfin.user("alex").id, "s", "Alex")
        val source = HouseholdSource(others = { profile -> listOf(alexProfile, demo).filter { it != profile }.map { it to library(it.name.lowercase()) } }, clock = { now.toEpochMilli() })
        val tv = source.of(demo, library("demo"))
        assertEquals(2, tv.profiles)
        assertFalse(tv.topTenServer)
        assertTrue(tv.topTen.size >= 6)
        assertEquals(films[0].id, tv.topTen.first().let { id -> films.first { it.id == id }.id })

        // An admin reads the whole server's activity log.
        jellyfin.users.replaceAll { if (it.name == "alex") it.copy(admin = true) else it }
        val someone = jellyfin.user("demo").id
        repeat(3) { jellyfin.activityLog += FakeJellyfin.PlaybackLog(films[9].id, someone, now.minus(1, ChronoUnit.DAYS)) }
        jellyfin.activityLog += FakeJellyfin.PlaybackLog(films[8].id, someone, now.minus(1, ChronoUnit.DAYS))
        jellyfin.activityLog += FakeJellyfin.PlaybackLog(films[7].id, someone, now.minus(20, ChronoUnit.DAYS))
        val server = HouseholdSource(others = { emptyList() }, clock = { now.toEpochMilli() }).of(alexProfile, library("alex"))
        assertTrue(server.topTenServer)
        assertEquals(listOf(films[9].id, films[8].id), server.topTen)
    }

    @Test
    fun `popular with you all leaves out profiles with a pin`() = runBlocking {
        jellyfin.generate(films = 20, seed = 5)
        val films = jellyfin.items.filter { it.type == "Movie" }
        films.take(7).forEach { film -> jellyfin.setData("alex", film.name) { it.copy(favorite = true) } }
        val demo = Profile(jellyfin.user("demo").id, "s", "Demo")
        val open = Profile(jellyfin.user("alex").id, "s", "Alex")
        val locked = open.copy(pin = PinHasher.hash("1234"))
        val shared = HouseholdSource(others = { listOf(open to library("alex")) }, clock = { now.toEpochMilli() }).of(demo, library("demo")).shared
        assertEquals(films.take(7).map { it.id }.toSet(), shared.toSet())
        val private = HouseholdSource(others = { listOf(locked to library("alex")) }, clock = { now.toEpochMilli() }).of(demo, library("demo")).shared
        assertTrue(private.isEmpty())
        // Demo sees the row with the titles demo has not seen.
        assertEquals(7, library("demo").homeRow(RowSpec.PopularTogether(shared), 1)!!.size)
    }
}
