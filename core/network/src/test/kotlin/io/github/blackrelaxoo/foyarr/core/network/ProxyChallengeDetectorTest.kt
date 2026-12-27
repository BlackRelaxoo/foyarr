package io.github.blackrelaxoo.foyarr.core.network

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyChallengeDetectorTest {

    private fun response(code: Int, url: String = "https://example.com/System/Info/Public", vararg headers: Pair<String, String>) =
        Response.Builder()
            .request(Request.Builder().url(url).build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("")
            .apply { headers.forEach { (name, value) -> addHeader(name, value) } }
            .build()

    @Test
    fun `jellyfin json is no challenge`() {
        assertNull(ProxyChallengeDetector.detect(response(200, headers = arrayOf("Content-Type" to "application/json"))))
        assertNull(ProxyChallengeDetector.detect(response(401, headers = arrayOf("Content-Type" to "application/json"))))
        assertNull(ProxyChallengeDetector.detect(response(206, headers = arrayOf("Content-Type" to "video/mp4"))))
    }

    @Test
    fun `redirect to cloudflareaccess com is cloudflare access`() {
        val location = "https://team.cloudflareaccess.com/cdn-cgi/access/login/example.com?redirect_url=%2F"
        val challenge = ProxyChallengeDetector.detect(response(302, headers = arrayOf("Location" to location)))
        assertEquals(ProxyChallenge.CloudflareAccess(location.toHttpUrl()), challenge)
    }

    @Test
    fun `same host redirect to the access login path is cloudflare access`() {
        val challenge = ProxyChallengeDetector.detect(response(302, headers = arrayOf("Location" to "/cdn-cgi/access/login")))
        assertTrue(challenge is ProxyChallenge.CloudflareAccess)
    }

    @Test
    fun `redirect to another host is another proxy`() {
        val challenge = ProxyChallengeDetector.detect(response(302, headers = arrayOf("Location" to "https://auth.example.com/auth/resource/1")))
        assertEquals(ProxyChallenge.OtherProxy("https://auth.example.com/auth/resource/1".toHttpUrl(), ProxyChallenge.OtherProxy.Kind.REDIRECT), challenge)
    }

    @Test
    fun `same host redirect is no challenge`() {
        assertNull(ProxyChallengeDetector.detect(response(301, headers = arrayOf("Location" to "/jf/System/Info/Public"))))
    }

    @Test
    fun `html where json is expected is a login page`() {
        val challenge = ProxyChallengeDetector.detect(response(200, headers = arrayOf("Content-Type" to "text/html; charset=utf-8")))
        assertTrue(challenge is ProxyChallenge.OtherProxy && challenge.kind == ProxyChallenge.OtherProxy.Kind.LOGIN_PAGE)
    }

    @Test
    fun `an error page of the web server in front is no login page`() {
        listOf(500, 502, 503, 504, 522, 530).forEach { code ->
            assertNull(ProxyChallengeDetector.detect(response(code, headers = arrayOf("Content-Type" to "text/html", "Server" to "cloudflare"))))
        }
    }

    @Test
    fun `html from the jellyfin web client is no challenge`() {
        assertNull(ProxyChallengeDetector.detect(response(200, url = "https://example.com/web/index.html", headers = arrayOf("Content-Type" to "text/html"))))
    }

    @Test
    fun `basic auth is recognised`() {
        val challenge = ProxyChallengeDetector.detect(response(401, headers = arrayOf("WWW-Authenticate" to "Basic realm=\"x\"")))
        assertTrue(challenge is ProxyChallenge.OtherProxy && challenge.kind == ProxyChallenge.OtherProxy.Kind.BASIC_AUTH)
    }
}
