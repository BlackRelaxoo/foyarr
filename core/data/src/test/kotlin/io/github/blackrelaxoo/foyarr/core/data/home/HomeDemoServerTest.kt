package io.github.blackrelaxoo.foyarr.core.data.home

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.AccountResult
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.SdkJellyfinAccounts
import io.github.blackrelaxoo.foyarr.core.data.library.SdkLibraryRepository
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Every home row query against a real Jellyfin, the public demo server: each must be accepted.
 * Needs the network, so it only runs with `FOYARR_DEMO=1` (not in CI). Prints the rows it gets.
 */
class HomeDemoServerTest {
    @Test
    fun `the demo server answers every home row query`() = runBlocking {
        assumeTrue("set FOYARR_DEMO=1 to run against demo.jellyfin.org", System.getenv("FOYARR_DEMO") == "1")
        val address = ServerAddress.parse("https://demo.jellyfin.org/stable")!!
        val identity = ClientIdentity("Foyarr", "test", "Test", "foyarr-demo-test")
        val session = MutableServerSession(ServerSession(address))
        val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        val apis = JellyfinApiFactory(client, identity)
        val accounts = SdkJellyfinAccounts(apis, address)
        val user = (accounts.signIn("demo", "") as AccountResult.Success).value
        try {
            session.set(ServerSession(address, user.token))
            val library = SdkLibraryRepository(apis, address, user.id, user.token)
            val signals = assertNotNull(library.homeSignals()).let { library.homeSignals()!! }
            println("finished ${signals.finished.size}, genres ${signals.genres}, watched ${signals.watchedGenres}")
            val specs = RowSpec.fixed + HomePlanner.plan(signals, LocalDate.of(2026, 12, 16), user.id) + listOf(
                RowSpec.OneGenre(signals.genres.firstOrNull() ?: "Drama"),
                RowSpec.Decade(1990), RowSpec.UnderHundredMinutes, RowSpec.TopRatedUnseen, RowSpec.StartedAndForgotten,
                RowSpec.WatchAgain, RowSpec.Collections, RowSpec.Seasonal(RowSpec.Season.CHRISTMAS), RowSpec.Seasonal(RowSpec.Season.HALLOWEEN),
            ) + Mood.entries.map { RowSpec.InMood(it, it.tagsIn(signals.tags)) } + TimeSlot.entries.map { RowSpec.ForTime(it) } + listOf(
                RowSpec.WholeFamily, RowSpec.HiddenGems, RowSpec.LongTimeNoSee, RowSpec.NewForYou, RowSpec.SeasonPremieres, RowSpec.Anniversaries,
                RowSpec.AwardWinners(listOf("oscar")), RowSpec.Classics(emptyList()), RowSpec.ContinueTheSeries,
                RowSpec.FromCountry(signals.countries.keys.firstOrNull() ?: "Germany"),
            )
            println("tags ${signals.tags.size}, collections ${signals.collections.size}, countries ${signals.countries}, liked ${signals.liked.size}")
            println("activity ${library.recentActivity(60)}")
            val admin = library.isAdministrator()
            println("admin $admin, server top ten ${if (admin) library.serverTopTen(7) else "not asked"}")
            for (spec in specs.distinctBy { it.key }) {
                val items = library.homeRow(spec, 1)
                println("${spec.key}: ${items?.size} ${items?.take(3)?.map { it.name }}")
                assertNotNull("${spec.key} failed", items)
            }
        } finally {
            accounts.signOut(user.token)
        }
    }
}
