package io.github.blackrelaxoo.foyarr.core.data.jellyfin

import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.library.SdkLibraryRepository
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
import okhttp3.Call
import okhttp3.EventListener
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import javax.net.SocketFactory
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Robolectric and the JVM let a screen's main thread use the network; Android does not
 * (NetworkOnMainThreadException). Here every socket refuses to be read or written from a stand-in
 * main thread, every answer's body must be read elsewhere, and the library is called from that
 * thread, like a ViewModel does.
 */
class OffMainThreadTest {
    @Volatile private var mainThread: Thread? = null
    private val main = Executors.newSingleThreadExecutor { Thread(it, "fake-main").also { thread -> mainThread = thread } }
    private val mainDispatcher = main.asCoroutineDispatcher()
    private val violations = CopyOnWriteArrayList<String>()

    private fun onMain() = Thread.currentThread() === mainThread

    private fun check(what: String) {
        if (!onMain()) return
        violations += what
        throw IllegalStateException("network on the main thread: $what")
    }

    private inner class GuardedSocket : Socket() {
        override fun getInputStream(): InputStream = object : FilterInputStream(super.getInputStream()) {
            override fun read(): Int = check("read").let { super.read() }
            override fun read(b: ByteArray, off: Int, len: Int): Int = check("read").let { super.read(b, off, len) }
        }

        override fun getOutputStream(): OutputStream = object : FilterOutputStream(super.getOutputStream()) {
            override fun write(b: Int) = check("write").let { super.write(b) }
            override fun write(b: ByteArray, off: Int, len: Int) = check("write").let { out.write(b, off, len) }
        }
    }

    private val guarded = object : SocketFactory() {
        override fun createSocket(): Socket = GuardedSocket()
        override fun createSocket(host: String?, port: Int): Socket = unsupported()
        override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket = unsupported()
        override fun createSocket(host: InetAddress?, port: Int): Socket = unsupported()
        override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket = unsupported()
        private fun unsupported(): Nothing = throw UnsupportedOperationException()
    }

    // Small answers arrive with the headers, so the socket alone would not notice a body read on
    // the main thread; finishing the body is reported on the thread that read it.
    private val listener = object : EventListener() {
        override fun responseBodyEnd(call: Call, byteCount: Long) {
            if (onMain()) violations += "body ${call.request().url.encodedPath}"
        }
    }

    private val proxy = FakeProxy()
    private val address = ServerAddress.of(proxy.appUrl)
    private val session = MutableServerSession(ServerSession(address))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val client = FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder()
        .socketFactory(guarded)
        .eventListener(listener)
        .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager)
        .proxy(Proxy.NO_PROXY)
        .build()
    private val apis = JellyfinApiFactory(client, identity)

    @After
    fun tearDown() {
        proxy.close()
        main.shutdownNow()
    }

    @Test
    fun `home rows and sign-in called from the main thread never touch the network there`() = runBlocking {
        val library = SdkLibraryRepository(apis, address, proxy.jellyfin.user("alex").id, proxy.jellyfin.issueToken("alex"))
        withContext(mainDispatcher) {
            assertNotNull(library.homeRow(RowSpec.RecentFilms, 0))
            assertNotNull(library.homeSignals())
            assertNotNull(library.lastWatched() ?: Unit)
            assertEquals(AccountResult.Success::class, SdkJellyfinAccounts(apis, address).signIn("alex", "secret")::class)
        }
        assertEquals(emptyList<String>(), violations.distinct())
    }

    /** The same against a real Jellyfin, the public demo server; only with `FOYARR_DEMO=1`. */
    @Test
    fun `the demo server's home rows load from the main thread`() = runBlocking {
        assumeTrue("set FOYARR_DEMO=1 to run against demo.jellyfin.org", System.getenv("FOYARR_DEMO") == "1")
        val demo = ServerAddress.parse("https://demo.jellyfin.org/stable")!!
        val demoSession = MutableServerSession(ServerSession(demo))
        val demoClient = FoyarrHttpClient.create(demoSession, HostBoundCookieJar(demoSession, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
            .newBuilder().socketFactory(guarded).eventListener(listener).build()
        val demoApis = JellyfinApiFactory(demoClient, identity)
        val accounts = SdkJellyfinAccounts(demoApis, demo)
        withContext(mainDispatcher) {
            val user = (accounts.signIn("demo", "") as AccountResult.Success).value
            try {
                val library = SdkLibraryRepository(demoApis, demo, user.id, user.token)
                for (spec in RowSpec.fixed) assertNotNull(spec.key, library.homeRow(spec, 1))
                assertNotNull(library.homeSignals())
            } finally {
                accounts.signOut(user.token)
            }
        }
        assertEquals(emptyList<String>(), violations.distinct())
    }

    @Test
    fun `the guard catches network on the main thread`() {
        // Proves the guard works: a plain call on the stand-in main thread is refused.
        val failure = main.submit<Throwable?> {
            runCatching { client.newCall(okhttp3.Request.Builder().url(address.resolve("System/Info/Public")).build()).execute().close() }.exceptionOrNull()
        }.get()
        assertNotNull(failure)
    }
}
