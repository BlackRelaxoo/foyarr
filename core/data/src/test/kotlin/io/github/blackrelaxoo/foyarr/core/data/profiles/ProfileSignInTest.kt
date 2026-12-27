package io.github.blackrelaxoo.foyarr.core.data.profiles

import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneScreen
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.LoginBrowser
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInFlow
import io.github.blackrelaxoo.foyarr.core.auth.storage.EncryptedSecretStore
import io.github.blackrelaxoo.foyarr.core.auth.storage.InMemoryBlobStore
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.SdkJellyfinAccounts
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerProbe
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import java.util.concurrent.TimeUnit
import javax.crypto.KeyGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Adding a profile through the phone, against the fake Jellyfin over real sockets: the sign-in flow
 * checks the server, then hands the phone to [ProfileSignIn] (password or Quick Connect).
 */
class ProfileSignInTest {
    private val proxy = FakeProxy()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val session = MutableServerSession()
    private val cookieJar = HostBoundCookieJar(session, InMemoryCookieStorage())
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private lateinit var client: OkHttpClient
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val repo = SecretProfileRepository(EncryptedSecretStore({ key }, InMemoryBlobStore()), hashPin = { PinHasher.hash(it, 10) })
    private lateinit var profileSignIn: ProfileSignIn
    private lateinit var flow: SignInFlow

