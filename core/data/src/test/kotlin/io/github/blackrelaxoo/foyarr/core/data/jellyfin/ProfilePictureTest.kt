package io.github.blackrelaxoo.foyarr.core.data.jellyfin

import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Storing a profile picture in Jellyfin, through every proxy. The fake answers as Jellyfin 12.4 did. */
class ProfilePictureTest {
    private val proxy = FakeProxy()
    private val user = proxy.jellyfin.user("demo")
    private val session = ServerSession(ServerAddress.of(proxy.appUrl))
    private val identity = ClientIdentity("Foyarr", "0.6.0-test", "Test TV", "device-1")
    private val cookies = HostBoundCookieJar({ session }, InMemoryCookieStorage())
    private val client = FoyarrHttpClient.create({ session }, cookies, identity, ProxySessionMonitor(), "Foyarr/test").newBuilder()
        .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager)
        .proxy(Proxy.NO_PROXY)
        .build()
    private val accounts = SdkJellyfinAccounts(JellyfinApiFactory(client, identity), ServerAddress.of(proxy.appUrl))
    private val png = ByteArray(5_000) { (it * 7).toByte() }

    @After fun close() = proxy.close()

    @Test
    fun `stored under a new tag each time`() = runBlocking {
        val token = proxy.jellyfin.issueToken("demo")
        assertEquals(AccountResult.Success("tag1"), accounts.setPicture(user.id, token, png))
        assertEquals(AccountResult.Success("tag2"), accounts.setPicture(user.id, token, png))
        assertArrayEquals(png, proxy.jellyfin.userPictures.getValue(user.id).second)
    }

    @Test
    fun `behind each proxy - refused without a session, stored with one`() = runBlocking {
        val token = proxy.jellyfin.issueToken("demo")
        for (mode in listOf(FakeProxy.Mode.CLOUDFLARE_ACCESS, FakeProxy.Mode.PANGOLIN, FakeProxy.Mode.NETBIRD)) {
            proxy.mode = mode
            proxy.jellyfin.userPictures.clear()
            assertEquals("$mode", AccountResult.ProxyExpired, accounts.setPicture(user.id, token, png))
            cookies.importFromWebView(proxy.appUrl, "${proxy.sessionCookie}=${proxy.createSession()}")
            assertTrue("$mode", accounts.setPicture(user.id, token, png) is AccountResult.Success)
            assertArrayEquals(png, proxy.jellyfin.userPictures.getValue(user.id).second)
            proxy.expireSessions()
        }
    }

    @Test
    fun `not allowed, signed out and away are told apart`() = runBlocking {
        val token = proxy.jellyfin.issueToken("demo")
        assertEquals(AccountResult.WrongCredentials, accounts.setPicture(user.id, "gone", png))
        proxy.jellyfin.users.replaceAll { it.copy(ownSettings = false) }
        assertEquals(AccountResult.NotAllowed, accounts.setPicture(user.id, token, png))
        proxy.jellyfin.unreachable = true
        assertTrue(accounts.setPicture(user.id, token, png) is AccountResult.Failed)
    }
}
