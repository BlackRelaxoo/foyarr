package io.github.blackrelaxoo.foyarr.core.data.home

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.SdkLibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.seerr.Outside
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrState
import io.github.blackrelaxoo.foyarr.core.data.settings.HomeSection
import io.github.blackrelaxoo.foyarr.core.data.settings.HomeSections
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFeedTest {
    private val proxy = FakeProxy()
    private val jellyfin get() = proxy.jellyfin
    private val address = ServerAddress.of(proxy.appUrl)
    private val session = MutableServerSession(ServerSession(address))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val apis = JellyfinApiFactory(client, identity)
    private val now = Instant.parse("2026-12-16T18:00:00Z")
    private val store = MemoryStore()
    private val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> e.printStackTrace(); failure = e })

    @Volatile private var failure: Throwable? = null

    private fun library(user: String) = SdkLibraryRepository(apis, address, jellyfin.user(user).id, jellyfin.issueToken(user)) { now }

    private fun feed(user: String = "alex", date: LocalDate = LocalDate.of(2026, 12, 16), page: PageScope = PageScope.HOME, sections: HomeSections = HomeSections()) =
        HomeFeed(library(user), HomeCache(store), jellyfin.user(user).id, scope, today = { date }, io = dispatcher, page = page, sections = { sections })

    @After
    fun tearDown() {
        failure?.let { throw AssertionError("feed failed", it) }
        scope.cancel()
        dispatcher.close()
        proxy.close()
    }

    /** 2,000 films, 40 series, collections and a history of watching. */
    private fun bigLibrary() {
        jellyfin.now = { now }
        jellyfin.generate(films = 2_000, series = 40, seed = 7)
        val films = jellyfin.items.filter { it.type == "Movie" }
        films.take(30).forEachIndexed { i, film ->
            jellyfin.setData("alex", film.name) { it.copy(played = true, playCount = 1, lastPlayed = now.minus((i * 20L), ChronoUnit.DAYS)) }
        }
        films.drop(30).take(12).forEachIndexed { i, film ->
            jellyfin.setData("alex", film.name) { it.copy(positionTicks = film.runTimeTicks / 3, lastPlayed = now.minus(i * 9L, ChronoUnit.DAYS)) }
        }
        (1..6).forEach { s ->
            val first = jellyfin.episodes("Serie $s").first()
            jellyfin.setData("alex", first.name) { it.copy(played = true, playCount = 1, lastPlayed = now.minus(s.toLong(), ChronoUnit.HOURS)) }
        }
    }

    private suspend fun loadAll(feed: HomeFeed): List<HomeRow> {
        feed.start()
        var rows = withTimeout(20_000) { feed.state.first { !it.placeholder } }.rows
        // Walk down like a person holding Down; the feed loads three rows ahead.
        var index = 0
        var stable = 0
        while (stable < 20) {
            feed.focusRow(index)
            delay(50)
            val now = feed.state.value.rows
            if (now.size == rows.size && index >= now.size - 1) stable++ else stable = 0
            rows = now
            index = (index + 1).coerceAtMost((rows.size - 1).coerceAtLeast(0))
        }
        return rows
    }

    @Test
    fun `a library of 2,000 titles fills 40 rows that follow the rules`() = runBlocking {
        bigLibrary()
        val rows = loadAll(feed())

        assertTrue("only ${rows.size} rows: ${rows.map { it.spec.key }}", rows.size >= 40)
        assertEquals(listOf(RowSpec.ContinueWatching, RowSpec.NextUp, RowSpec.RecentFilms, RowSpec.RecentSeries), rows.take(4).map { it.spec })
        val mixed = rows.drop(4)
        assertTrue(mixed.all { it.spec.kind != RowKind.FIXED })
        mixed.forEach { assertTrue("${it.spec.key} has ${it.items.size}", it.items.size in HomePlanner.MIN_ITEMS..HomePlanner.MAX_ITEMS) }
        val counts = mixed.flatMap { row -> row.items.map { it.id } }.groupingBy { it }.eachCount()
        assertTrue("a title in more than two mixed rows", counts.values.all { it <= 2 })
        mixed.zipWithNext().forEach { (a, b) -> assertNotEquals("${a.spec.key} next to ${b.spec.key}", a.spec.kind, b.spec.kind) }
        // December: the Christmas row leads the mixed rows.
        assertEquals(RowSpec.Seasonal(RowSpec.Season.CHRISTMAS), mixed.first().spec)
        assertTrue(mixed.any { it.spec is RowSpec.BecauseYouWatched })
        assertTrue(mixed.any { it.spec is RowSpec.Person })
        assertTrue(mixed.any { it.spec is RowSpec.Collections })
        assertTrue(mixed.any { it.spec == RowSpec.WatchAgain })
        assertTrue(mixed.any { it.spec == RowSpec.StartedAndForgotten })
    }

    @Test
    fun `Films and Series are curated pages of their own kind, mixed apart from home`() = runBlocking {
        bigLibrary()
        val films = loadAll(feed(page = PageScope.FILMS))
        assertEquals(listOf(RowSpec.ContinueWatching, RowSpec.RecentFilms), films.take(2).map { it.spec })
        assertTrue("only ${films.size} film rows", films.size >= 30)
        films.forEach { row -> row.items.forEach { assertTrue("${row.spec.key}: ${it.kind}", it.kind == ItemKind.MOVIE || it.kind == ItemKind.BOX_SET) } }
        assertTrue(films.any { it.spec is RowSpec.Decade })
        assertTrue(films.any { it.spec is RowSpec.Person })
        assertTrue(films.any { it.spec == RowSpec.Collections })
        assertTrue(films.none { it.spec is RowSpec.Seasonal || it.spec == RowSpec.NextUp })
        films.drop(2).zipWithNext().forEach { (a, b) -> assertNotEquals(a.spec.kind, b.spec.kind) }

        val series = loadAll(feed(page = PageScope.SERIES))
        assertEquals(listOf(RowSpec.NextUp, RowSpec.RecentSeries, RowSpec.StartedSeries), series.take(3).map { it.spec })
        series.forEach { row -> row.items.forEach { assertTrue("${row.spec.key}: ${it.kind}", it.kind == ItemKind.SERIES || it.kind == ItemKind.EPISODE) } }
        assertTrue(series.first { it.spec == RowSpec.StartedSeries }.items.map { it.name }.containsAll((1..6).map { "Serie $it" }))

        // The mixed rows of home and Films do not start alike.
        val home = loadAll(feed())
        assertNotEquals(home.drop(4).take(3).map { it.spec }, films.drop(2).take(3).map { it.spec })
    }

    @Test
    fun `a genre page keeps to its genre`() = runBlocking {
        bigLibrary()
        val rows = loadAll(feed(page = PageScope(Category.FILMS, genre = "Drama")))
        assertTrue("only ${rows.size} rows", rows.size >= 5)
        rows.forEach { row -> row.items.forEach { assertTrue("${row.spec.key}: ${it.name} ${it.genres}", "Drama" in it.genres) } }
        assertTrue(rows.none { it.spec is RowSpec.OneGenre })
    }

    @Test
    fun `the mix stays the same all day, changes the next day and differs per profile`() = runBlocking {
        bigLibrary()
        val signals = library("alex").homeSignals()!!
        val day = LocalDate.of(2026, 12, 16)
        val first = HomePlanner.plan(signals, day, "alex")
        assertEquals(first, HomePlanner.plan(signals, day, "alex"))
        assertNotEquals(first, HomePlanner.plan(signals, day.plusDays(1), "alex"))
        assertNotEquals(first, HomePlanner.plan(signals, day, "someone else"))
        assertFalse(HomePlanner.plan(signals, LocalDate.of(2026, 6, 16), "alex").any { it is RowSpec.Seasonal })
        assertEquals(RowSpec.Seasonal(RowSpec.Season.HALLOWEEN), HomePlanner.plan(signals, LocalDate.of(2026, 10, 2), "alex").first())
    }

    @Test
    fun `genres this profile watches often come first`() {
        val signals = HomeSignals(emptyList(), listOf("Action", "Drama", "Horror", "Komödie", "Western"), mapOf("Horror" to 40, "Drama" to 3))
        repeat(10) { day ->
            val genres = HomePlanner.plan(signals, LocalDate.of(2026, 3, 1 + day), "p").filter { it.kind == RowKind.GENRE }
            assertEquals(RowSpec.OneGenre("Horror"), genres.first())
        }
    }

    @Test
    fun `a small library gets a short page without filler`() = runBlocking {
        val rows = loadAll(feed())
        assertEquals(listOf(RowSpec.RecentFilms), rows.map { it.spec })
    }

    @Test
    fun `libraries of 0, 5 and 200 titles`() = runBlocking {
        jellyfin.now = { now }
        jellyfin.generate(films = 0)
        assertEquals(emptyList<HomeRow>(), loadAll(feed("alex", LocalDate.of(2026, 3, 1))).filter { it.items.isNotEmpty() })

        jellyfin.generate(films = 5)
        assertEquals(listOf(RowSpec.RecentFilms), loadAll(feed("demo", LocalDate.of(2026, 3, 1))).map { it.spec })

        jellyfin.generate(films = 200, series = 5, seed = 3)
        jellyfin.items.filter { it.type == "Movie" }.take(5).forEach { film ->
            jellyfin.setData("alex", film.name) { it.copy(played = true, lastPlayed = now) }
        }
        val rows = loadAll(HomeFeed(library("alex"), HomeCache(MemoryStore()), "alex-200", scope, today = { LocalDate.of(2026, 3, 1) }, io = dispatcher))
        val mixed = rows.filter { it.spec.kind != RowKind.FIXED }
        assertTrue(mixed.size >= 5)
        assertTrue(mixed.all { it.items.size >= HomePlanner.MIN_ITEMS })
    }

    @Test
    fun `cached rows show at once and rows on screen do not move while refreshing`() = runBlocking {
        bigLibrary()
        val firstVisit = loadAll(feed())
        val before = firstVisit.first { it.spec == RowSpec.ContinueWatching }.items.map { it.id }

        // Meanwhile another title was started on another device; the cached page comes first.
        val other = jellyfin.items.filter { it.type == "Movie" }[100]
        jellyfin.setData("alex", other.name) { it.copy(positionTicks = 1_000, lastPlayed = now.plusSeconds(60)) }
        jellyfin.delayMs = 1_500
        val second = feed()
        second.start()
        val cached = withTimeout(1_000) { second.state.first { !it.placeholder } }
        assertEquals(before, cached.rows.first().items.map { it.id })

        // After the refresh the row under the focus still has the same titles in the same order.
        jellyfin.delayMs = 0
        delay(4_000)
        assertEquals(before, second.state.value.rows.first().items.map { it.id })

        // The next visit shows the new title.
        second.start()
        withTimeout(10_000) { second.state.first { state -> state.rows.first().items.firstOrNull()?.id == other.id } }
        Unit
    }

    @Test
    fun `home sections - chosen order, switched off, sections after the curated rows come last`() = runBlocking {
        bigLibrary()
        val sections = HomeSections()
            .toggle(HomeSection.CONTINUE)
            .move(HomeSection.RECENT_FILMS, 10)
            .move(HomeSection.RECENT_SERIES, -10)
        assertEquals(HomeSection.CURATED, sections.shown()[sections.shown().size - 2])
        val rows = loadAll(feed(sections = sections))
        assertTrue(rows.none { it.spec == RowSpec.ContinueWatching })
        assertEquals(RowSpec.RecentSeries, rows.first().spec)
        assertEquals(RowSpec.RecentFilms, rows.last().spec)
        assertTrue(rows.size > 6)

        // Without the curated rows only the sections are left, at once on the next visit.
        var chosen = HomeSections()
        val feed = HomeFeed(library("alex"), HomeCache(store), jellyfin.user("alex").id, scope, today = { LocalDate.of(2026, 12, 16) }, io = dispatcher, sections = { chosen })
        loadAll(feed)
        chosen = chosen.toggle(HomeSection.CURATED)
        feed.start()
        withTimeout(10_000) { feed.state.first { state -> state.rows.isNotEmpty() && state.rows.all { it.spec.kind == RowKind.FIXED } } }
        // Sections never touch the Films page.
        val films = loadAll(feed(page = PageScope(Category.FILMS), sections = HomeSections().toggle(HomeSection.CONTINUE)))
        assertEquals(RowSpec.ContinueWatching, films.first().spec)
    }

    @Test
    fun `home sections - a section added in a later version comes at its default place`() {
        val old = HomeSections(order = listOf(HomeSection.NEXT_UP, HomeSection.CONTINUE, HomeSection.CURATED))
        assertEquals(
            listOf(HomeSection.NEXT_UP, HomeSection.REQUESTS, HomeSection.NEW_EPISODES, HomeSection.RECENT_FILMS, HomeSection.RECENT_SERIES, HomeSection.SEASON_PREMIERES, HomeSection.LIVE_TV, HomeSection.CONTINUE, HomeSection.CURATED),
            old.ordered(),
        )
    }

    /** IDEAS S1: the row "Your requests" never holds up the page and never moves what has the focus. */
    @Test
    fun `your requests - after Next up, late answers follow, gone without Seerr`() = runBlocking {
        bigLibrary()
        fun asked(id: Int, state: SeerrState) = MediaItem("seerr-movie-$id-$id", "Film $id", ItemKind.MOVIE, outside = Outside(SeerrKind.FILM, id, state = state))
        var on = true
        var answer: List<MediaItem>? = listOf(asked(1, SeerrState.WAITING))
        var wait = 0L
        fun feed() = HomeFeed(library("alex"), HomeCache(store), jellyfin.user("alex").id, scope, today = { LocalDate.of(2026, 12, 16) }, io = dispatcher, requests = HomeRequests({ on }) {
            delay(wait)
            answer
        })
        suspend fun HomeFeed.until(check: (List<HomeRow>) -> Boolean) = withTimeout(20_000) { state.first { !it.placeholder && check(it.rows) } }.rows
        fun List<HomeRow>.requests() = firstOrNull { it.spec == RowSpec.Requests }

        val first = feed().also { it.start() }
        val rows = first.until { it.requests() != null }
        val before = rows.takeWhile { it.spec != RowSpec.Requests }.map { it.spec }
        assertTrue("after what was begun", before.isNotEmpty() && before.all { it == RowSpec.ContinueWatching || it == RowSpec.NextUp })
        assertEquals(RowSpec.NewForYou.key, HomeSections().shown().let { it[it.indexOf(HomeSection.REQUESTS) + 1].spec()!!.key })

        // Every minute while something downloads: the tiles change, the order with the focus in it does not.
        val place = rows.indexOfFirst { it.spec == RowSpec.Requests }
        first.focusRow(place)
        answer = listOf(asked(2, SeerrState.WAITING), asked(1, SeerrState.DOWNLOADING))
        first.refreshRequests()
        val changed = first.until { it.requests()!!.items.size == 2 }.requests()!!
        assertEquals(listOf("Film 1", "Film 2"), changed.items.map { it.name })
        assertEquals(SeerrState.DOWNLOADING, changed.items.first().outside!!.state)
        first.focusRow(0)
        first.refreshRequests()
        first.until { it.requests()!!.items.first().name == "Film 2" }
        answer = null
        first.refreshRequests()
        delay(100)
        assertEquals("no answer changes nothing", 2, first.state.value.rows.requests()!!.items.size)

        // A slow Seerr: the page is there before its row.
        store.values.clear()
        answer = listOf(asked(3, SeerrState.WAITING))
        wait = 3_000
        val slow = feed().also { it.start() }
        assertEquals(null, slow.until { true }.requests())
        assertEquals("Film 3", slow.until { it.requests() != null }.requests()!!.items.single().name)

        // A kids' profile now, or Seerr is gone: not even from the cache.
        on = false
        wait = 0
        val kids = feed().also { it.start() }
        assertEquals(null, kids.until { true }.requests())
        slow.start()
        slow.until { it.requests() == null }
        Unit
    }

    @Test
    fun `thumbs down takes a title out of every curated row but not out of Continue watching`() = runBlocking {
        bigLibrary()
        val feed = feed()
        feed.start()
        val rows = withTimeout(20_000) { feed.state.first { !it.placeholder && it.rows.size >= 4 } }.rows
        val started = rows.first { it.spec == RowSpec.ContinueWatching }.items.first()
        val curated = rows.first { it.spec != RowSpec.ContinueWatching && it.spec != RowSpec.NextUp && it.items.size > 1 }.items.first()
        feed.dislike(started.id)
        feed.dislike(curated.id)
        val after = feed.state.value.rows
        assertTrue(after.first { it.spec == RowSpec.ContinueWatching }.items.any { it.id == started.id })
        assertTrue(after.filter { it.spec != RowSpec.ContinueWatching && it.spec != RowSpec.NextUp }.none { row -> row.items.any { it.id == curated.id || it.id == started.id } })
    }

    @Test
    fun `a server that goes away keeps the rows that are shown`() = runBlocking {
        bigLibrary()
        val feed = feed()
        feed.start()
        withTimeout(20_000) { feed.state.first { !it.placeholder && it.rows.size >= 4 } }
        feed.focusRow(3)
        val shown = withTimeout(20_000) { feed.state.first { it.rows.size >= 7 } }.rows
        jellyfin.unreachable = true
        feed.focusRow(shown.size - 1)
        delay(1_000)
        assertEquals(shown.map { it.spec.key }, feed.state.value.rows.take(shown.size).map { it.spec.key })
        assertTrue(feed.state.value.rows.size >= shown.size)
    }

    @Test
    fun `nothing loaded - the page says so and Try again loads it`() = runBlocking {
        bigLibrary()
        jellyfin.unreachable = true
        val feed = feed()
        feed.start()
        val failed = withTimeout(20_000) { feed.state.first { !it.placeholder } }
        assertTrue(failed.failed)
        assertEquals(emptyList<HomeRow>(), failed.rows)

        jellyfin.unreachable = false
        feed.retry()
        val loaded = withTimeout(20_000) { feed.state.first { !it.placeholder && it.rows.size >= 4 } }
        assertFalse(loaded.failed)
    }

    @Test
    fun `a failing row never empties the page - the others show`() = runBlocking {
        bigLibrary()
        jellyfin.failingPaths = setOf("/Shows/NextUp", "/UserItems/Resume")
        val feed = feed()
        feed.start()
        val state = withTimeout(20_000) { feed.state.first { !it.placeholder && it.rows.isNotEmpty() } }
        assertFalse(state.failed)
        assertTrue(state.rows.none { it.spec == RowSpec.NextUp || it.spec == RowSpec.ContinueWatching })
        assertTrue(state.rows.any { it.spec == RowSpec.RecentFilms })
    }

    @Test
    fun `each profile has its own cached page`() = runBlocking {
        bigLibrary()
        loadAll(feed("alex"))
        val demo = feed("demo")
        jellyfin.unreachable = true
        demo.start()
        delay(1_500)
        // Nothing of alex's page: demo has no cache, so it is an empty page, not alex's rows.
        val rows = demo.state.value.rows
        assertTrue(rows.isEmpty() || rows.all { it.items.isEmpty() })
    }

    private class MemoryStore : SecretStore {
        val values = ConcurrentHashMap<String, ByteArray>()
        override fun get(name: String): ByteArray? = values[name]
        override fun put(name: String, value: ByteArray) {
            values[name] = value
        }
        override fun remove(name: String) {
            values.remove(name)
        }
    }
}
