package io.github.blackrelaxoo.foyarr.core.data.home

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.library.SdkLibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.seerr.CompanionSeerr
import io.github.blackrelaxoo.foyarr.core.data.seerr.DirectSeerr
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrAbility
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrConfig
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.JellyfinAuthorization
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSeerr
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** IDEAS S6: the Top 10 from the trends Seerr knows, against the fake Jellyfin and a fake Seerr, or the plugin. */
class TrendsTest {
    private val proxy = FakeProxy()
    private val jellyfin get() = proxy.jellyfin
    private val seerr = FakeSeerr()
    private val seerrHost = FakeProxy().also { it.upstream = seerr::handle }
    private val address = ServerAddress.of(proxy.appUrl)
    private val session = MutableServerSession(ServerSession(address))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val apis = JellyfinApiFactory(client, identity)
    private val now = Instant.parse("2026-12-16T18:00:00Z")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = MapStore()
    private var today = LocalDate.of(2026, 12, 16)
    private var clock = 0L
    private val alex by lazy { SdkLibraryRepository(apis, address, jellyfin.user("alex").id, jellyfin.issueToken("alex")) { now } }

    @After
    fun tearDown() {
        scope.cancel()
        proxy.close()
        seerrHost.close()
    }

    private fun source() = TrendsSource(store, scope, { today }, { clock })
    private fun seerrClient() = DirectSeerr(client, SeerrConfig(ServerAddress.parse(seerrHost.appUrl.toString())!!, seerr.apiKey), null)
    private suspend fun TrendsSource.names(category: Category) = of("alex", category, seerrClient(), alex).map { jellyfin.itemById(it)!!.name }

    private fun film(number: Int, tmdb: Int? = number) = add("Film $number", "Movie", FakeJellyfin.FILMS_LIBRARY, tmdb)
    private fun series(number: Int, tmdb: Int? = number) = add("Series $number", "Series", FakeJellyfin.SERIES_LIBRARY, tmdb)
    private fun add(name: String, type: String, library: String, tmdb: Int?) {
        jellyfin.items += FakeJellyfin.Item(id = "a" + (jellyfin.items.size + 1).toString().padStart(31, '0'), name = name, type = type, libraryId = library, tmdb = tmdb, year = 2024, communityRating = 7f)
    }

    /** What the world watches: 60 titles, of each kind every other one, with people between them. */
    private fun world() {
        seerr.trending += (1..60).flatMap { listOf((if (it % 2 == 0) "movie" else "tv") to it) + if (it % 10 == 0) listOf("person" to it) else emptyList() }
    }

    @Test
    fun `only what the server has, in the order of the trends - films, series, and both mixed`() = runBlocking {
        world()
        // TMDB counts films and series apart: film 7 is not series 7.
        listOf(44, 7, 2, 30, 12, 16, 4, 58).forEach { film(it) }
        listOf(51, 3, 9, 33, 21, 12).forEach { series(it) }
        film(6, tmdb = null)
        val source = source()
        assertEquals(listOf(2, 4, 12, 16, 30, 44, 58).map { "Film $it" }, source.names(Category.FILMS))
        assertEquals(listOf(3, 9, 21, 33, 51).map { "Series $it" }, source.names(Category.SERIES))
        assertEquals(listOf("Film 2", "Series 3", "Film 4", "Series 9", "Film 12", "Film 16", "Series 21", "Film 30", "Series 33", "Film 44"), source.names(Category.ALL))
    }

    @Test
    fun `asked once a day, yesterday's list shows at once, and it survives a restart`() = runBlocking {
        world()
        (2..20 step 2).forEach { film(it) }
        source().names(Category.FILMS)
        val asked = seerr.received.size
        val source = source()
        assertEquals("Film 2", source.names(Category.FILMS).first())
        assertEquals("nothing is asked twice a day", asked, seerr.received.size)

        today = today.plusDays(1)
        seerr.trending.clear()
        seerr.trending += (20 downTo 2 step 2).map { "movie" to it }
        assertEquals("yesterday's at once", "Film 2", source.names(Category.FILMS).first())
        withTimeout(10_000) { while (source.names(Category.FILMS).first() != "Film 20") delay(20) }

        // Weeks later the old list is worth nothing any more.
        today = today.plusDays(20)
        seerr.trending.reverse()
        assertEquals("Film 2", source.names(Category.FILMS).first())
        source.remove("alex")
        assertTrue(store.map.isEmpty())
    }

    @Test
    fun `without an answer nothing, and not asked again on every visit`() = runBlocking {
        world()
        film(2)
        seerrHost.upstream = proxy.jellyfin::handle
        val source = source()
        assertTrue(source.names(Category.FILMS).isEmpty())
        seerrHost.upstream = seerr::handle
        assertTrue(source.names(Category.FILMS).isEmpty())
        assertTrue(seerr.received.isEmpty())
        clock += TimeUnit.MINUTES.toMillis(16)
        assertEquals(listOf("Film 2"), source.names(Category.FILMS))
    }

