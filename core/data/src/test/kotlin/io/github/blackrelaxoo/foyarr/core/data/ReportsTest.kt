package io.github.blackrelaxoo.foyarr.core.data

import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.ClientLogUploader
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.io.File
import java.io.IOException
import java.net.Proxy
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Milestone 3, phase E: documents for the own server (capabilities, crashes), behind a proxy. */
class ReportsTest {
    private val proxy = FakeProxy().apply { mode = FakeProxy.Mode.CLOUDFLARE_ACCESS }
    private val address = ServerAddress.of(proxy.appUrl)
    private val token = proxy.jellyfin.issueToken("alex")
    private val session = MutableServerSession(ServerSession(address))
    private val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    private val cookieJar = HostBoundCookieJar(session, InMemoryCookieStorage())
    private val client = FoyarrHttpClient.create(session, cookieJar, identity, ProxySessionMonitor(), "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    private val uploader = ClientLogUploader(client, identity)
    private val dir: File = Files.createTempDirectory("crashes").toFile()

    @After
    fun tearDown() {
        proxy.close()
        dir.deleteRecursively()
        AppLog.clear()
    }

    private fun signedInAtProxy() = cookieJar.importFromWebView(proxy.appUrl, "${FakeProxy.SESSION_COOKIE}=${proxy.createSession()}")

    @Test
    fun `a document reaches the own server through the proxy, signed in as the profile`() = runBlocking {
        signedInAtProxy()
        val result = uploader.upload(address, token, "Foyarr playback capabilities\nh264 1920x1080")
        assertTrue(result is ClientLogUploader.Result.Sent)
        assertEquals("upload_Foyarr_test_1.log", (result as ClientLogUploader.Result.Sent).fileName)
        assertEquals("Foyarr playback capabilities\nh264 1920x1080", proxy.jellyfin.documents.single())
    }

    @Test
    fun `a server that takes no documents says so, an expired proxy session fails`() = runBlocking {
        signedInAtProxy()
        proxy.jellyfin.allowClientLogs = false
        assertEquals(ClientLogUploader.Result.NotAllowed, uploader.upload(address, token, "x"))
        val noSession = ClientLogUploader(
            FoyarrHttpClient.create(session, HostBoundCookieJar(session, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
                .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build(),
            identity,
        )
        assertEquals(ClientLogUploader.Result.Failed, noSession.upload(address, token, "x"))
        assertTrue(proxy.jellyfin.documents.isEmpty())
    }

    @Test
    fun `a crash is written without addresses, tokens or emails`() {
        AppLog.registerSecret("jellyfin.example.com")
        AppLog.i("Test", "Opened the home screen")
        val reports = CrashReports(dir, about = { "App: Foyarr test" }, clock = { 1_000 })
        val error = IOException(
            "Failed https://jellyfin.example.com/Items?api_key=abc123 for sam@example.com at 192.168.1.20",
            IllegalStateException("Token=\"secret-token-value\""),
        )
        reports.record("main", error)
        val text = reports.pending().single().readText()
        assertTrue(text.startsWith("Foyarr crash report\nApp: Foyarr test"))
        assertTrue(text.contains("java.io.IOException"))
        listOf("jellyfin.example.com", "abc123", "sam@example.com", "192.168.1.20", "secret-token-value").forEach {
            assertFalse("$it must not be in the report", text.contains(it))
        }
        assertTrue(text.contains(CrashReports.LOG_MARK))
        assertTrue(text.contains("Opened the home screen"))
    }

    @Test
    fun `Android gets the crash to print without addresses, with the same stack traces`() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        try {
            var printed: Throwable? = null
            Thread.setDefaultUncaughtExceptionHandler { _, error -> printed = error }
            CrashReports(dir, about = { "" }).install()
            val cause = java.net.ConnectException("Failed to connect to /192.0.2.7:8096")
            val error = IllegalStateException("No answer from https://jellyfin.example.com/Items", cause)
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), error)
            val text = printed!!.stackTraceToString()
            assertFalse(text.contains("example.com") || text.contains("192.0.2.7"))
            assertTrue(text.startsWith("java.lang.IllegalStateException: No answer from <address>"))
            assertTrue(text.contains("Caused by: java.net.ConnectException"))
            assertEquals(error.stackTrace.toList(), printed!!.stackTrace.toList())
            assertEquals(1, CrashReports(dir, about = { "" }).pending().size)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
    }

    @Test
    fun `sending - only when switched on, without the log if asked, kept when it fails`() = runBlocking {
        var now = 1L
        val reports = CrashReports(dir, about = { "App: Foyarr test" }, clock = { now++ })
        AppLog.i("Test", "a log line")
        reports.record("main", RuntimeException("one"))
        reports.record("main", RuntimeException("two"))

        val sent = mutableListOf<String>()
        assertEquals(0, reports.sendPending(enabled = true, withLog = false) { false })
        assertEquals(2, reports.pending().size)

        assertEquals(2, reports.sendPending(enabled = true, withLog = false) { sent += it; true })
        assertTrue(sent[0].contains("one") && sent[1].contains("two"))
        assertFalse(sent[0].contains("a log line"))
        assertTrue(reports.pending().isEmpty())

        reports.record("main", RuntimeException("three"))
        assertEquals(0, reports.sendPending(enabled = false, withLog = true) { error("must not send") })
        assertTrue("switched off: deleted unread", reports.pending().isEmpty())
    }

    @Test
    fun `only the newest five are kept`() {
        var now = 1L
        val reports = CrashReports(dir, about = { "" }, clock = { now++ })
        repeat(8) { reports.record("main", RuntimeException("crash $it")) }
        assertEquals((4L..8L).map { "crash-$it.txt" }, reports.pending().map { it.name })
    }
}
