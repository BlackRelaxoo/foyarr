package io.github.blackrelaxoo.foyarr.core.network

import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLogTest {
    @After
    fun tearDown() = AppLog.clear()

    @Test
    fun `registered secrets, emails and auth values are redacted`() {
        AppLog.registerSecret("jellyfin.example.com")
        AppLog.registerSecret("K7M4QX")
        AppLog.i("test", "Probing https://jellyfin.example.com/System/Info/Public for person@example.com with code K7M4QX")
        AppLog.i("test", "Authorization: MediaBrowser Client=\"Foyarr\", Token=\"abcdef123456\"")
        AppLog.i("test", "Cookie: CF_Authorization=eyJhbGciOi; other=1")
        AppLog.i("test", "url?api_key=secretvalue&x=1")
        val log = AppLog.export()
        listOf("jellyfin.example.com", "person@example.com", "K7M4QX", "abcdef123456", "eyJhbGciOi", "secretvalue").forEach {
            assertFalse("$it leaked", log.contains(it))
        }
        assertTrue(log.contains("<email>"))
    }

    @Test
    fun `every cookie of a header is redacted, not only the first`() {
        listOf(
            "Cookie: first=aaa111; second=bbb222; third=\"ccc 333\"" to "Cookie: <redacted>",
            "sent COOKIE: first=aaa111;second=bbb222" to "sent COOKIE: <redacted>",
            "Set-Cookie: first=aaa111; Path=/; Expires=Wed, 21 Oct 2026 07:28:00 GMT; HttpOnly" to "Set-Cookie: <redacted>",
            "Cookie: first=aaa111; second=bbb222\nHTTP 302" to "Cookie: <redacted>\nHTTP 302",
            "cookie=aaa111&x=1" to "cookie=<redacted>&x=1",
            "The proxy's cookie has expired" to "The proxy's cookie has expired",
        ).forEach { (text, clean) -> assertEquals(clean, AppLog.redact(text)) }
    }

    @Test
    fun `exceptions are described without leaking`() {
        AppLog.registerSecret("secret.example.com")
        AppLog.e("net", "Probe failed", java.net.UnknownHostException("secret.example.com"))
        val entry = AppLog.lastErrors().single()
        assertEquals("Probe failed: UnknownHostException(<redacted>)", entry.message)
    }

    @Test
    fun `addresses of servers are redacted, times and versions are not`() {
        listOf(
            "Failed to connect to nas/192.0.2.7:8096" to "Failed to connect to nas/<ip>:8096",
            "Failed to connect to /[2001:db8::7]:443" to "Failed to connect to /[<ip>]:443",
            "from 2001:db8:0:0:0:0:0:7 (port 50112)" to "from <ip> (port 50112)",
            "fe80::1%wlan0 did not answer" to "<ip> did not answer",
            "loopback ::1" to "loopback <ip>",
            "at 20:15:59, Jellyfin 12.4.0, 5.1 sound, List::size" to "at 20:15:59, Jellyfin 12.4.0, 5.1 sound, List::size",
        ).forEach { (text, clean) -> assertEquals(clean, AppLog.redact(text)) }
    }
}
