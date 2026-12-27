package io.github.blackrelaxoo.foyarr.core.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** The next episode fetched ahead (W4), through the fake proxy: answers, cached start, cleanup. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
// Conscrypt off: Robolectric would install it for the whole test JVM, and the other tests' TLS fails then.
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [35], application = android.app.Application::class)
class NextPreloadTest {
    private val proxy = FakeProxy()
    private val address = ServerAddress.of(proxy.appUrl)
    private val token = proxy.jellyfin.issueToken("alex")
    private val userId = proxy.jellyfin.user("alex").id
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val session = MutableServerSession(ServerSession(address, token))
    private val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val playback = JellyfinPlayback(JellyfinApiFactory(client, identity), address, userId, token)
    private val resolver = StreamResolver(playback, { TestCaps.oldBox }, { BitrateLimits(null, null) }, { SubtitleSupport() }, { null })
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nextCache = NextCache(ApplicationProvider.getApplicationContext())
    private val cache = nextCache.cache

    @After
    fun tearDown() {
        scope.cancel()
        nextCache.release()
        proxy.close()
    }

    private fun filmId(name: String) = proxy.jellyfin.films.first { it.name == name }.id

    private fun waitFor(condition: () -> Boolean) {
        val until = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < until) { "timed out" }
            Thread.sleep(20)
        }
    }

    @Test
    fun `the answers and the start of a direct file are there before the episode starts`() {
        proxy.jellyfin.media["Perihel"] = ByteArray(4096) { it.toByte() }
        val preload = NextPreload(filmId("Perihel"), resolver, nextCache, client, scope, bytes = 1024)
        waitFor { preload.ready() != null }
        val stream = preload.ready()!!.stream
        assertEquals(Delivery.DIRECT_PLAY, stream.info.delivery)
        val key = FoyarrPlayer.cacheKey(stream)
        waitFor { cache.getCachedBytes(key, 0, 4096) >= 1024 }
        // Only the start, and the key holds no server address.
        assertEquals(1024L, cache.getCachedBytes(key, 0, 4096))
        assertFalse(key.contains(proxy.appUrl.host))
        // The next player takes the answers; the cached start stays for it.
        assertNotNull(preload.handOver())
        assertEquals(1024L, cache.getCachedBytes(key, 0, 4096))
    }

    @Test
    fun `dropped - the cached start is removed`() {
        proxy.jellyfin.media["Perihel"] = ByteArray(4096)
        val preload = NextPreload(filmId("Perihel"), resolver, nextCache, client, scope, bytes = 1024)
        waitFor { preload.ready() != null }
        val key = FoyarrPlayer.cacheKey(preload.ready()!!.stream)
        waitFor { cache.getCachedBytes(key, 0, 4096) >= 1024 }
        preload.cancel()
        // Removed at once, or as soon as the writer lets go of the file.
        waitFor { cache.keys.none { it == key } }
        assertTrue(cache.keys.none { it == key })
    }

    @Test
    fun `a transcoded stream is not fetched ahead, so the server does not transcode for nothing`() {
        val preload = NextPreload(filmId("Nordlicht"), resolver, nextCache, client, scope)
        waitFor { preload.ready() != null }
        assertTrue(preload.ready()!!.stream.hls)
        Thread.sleep(300)
        assertTrue(cache.keys.isEmpty())
        assertTrue(proxy.jellyfin.streamRequests.none { it.contains("m3u8") })
    }

    @Test
    fun `an expired proxy session while fetching ahead gives nothing, the episode then starts normally`() {
        proxy.mode = FakeProxy.Mode.CLOUDFLARE_ACCESS
        val preload = NextPreload(filmId("Perihel"), resolver, nextCache, client, scope)
        Thread.sleep(500)
        assertNull(preload.ready())
        assertNull(preload.handOver())
    }
}