    @Before
    fun setUp() {
        client = FoyarrHttpClient.create(session, cookieJar, identity, ProxySessionMonitor(), "Foyarr/test")
            .newBuilder()
            .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager)
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        val apis = JellyfinApiFactory(client, identity)
        profileSignIn = ProfileSignIn(scope, repo, quickConnectPollMs = 50)
        val noBrowser = { error("no proxy, no browser") as LoginBrowser }
        flow = SignInFlow(
            scope, session, cookieJar, ServerProbe(client), noBrowser,
            knownAddress = ServerAddress.of(proxy.appUrl),
            onServerReady = { address, info -> profileSignIn.start(SdkJellyfinAccounts(apis, address), info.name) },
            afterProxy = profileSignIn,
        )
        flow.start()
    }

    @After
    fun tearDown() {
        scope.cancel()
        proxy.close()
    }

    private fun awaitScreen(predicate: (PhoneScreen) -> Boolean): PhoneScreen {
        val end = System.currentTimeMillis() + 10_000
        var last: PhoneScreen? = null
        while (System.currentTimeMillis() < end) {
            last = flow.screen()
            if (predicate(last)) return last
            Thread.sleep(20)
        }
        fail("Phone never showed the expected screen; last: $last, profile: ${profileSignIn.state.value}, TV: ${flow.state.value}\n${AppLog.export()}")
        error("unreachable")
    }

    private fun meWorks(token: String): Boolean {
        session.set(ServerSession(ServerAddress.of(proxy.appUrl), token))
        return client.newCall(okhttp3.Request.Builder().url(proxy.appUrl.resolve("/Users/Me")!!).build()).execute().use { it.code == 200 }
    }

    @Test
    fun `password sign-in - wrong password, then right, profile saved with its own token`() {
        val login = awaitScreen { it is PhoneScreen.JellyfinLogin } as PhoneScreen.JellyfinLogin
        assertEquals("Fake Jellyfin", login.serverName)
        assertTrue(login.quickConnect)

        flow.onAction(PhoneAction.JellyfinLogin("alex", "wrong"))
        assertEquals("jellyfin_login", (awaitScreen { it is PhoneScreen.JellyfinLogin && it.error != null } as PhoneScreen.JellyfinLogin).error)
        assertTrue(repo.profiles.value.isEmpty())

        flow.onAction(PhoneAction.JellyfinLogin("alex", "secret"))
        awaitScreen { it is PhoneScreen.Done }
        val profile = (profileSignIn.state.value as ProfileSignIn.State.Done).profile
        assertEquals("alex", profile.name)
        assertEquals(proxy.jellyfin.user("alex").id, profile.id)
        assertEquals(proxy.jellyfin.serverId, profile.serverId)
        assertTrue(profile.imageTag != null)
        assertTrue(meWorks(repo.token(profile.id)!!))
        // The password went to Jellyfin only: it is in no stored value and not in the log.
        assertFalse(AppLog.export().contains("secret"))
    }

    @Test
    fun `remote - user and password typed on the TV, the error shows there too`() {
        // The proxy is passed already (adding a second profile): only the Jellyfin sign-in is left.
        awaitScreen { it is PhoneScreen.JellyfinLogin }
        assertEquals(ProfileSignIn.State.WaitingForPhone(error = null, quickConnect = true), profileSignIn.state.value)

        profileSignIn.signIn("alex", "wrong")
        awaitScreen { it is PhoneScreen.JellyfinLogin && it.error != null }
        assertEquals(ProfileSignIn.State.WaitingForPhone(error = "jellyfin_login", quickConnect = true), profileSignIn.state.value)

        profileSignIn.signIn("alex", "secret")
        awaitScreen { it is PhoneScreen.Done }
        assertEquals("alex", (profileSignIn.state.value as ProfileSignIn.State.Done).profile.name)
    }

    @Test
    fun `remote - quick connect started on the TV`() {
        awaitScreen { it is PhoneScreen.JellyfinLogin }
        profileSignIn.startQuickConnect()
        val qc = awaitScreen { it is PhoneScreen.QuickConnect } as PhoneScreen.QuickConnect
        proxy.jellyfin.approveQuickConnect(qc.code, "demo")
        awaitScreen { it is PhoneScreen.Done }
        assertEquals("demo", repo.profiles.value.single().name)
    }

    @Test
    fun `quick connect - code on the phone, approved elsewhere, profile saved`() {
        awaitScreen { it is PhoneScreen.JellyfinLogin }
        flow.onAction(PhoneAction.StartQuickConnect)
        val qc = awaitScreen { it is PhoneScreen.QuickConnect } as PhoneScreen.QuickConnect
        assertEquals(ProfileSignIn.State.QuickConnect(qc.code), profileSignIn.state.value)
        Thread.sleep(200)
        assertTrue(profileSignIn.state.value is ProfileSignIn.State.QuickConnect)

        proxy.jellyfin.approveQuickConnect(qc.code, "demo")
        awaitScreen { it is PhoneScreen.Done }
        val profile = repo.profiles.value.single()
        assertEquals("demo", profile.name)
        assertTrue(meWorks(repo.token(profile.id)!!))
    }

    @Test
    fun `two profiles have separate tokens, and removing one signs it out on the server`() {
        awaitScreen { it is PhoneScreen.JellyfinLogin }
        flow.onAction(PhoneAction.JellyfinLogin("alex", "secret"))
        awaitScreen { it is PhoneScreen.Done }
        val first = repo.token(proxy.jellyfin.user("alex").id)!!

        // Second profile: a new sign-in screen.
        val second = ProfileSignIn(scope, repo)
        second.start(SdkJellyfinAccounts(JellyfinApiFactory(client, identity), ServerAddress.of(proxy.appUrl)), null)
        val end = System.currentTimeMillis() + 5_000
        while (second.screen() !is PhoneScreen.JellyfinLogin && System.currentTimeMillis() < end) Thread.sleep(20)
        second.onAction(PhoneAction.JellyfinLogin("demo", ""))
        while (second.state.value !is ProfileSignIn.State.Done && System.currentTimeMillis() < end + 5_000) Thread.sleep(20)
        val other = repo.token(proxy.jellyfin.user("demo").id)!!
        assertEquals(2, repo.profiles.value.size)
        assertTrue(first != other)

        runBlocking { SdkJellyfinAccounts(JellyfinApiFactory(client, identity), ServerAddress.of(proxy.appUrl)).signOut(first) }
        assertFalse(proxy.jellyfin.isTokenValid(first))
        assertTrue(proxy.jellyfin.isTokenValid(other))
    }
}
