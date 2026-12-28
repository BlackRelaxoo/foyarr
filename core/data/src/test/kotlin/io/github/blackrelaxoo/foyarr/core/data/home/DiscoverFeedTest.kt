package io.github.blackrelaxoo.foyarr.core.data.home

import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.seerr.Outside
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrAbility
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrAnswer
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrArrivals
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrAsked
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrDetails
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrMe
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrPage
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrProblem
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrService
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrSource
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrStatus
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrTitle
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrTrends
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page "Discover" (IDEAS S5): what loads when. */
class DiscoverFeedTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val asked = CopyOnWriteArrayList<String>()
    private var answering = true

    @After fun close() = scope.cancel()

    private fun titles(from: Int, count: Int, kind: SeerrKind) = List(count) { SeerrTitle(from + it, kind, "${kind.path} ${from + it}") }

    private val source = object : SeerrSource {
        override val can = SeerrAbility.entries.toSet()
        private fun <T> answer(what: String, value: () -> T): SeerrAnswer<T> {
            asked += what
            return if (answering) SeerrAnswer.Yes(value()) else SeerrAnswer.No(SeerrProblem.NOT_ANSWERING)
        }

        // The first page has little left: the server has the rest.
        override suspend fun trending(page: Int) = answer("trending $page") { SeerrPage(titles(page * 100, if (page == 1) 2 else 20, SeerrKind.FILM), (page + 1).takeIf { page < 8 }) }
        override suspend fun comingSoon(kind: SeerrKind, page: Int) = answer("coming ${kind.path} $page") { SeerrPage(if (kind == SeerrKind.SERIES) emptyList() else titles(5000 + page * 100, 20, kind), null) }
        override suspend fun services(kind: SeerrKind) = answer("services") { List(30) { SeerrService(it, "Service $it") } }
        override suspend fun popularOn(service: Int, kind: SeerrKind, page: Int) = answer("service $service ${kind.path} $page") { SeerrPage(titles(10_000 * (service + 1), 10, kind), null) }
        override suspend fun me(): SeerrAnswer<SeerrMe> = throw AssertionError()
        override suspend fun search(term: String): SeerrAnswer<List<SeerrTitle>> = throw AssertionError()
        override suspend fun title(kind: SeerrKind, id: Int): SeerrAnswer<SeerrDetails> = throw AssertionError()
        override suspend fun mine(): SeerrAnswer<List<SeerrAsked>> = throw AssertionError()
        override suspend fun request(kind: SeerrKind, id: Int, seasons: List<Int>?): SeerrAnswer<Unit> = throw AssertionError()
        override suspend fun arrivals(mark: String?): SeerrAnswer<SeerrArrivals> = throw AssertionError()
        override suspend fun trends(library: LibraryRepository): SeerrTrends? = throw AssertionError()
    }

    private var requests: List<MediaItem>? = emptyList()
    private val feed = DiscoverFeed(source, scope) { requests }

    private suspend fun rows(until: (List<HomeRow>) -> Boolean) = withTimeout(10_000) { feed.state.first { !it.placeholder && until(it.rows) } }.rows

    @Test
    fun `rows load as the focus comes near and grow to the right`() = runBlocking {
        feed.start()
        val first = rows { it.size >= 4 }
        assertEquals("the empty row is left out", listOf("outside-trending", "outside-coming-films", "outside-service-0"), first.take(3).map { it.spec.key })
        assertTrue("a short first page is filled up", first[0].items.size >= 20)
        assertEquals("films and series in turns", listOf("movie 10000", "tv 10000", "movie 10001"), first[2].items.take(3).map { it.name })
        assertTrue("not everything at once", asked.none { it.startsWith("service 7") })

        feed.focus(0, 0)
        val before = asked.count { it.startsWith("trending") }
        feed.focus(0, first[0].items.size - 1)
        assertTrue(rows { it[0].items.size > first[0].items.size }[0].items.size > first[0].items.size)
        assertEquals(before + 1, asked.count { it.startsWith("trending") })

        (1..9).forEach { step ->
            feed.focus(step, 0)
            rows { it.size > step || it.size == 10 }
        }
        assertEquals("eight services", 10, rows { it.size == 10 }.size)
    }

    @Test
    fun `without an answer it says why, and tries again`() = runBlocking {
        answering = false
        feed.start()
        withTimeout(10_000) { feed.state.first { it.failed } }
        assertEquals(SeerrProblem.NOT_ANSWERING, feed.problem.value)
        answering = true
        feed.retry()
        assertTrue(rows { it.size >= 3 }.isNotEmpty())
        assertEquals(null, feed.problem.value)
        assertFalse(feed.state.value.failed)
    }

    @Test
    fun `what was just asked for is on top and marked in the rows`() = runBlocking {
        feed.start()
        rows { it.size >= 3 }
        requests = listOf(MediaItem("seerr-movie-100-41", "movie 100", ItemKind.MOVIE, outside = Outside(SeerrKind.FILM, 100, status = SeerrStatus.REQUESTED)))
        feed.start()
        val rows = rows { it.first().spec == RowSpec.Requests }
        assertEquals(SeerrStatus.REQUESTED, rows[1].items.first { it.outside!!.id == 100 }.outside!!.status)
        assertEquals(SeerrStatus.NONE, rows[1].items.first { it.outside!!.id == 101 }.outside!!.status)
    }
}
