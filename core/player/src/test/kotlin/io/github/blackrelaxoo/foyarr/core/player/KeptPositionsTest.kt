package io.github.blackrelaxoo.foyarr.core.player

import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.library.PositionSync
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.library.SdkLibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.StoredPendingPositions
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
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Phase A: a position never gets lost when the server or the proxy session is gone at the end of playback. */
class KeptPositionsTest {
    private val proxy = FakeProxy()
    private val address = ServerAddress.of(proxy.appUrl)
    private val token = proxy.jellyfin.issueToken("alex")
    private val userId = proxy.jellyfin.user("alex").id
    private val session = MutableServerSession(ServerSession(address, token))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val cookies = HostBoundCookieJar(session, InMemoryCookieStorage())
    private val client = FoyarrHttpClient.create(session, cookies, identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val apis = JellyfinApiFactory(client, identity)
    private val store = object : SecretStore {
        val map = HashMap<String, ByteArray>()
        override fun get(name: String) = map[name]
        override fun put(name: String, value: ByteArray) { map[name] = value }
        override fun remove(name: String) { map.remove(name) }
    }
    private val pending = StoredPendingPositions(store)
    private var clock = Instant.parse("2026-12-16T20:00:00Z")
    private val playback = JellyfinPlayback(apis, address, userId, token, pending) { clock.toEpochMilli() }
    private val library = SdkLibraryRepository(apis, address, userId, token)
    private val sync = PositionSync(pending, userId, library)

    private fun filmId(name: String) = proxy.jellyfin.item(name).id

    init {
        // The server's "last played" follows the test clock, not today's date.
        proxy.jellyfin.now = { clock }
    }

    @After
    fun tearDown() = proxy.close()

    @Test
    fun `server down at the stop - the position is kept and sent when it is back, with the original time`() = runBlocking {
        val stream = playback.open(filmId("Perihel"), 0, DeviceProfiles.build(TestCaps.oldBox))
        playback.reportStart(stream, 0, paused = false)
        proxy.jellyfin.unreachable = true
        assertEquals(false, playback.reportStopped(stream, 1_200_000))
        assertEquals(1_200_000 * TICKS_PER_MS, pending.all(userId).single().positionTicks)

        // Still down: nothing is lost by trying.
        assertEquals(PositionSync.Outcome.FAILED, sync.flush().values.single())
        assertEquals(1, pending.all(userId).size)

        proxy.jellyfin.unreachable = false
        assertEquals(PositionSync.Outcome.SENT, sync.flush().values.single())
        assertTrue(pending.all(userId).isEmpty())
        assertEquals(1_200_000 * TICKS_PER_MS, proxy.jellyfin.position("alex", "Perihel"))
        assertEquals(clock, proxy.jellyfin.data("alex", "Perihel").lastPlayed)
        // The home rows show it too.
        assertEquals(1_200_000 * TICKS_PER_MS, library.homeRow(RowSpec.RecentFilms, 0)!!.first { it.name == "Perihel" }.positionTicks)
    }

    @Test
    fun `proxy session expired - the position is kept and sent after signing in again`() = runBlocking {
        val stream = playback.open(filmId("Perihel"), 0, DeviceProfiles.build(TestCaps.oldBox))
        playback.reportStart(stream, 0, paused = false)
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        playback.keepLocally(stream, 600_000) // what the reporter does when it abandons playback
        try {
            sync.flush()
            fail("expected ProxyExpiredException")
        } catch (_: ProxyExpiredException) {
        }
        assertEquals(1, pending.all(userId).size)

        proxy.mode = FakeProxy.Mode.NONE // signed in again
        sync.flush()
        assertEquals(600_000 * TICKS_PER_MS, proxy.jellyfin.position("alex", "Perihel"))
    }

    @Test
    fun `a newer position from another device is never overwritten`() = runBlocking {
        val stream = playback.open(filmId("Perihel"), 0, DeviceProfiles.build(TestCaps.oldBox))
        proxy.jellyfin.unreachable = true
        playback.reportStopped(stream, 1_200_000)
        proxy.jellyfin.unreachable = false

        // Later, on the phone, the film went on to 40 minutes.
        proxy.jellyfin.setPosition("alex", "Perihel", 2_400_000 * TICKS_PER_MS, at = clock.plusSeconds(600))
        assertEquals(PositionSync.Outcome.NEWER_ON_SERVER, sync.flush().values.single())
        assertEquals(2_400_000 * TICKS_PER_MS, proxy.jellyfin.position("alex", "Perihel"))
        assertTrue(pending.all(userId).isEmpty())
    }

    @Test
    fun `an older position on the server is replaced`() = runBlocking {
        proxy.jellyfin.setPosition("alex", "Perihel", 300_000 * TICKS_PER_MS, at = clock.minusSeconds(3_600))
        val stream = playback.open(filmId("Perihel"), 300_000, DeviceProfiles.build(TestCaps.oldBox))
        proxy.jellyfin.unreachable = true
        playback.reportStopped(stream, 1_500_000)
        proxy.jellyfin.unreachable = false
        sync.flush()
        assertEquals(1_500_000 * TICKS_PER_MS, proxy.jellyfin.position("alex", "Perihel"))
    }

    @Test
    fun `a kept position near the end counts as watched`() = runBlocking {
        val stream = playback.open(filmId("Perihel"), 0, DeviceProfiles.build(TestCaps.oldBox))
        proxy.jellyfin.unreachable = true
        playback.reportStopped(stream, 3_700_000) // of 3,780,000 ms
        proxy.jellyfin.unreachable = false
        sync.flush()
        assertEquals(0, proxy.jellyfin.position("alex", "Perihel"))
        assertTrue(proxy.jellyfin.data("alex", "Perihel").played)
    }

    @Test
    fun `a report that arrives removes the kept position, and kept positions survive a restart`() = runBlocking {
        val stream = playback.open(filmId("Perihel"), 0, DeviceProfiles.build(TestCaps.oldBox))
        proxy.jellyfin.unreachable = true
        playback.reportProgress(stream, 100_000, paused = false)
        assertEquals(1, StoredPendingPositions(store).all(userId).size) // a new instance reads the same store

        proxy.jellyfin.unreachable = false
        assertTrue(playback.reportProgress(stream, 110_000, paused = false))
        assertTrue(pending.all(userId).isEmpty())
    }

    @Test
    fun `kept positions belong to one profile`() = runBlocking {
        val stream = playback.open(filmId("Perihel"), 0, DeviceProfiles.build(TestCaps.oldBox))
        proxy.jellyfin.unreachable = true
        playback.reportStopped(stream, 1_200_000)
        proxy.jellyfin.unreachable = false
        val demoId = proxy.jellyfin.user("demo").id
        val demoSync = PositionSync(pending, demoId, SdkLibraryRepository(apis, address, demoId, proxy.jellyfin.issueToken("demo")))
        assertTrue(demoSync.flush().isEmpty())
        assertEquals(0, proxy.jellyfin.position("demo", "Perihel"))
        assertEquals(1, pending.all(userId).size)
    }
}
