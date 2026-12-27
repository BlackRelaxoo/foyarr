package io.github.blackrelaxoo.foyarr.core.player

import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The device profile against a real Jellyfin: the public demo server. Needs the network, so it
 * only runs with `FOYARR_DEMO=1` (not in CI). Prints which delivery the server picks per film.
 */
class DemoServerTest {
    /** Forces a transcode on the server, to see a real transcoding URL. */
    private val noH264 = TestCaps.hd.copy(videoDecoders = TestCaps.hd.videoDecoders.filter { it.codec != "h264" })

    @Test
    fun `the demo server accepts the device profile and offers a stream`() = runBlocking {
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
            val films = SdkLibraryRepository(apis, address, user.id, user.token).homeRow(RowSpec.RecentFilms, 0).orEmpty().take(3)
            assumeTrue("the demo server has no films right now", films.isNotEmpty())
            val playback = JellyfinPlayback(apis, address, user.id, user.token)
            for ((name, caps) in listOf("4K HDR TV" to TestCaps.tv4k, "old 1080p box" to TestCaps.oldBox, "no H.264 decoder" to noH264)) {
                for (film in films) {
                    val stream = playback.open(film.id, 0, DeviceProfiles.build(caps))
                    println("$name / ${film.name}: ${stream.info}")
                    assertTrue(stream.url.queryParameterNames.none { it.equals("api_key", true) })
                }
            }
        } finally {
            accounts.signOut(user.token)
        }
    }
}
