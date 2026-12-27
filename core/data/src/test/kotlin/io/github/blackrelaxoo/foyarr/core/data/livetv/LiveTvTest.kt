package io.github.blackrelaxoo.foyarr.core.data.livetv

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeLiveTv
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Live TV against a server that answers like Jellyfin 12, behind the fake proxy. */
class LiveTvTest {
    private val now = Instant.parse("2026-12-22T19:10:00Z")
    private val proxy = FakeProxy()
    private val address = ServerAddress.of(proxy.appUrl)
    private val demo = proxy.jellyfin.user("demo").id
    private val alex = proxy.jellyfin.user("alex").id
    private val fake = FakeLiveTv(proxy.jellyfin.serverId) { now }.apply {
        fill()
        enabledUsers += demo
        recordingUsers += demo
    }

    private fun live(user: String): SdkLiveTv {
        val token = proxy.jellyfin.issueToken(user)
        val session = MutableServerSession(ServerSession(address, token))
        val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
        val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
            .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
        return SdkLiveTv(JellyfinApiFactory(client, identity), address, proxy.jellyfin.user(user).id, token) { now.toEpochMilli() }
    }

    @After
    fun tearDown() = proxy.close()

    @Test
    fun `only for users and servers that have it`() = runBlocking<Unit> {
        assertEquals("no tuner at all", false, live("demo").available())
        proxy.jellyfin.liveTv = fake
        assertEquals(true, live("demo").available())
        assertEquals("not for this user", false, live("alex").available())
        assertTrue(live("demo").mayRecord())
        assertFalse(live("alex").mayRecord())
        proxy.jellyfin.unreachable = true
        assertNull("no answer is not a no", live("demo").available())
        proxy.jellyfin.unreachable = false
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        assertThrows(ProxyExpiredException::class.java) { runBlocking { live("demo").available() } }
        assertThrows(ProxyExpiredException::class.java) { runBlocking { live("demo").channels() } }
        assertTrue(alex.isNotEmpty())
    }

    @Test
    fun `channels with what is on, and the guide between two times`() = runBlocking<Unit> {
        proxy.jellyfin.liveTv = fake
        val tv = live("demo")
        val channels = tv.channels()!!
        assertEquals(12, channels.size)
        assertEquals("1", channels.first().number)
        assertTrue(channels.all { it.now!!.airing(now.toEpochMilli()) })
        assertTrue(tv.setFavorite(channels[2].id, true))
        assertEquals(listOf(channels[2].name), tv.channels()!!.filter { it.favorite }.map { it.name })

        val from = now.toEpochMilli()
        val guide = tv.guide(channels.take(3).map { it.id }, from, from + 2 * HOUR)!!
        assertEquals(channels.take(3).map { it.id }.toSet(), guide.map { it.channelId }.toSet())
        assertTrue("only what overlaps", guide.all { it.endMs > from && it.startMs < from + 2 * HOUR })
        guide.groupBy { it.channelId }.values.forEach { row -> row.zipWithNext { a, b -> assertEquals("without gaps", a.endMs, b.startMs) } }
        assertEquals(emptyList<Program>(), tv.guide(emptyList(), from, from + HOUR))

        assertTrue(tv.onNow()!!.all { it.airing(from) })
        assertTrue(tv.comingUp()!!.all { it.startMs > from })
        assertTrue(tv.comingUp(ProgramKind.SPORT)!!.let { sport -> sport.isNotEmpty() && sport.all { ProgramKind.SPORT in it.kinds && it.live } })
    }

    @Test
    fun `record once, cancel, a series with its options, cancel all`() = runBlocking<Unit> {
        proxy.jellyfin.liveTv = fake
        val tv = live("demo")
        val film = tv.comingUp(ProgramKind.FILM)!!.first()
        assertTrue(tv.record(film.id))
        val planned = tv.planned()!!.single()
        assertEquals(film.title to film.startMs, planned.title to planned.startMs)
        assertFalse(planned.running)
        val again = tv.comingUp(ProgramKind.FILM)!!.first { it.id == film.id }
        assertEquals("the guide knows it", planned.id, again.timerId)
        assertTrue(tv.cancel(planned.id))
        assertEquals(emptyList<PlannedRecording>(), tv.planned())
        assertFalse("gone already", tv.cancel(planned.id))

        assertTrue(tv.record(tv.onNow()!!.first().id))
        assertTrue("running at once", tv.planned()!!.single().running)
        tv.cancel(tv.planned()!!.single().id)

        val episode = tv.comingUp(ProgramKind.SERIES)!!.first()
        val defaults = tv.defaults(episode.id)!!
        assertEquals(RecordingOptions(startEarlyMinutes = 1, stopLateMinutes = 2), defaults)
        assertTrue(tv.recordSeries(episode.id, defaults.copy(newOnly = false, keepUpTo = 5)))
        val series = tv.series()!!.single()
        assertEquals(episode.title, series.title)
        assertEquals(defaults.copy(newOnly = false, keepUpTo = 5), series.options)
        assertTrue("every episode is planned", tv.planned()!!.let { all -> all.size > 1 && all.all { it.seriesTimerId == series.id } })
        assertTrue(tv.changeSeries(series.id, series.options.copy(stopLateMinutes = 10, anyChannel = true)))
        assertEquals(10 to true, tv.series()!!.single().options.let { it.stopLateMinutes to it.anyChannel })
        assertEquals("what is not shown stays", "Daily", fake.seriesTimers.values.single()["DayPattern"].toString().trim('"'))
        assertTrue(tv.cancelSeries(series.id))
        assertEquals(0, tv.series()!!.size + tv.planned()!!.size)
    }

    @Test
    fun `finished recordings are titles of the library`() = runBlocking<Unit> {
        proxy.jellyfin.liveTv = fake
        fake.recordings += proxy.jellyfin.item("Perihel").id
        assertEquals(listOf("Perihel"), live("demo").recordings()!!.map { it.name })
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