    @Test
    fun `through the plugin, which knows by itself what is here`() = runBlocking {
        listOf(4, 2).forEach { film(it) }
        listOf(3, 1).forEach { series(it) }
        val companion = FakeCompanion(jellyfin).also { jellyfin.companion = it }
        companion.trends += (1..60).map { (if (it % 2 == 0) "movie" else "series") to it }
        val plugin = CompanionSeerr(client, address, JellyfinAuthorization.headerValue(identity, jellyfin.issueToken("alex")), setOf(SeerrAbility.TRENDS))
        val source = source()
        suspend fun names(category: Category) = source.of("alex", category, plugin, alex).map { jellyfin.itemById(it)!!.name }
        assertEquals(listOf("Film 2", "Film 4"), names(Category.FILMS))
        assertEquals(listOf("Series 1", "Series 3"), names(Category.SERIES))
        assertEquals(listOf("Series 1", "Film 2", "Series 3", "Film 4"), names(Category.ALL))
        assertEquals("films, series and both, once a day", 3, companion.received.size)
    }

    private suspend fun topTen(page: PageScope): HomeRow? {
        val source = source()
        source.of("alex", page.category, seerrClient(), alex)
        val household = Household(topTen = jellyfin.items.reversed().take(10).map { it.id }, topTenServer = true)
        val feed = HomeFeed(alex, HomeCache(MapStore()), "alex-${page.key}", scope, today = { today }, page = page, household = { household }, trends = { source.of("alex", page.category, seerrClient(), alex) })
        feed.start()
        withTimeout(20_000) { feed.state.first { !it.placeholder } }
        repeat(40) { step ->
            feed.focusRow(step)
            delay(25)
        }
        return feed.state.value.rows.singleOrNull { it.spec is RowSpec.TopTen }
    }

    @Test
    fun `each page has its own, fewer than ten show, fewer than five leave the server's`() = runBlocking {
        world()
        (2..14 step 2).forEach { film(it) } // seven
        (1..7 step 2).forEach { series(it) } // four
        (100..120).forEach { film(it) }
        (100..120).forEach { series(it) }

        val films = topTen(PageScope.FILMS)!!
        assertEquals(Category.FILMS, (films.spec as RowSpec.TopTen).trends)
        assertEquals((2..14 step 2).map { "Film $it" }, films.items.map { it.name })

        val series = topTen(PageScope.SERIES)!!
        assertEquals("four are too few", null, (series.spec as RowSpec.TopTen).trends)
        assertTrue((series.spec as RowSpec.TopTen).server)

        val home = topTen(PageScope.HOME)!!
        assertEquals(Category.ALL, (home.spec as RowSpec.TopTen).trends)
        assertEquals(listOf("Series 1", "Film 2", "Series 3", "Film 4", "Series 5", "Film 6", "Series 7", "Film 8", "Film 10", "Film 12"), home.items.map { it.name })
    }

    @Test
    fun `titles with a thumbs down leave it, and with too few left the server's stands in`() {
        val trends = RowSpec.TopTen((1..6).map { "$it" }, server = false, trends = Category.FILMS)
        fun item(id: Int, likes: Boolean? = null) = io.github.blackrelaxoo.foyarr.core.data.library.MediaItem("$id", "Film $id", io.github.blackrelaxoo.foyarr.core.data.library.ItemKind.MOVIE, likes = likes)
        val twice = (1..6).associate { "$it" to 2 }.toMutableMap()
        assertEquals("a Top 10 keeps its places", 6, HomePlanner.accept(trends, (1..6).map { item(it) }, twice)!!.items.size)
        assertEquals(5, HomePlanner.accept(trends, (1..6).map { item(it, likes = if (it == 1) false else null) }, mutableMapOf())!!.items.size)
        assertEquals(null, HomePlanner.accept(trends, (1..6).map { item(it, likes = if (it < 3) false else null) }, mutableMapOf()))

        val signals = HomeSignals(emptyList(), listOf("Drama"), emptyMap(), household = Household(topTen = (10..16).map { "$it" }, topTenServer = true), trends = trends.ids)
        val plan = HomePlanner.plan(signals, today, "p", PageScope.FILMS)
        assertEquals(listOf(trends, RowSpec.TopTen((10..16).map { "$it" }, server = true)), plan.filterIsInstance<RowSpec.TopTen>())
        assertTrue("not on a genre's page", HomePlanner.plan(signals, today, "p", PageScope(Category.FILMS, genre = "Drama")).none { it is RowSpec.TopTen })
    }

    private class MapStore : SecretStore {
        val map = ConcurrentHashMap<String, ByteArray>()
        override fun get(name: String) = map[name]
        override fun put(name: String, value: ByteArray) { map[name] = value }
        override fun remove(name: String) { map.remove(name) }
    }
}
