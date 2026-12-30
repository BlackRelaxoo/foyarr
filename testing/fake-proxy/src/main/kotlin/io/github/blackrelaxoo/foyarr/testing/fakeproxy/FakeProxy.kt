package io.github.blackrelaxoo.foyarr.testing.fakeproxy

import java.net.InetAddress
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * A Jellyfin server behind a fake authenticating proxy, on two HTTPS hosts:
 * - the app host `localhost`, where Jellyfin lives behind the proxy,
 * - the login host `127.0.0.1`, which plays the proxy's own sign-in domain.
 *
 * The pages imitate how the proxies behave (redirects, forms, session cookies). The markup is
 * written for these tests and is not copied from the real products.
 */
class FakeProxy(
    var mode: Mode = Mode.NONE,
    val jellyfin: FakeJellyfin = FakeJellyfin(),
    bindAddress: InetAddress = InetAddress.getByName("127.0.0.1"),
) : AutoCloseable {

    enum class Mode {
        NONE,

        /** Email, then a code sent by email; session cookie set on the app host. */
        CLOUDFLARE_ACCESS,

        /** Email and password, then a TOTP-style code; Pangolin-like redirect to its own host. */
        PANGOLIN,

        /** Only redirects to another host; no usable login. */
        REDIRECT_ONLY,

        /** An HTML login page on the app host itself. */
        HTML_LOGIN,

        /** HTTP basic auth. */
        BASIC_AUTH,

        /** NetBird's reverse proxy, set up through [FakeProxy.netBird]. */
        NETBIRD,
    }

    /** What answers behind the proxy. */
    var upstream: (RecordedRequest) -> MockResponse = jellyfin::handle

    /** Cloudflare Access login methods offered: "otp" (email code) and/or "google". */
    var cloudflareProviders: List<String> = listOf("otp")

    /** Headers that let an app in without a sign-in, as a service token of Cloudflare Access or Pangolin does. */
    var serviceHeaders: Map<String, String> = emptyMap()

    /** Makes the login page a passkey-only page. */
    var passkeyOnly = false

    val app = MockWebServer()
    val login = MockWebServer()
    val appRequests = CopyOnWriteArrayList<RecordedRequest>()
    val loginRequests = CopyOnWriteArrayList<RecordedRequest>()

    /** Email -> last code sent "by email". */
    val sentCodes = ConcurrentHashMap<String, String>()
    private val sessions = ConcurrentHashMap.newKeySet<String>()
    private val pendingTokens = ConcurrentHashMap<String, String>() // one-time token -> session

    val pangolinPassword = "correct horse"

    /** How NetBird behaves in [Mode.NETBIRD]. */
    val netBird = FakeNetBird({ appUrl }, { loginUrl })

    init {
        listOf(app, login).forEach { it.useHttps(TestTls.server.sslSocketFactory()) }
        app.dispatcher = dispatcher(appRequests, ::handleApp)
        login.dispatcher = dispatcher(loginRequests, ::handleLogin)
        app.start(bindAddress, 0)
        login.start(bindAddress, 0)
    }

    /** The Jellyfin server address as a person would type it. */
    val appUrl: HttpUrl get() = app.url("/").newBuilder().host("localhost").build()
    val loginUrl: HttpUrl get() = login.url("/").newBuilder().host("127.0.0.1").build()

    /** Ends every proxy session, as when Cloudflare Access sessions expire. */
    fun expireSessions() {
        sessions.clear()
        netBird.expireSessions()
    }

    fun hasSessions() = sessions.isNotEmpty() || netBird.hasSessions()

    override fun close() {
        app.close()
        login.close()
    }

    private fun dispatcher(log: MutableList<RecordedRequest>, handler: (RecordedRequest) -> MockResponse) = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            log += request
            return try {
                handler(request)
            } catch (e: Exception) {
                MockResponse.Builder().code(500).body(e.toString()).build()
            }
        }
    }

    // --- App host ------------------------------------------------------------------------------

    private fun handleApp(request: RecordedRequest): MockResponse {
        appOverride?.invoke(request)?.let { return it }
        if (mode == Mode.NETBIRD) return netBird.handleApp(request, upstream)
        val path = request.url.encodedPath
        if (path == CF_CALLBACK || path == PANGOLIN_CALLBACK) {
            val session = request.url.queryParameter("token")?.let(pendingTokens::remove) ?: return html(400, "<p>Invalid token</p>")
            val redirect = request.url.queryParameter("redirect") ?: "/"
            return MockResponse.Builder().code(302)
                .addHeader("Set-Cookie", "$SESSION_COOKIE=$session; Path=/; Secure; HttpOnly; SameSite=Lax")
                .addHeader("Location", redirect)
                .build()
        }
        if (mode == Mode.NONE || hasValidSession(request)) return upstream(request)
        val back = request.url.encodedPath + (request.url.encodedQuery?.let { "?$it" } ?: "")
        return when (mode) {
            Mode.CLOUDFLARE_ACCESS -> redirect(loginUrl.resolve("/cdn-cgi/access/login/localhost?redirect_url=${encode(back)}")!!)
            Mode.PANGOLIN -> redirect(loginUrl.resolve("/auth/resource/1?redirect=${encode(back)}")!!)
            Mode.REDIRECT_ONLY -> redirect("https://auth.example.com/login".toHttpUrl())
            Mode.HTML_LOGIN -> html(200, "<form><label>User <input name=user></label></form>")
            Mode.BASIC_AUTH -> MockResponse.Builder().code(401).addHeader("WWW-Authenticate", "Basic realm=\"proxy\"").build()
            Mode.NONE, Mode.NETBIRD -> error("unreachable")
        }
    }

    private fun hasValidSession(request: RecordedRequest): Boolean {
        if (serviceHeaders.isNotEmpty() && serviceHeaders.all { (name, value) -> request.headers[name] == value }) return true
        val cookies = request.headers["Cookie"].orEmpty()
        return Regex("""$SESSION_COOKIE=([^;\s]+)""").find(cookies)?.groupValues?.get(1)?.let(sessions::contains) ?: false
    }

    // --- Login host ----------------------------------------------------------------------------

    private fun handleLogin(request: RecordedRequest): MockResponse {
        if (mode == Mode.NETBIRD) return netBird.handleLogin(request)
        val url = request.url
        val form = if (request.method == "POST") parseForm(request.body?.utf8().orEmpty()) else emptyMap()
        val redirectTo = form["redirect"] ?: url.queryParameter("redirect_url") ?: url.queryParameter("redirect") ?: "/"
        return when {
            passkeyOnly -> html(200, passkeyPage())
            url.encodedPath.startsWith("/cdn-cgi/access/login") && request.method == "GET" -> when {
                cloudflareProviders == listOf("google") -> html(200, providerPage(redirectTo, otp = false))
                cloudflareProviders.size > 1 && url.queryParameter("method") == null -> html(200, providerPage(redirectTo, otp = true))
                else -> html(200, emailPage(redirectTo, null))
            }
            url.encodedPath == "/cdn-cgi/access/email" -> {
                val email = form["email"].orEmpty()
                if (!email.contains('@')) return html(200, emailPage(redirectTo, "Enter a valid email address."))
                sentCodes[email] = (100000..999999).random().toString()
                html(200, codePage(redirectTo, email, null))
            }
            url.encodedPath == "/cdn-cgi/access/code" -> {
                val email = form["email"].orEmpty()
                if (form["code"]?.trim() != sentCodes[email]) return html(200, codePage(redirectTo, email, "That code is not valid. Check the email and try again."))
                sentCodes.remove(email)
                redirect(appUrl.resolve("$CF_CALLBACK?token=${newPendingToken()}&redirect=${encode(redirectTo)}")!!)
            }
            url.encodedPath.startsWith("/auth/resource/") && request.method == "GET" -> html(200, pangolinPasswordPage(redirectTo, null))
            url.encodedPath == "/auth/password" -> {
                if (form["password"] != pangolinPassword || form["email"].isNullOrBlank()) {
                    return html(200, pangolinPasswordPage(redirectTo, "Incorrect email or password"))
                }
                sentCodes[form["email"]!!] = "424242"
                html(200, pangolinOtpPage(redirectTo, form["email"]!!, null))
            }
            url.encodedPath == "/auth/otp" -> {
                val email = form["email"].orEmpty()
                if (form["otp"] != sentCodes[email]) return html(200, pangolinOtpPage(redirectTo, email, "Invalid code"))
                redirect(appUrl.resolve("$PANGOLIN_CALLBACK?token=${newPendingToken()}&redirect=${encode(redirectTo)}")!!)
            }
            else -> html(404, "<p>Not found</p>")
        }
    }

    /** Starts a proxy session directly, as if the person had signed in; returns the cookie value. */
    fun createSession(): String = if (mode == Mode.NETBIRD) netBird.createSession() else UUID.randomUUID().toString().also { sessions += it }

    /** The cookie [createSession]'s value belongs in. */
    val sessionCookie: String get() = if (mode == Mode.NETBIRD) FakeNetBird.SESSION_COOKIE else SESSION_COOKIE

    /** Extra routes on the app host, checked before the proxy. Return null to continue normally. */
    @Volatile var appOverride: ((RecordedRequest) -> MockResponse?)? = null

    /** A one-time token for the sign-in callback, which then sets the session cookie. */
    fun newCallbackToken(): String = newPendingToken()

    private fun newPendingToken(): String {
        val session = UUID.randomUUID().toString()
        sessions += session
        val token = UUID.randomUUID().toString()
        pendingTokens[token] = session
        return token
    }

    // --- Pages ---------------------------------------------------------------------------------

    private fun page(title: String, body: String) = """
        <!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width">
        <title>$title</title><style>body{font-family:sans-serif;margin:40px}.hidden{display:none}</style></head>
        <body><main>$body</main></body></html>
    """.trimIndent()

    private fun providerPage(redirect: String, otp: Boolean) = page(
        "Sign in",
        """<h1>Sign in to Jellyfin</h1><p>Choose a sign-in method</p>
        <a class="idp" href="/cdn-cgi/access/google">Sign in with Google</a>
        ${if (otp) """<a class="idp" href="/cdn-cgi/access/login/localhost?method=otp&amp;redirect_url=${encode(redirect)}">Get a one-time PIN by email</a>""" else ""}""",
    )

    private fun emailPage(redirect: String, error: String?) = page(
        "Sign in",
        """<h1>Get a login code emailed to you</h1>
        ${error?.let { """<p class="error" role="alert">$it</p>""" } ?: ""}
        <form method="post" action="/cdn-cgi/access/email">
          <input type="hidden" name="redirect" value="${escape(redirect)}">
          <input type="text" name="trap" class="hidden" tabindex="-1">
          <label for="email">Email</label>
          <input id="email" name="email" type="email" autocomplete="email" required>
          <button type="submit">Send me a code</button>
        </form>""",
    )

    private fun codePage(redirect: String, email: String, error: String?) = page(
        "Enter code",
        """<h1>Check your email</h1><p>We sent a code to ${escape(email)}.</p>
        ${error?.let { """<p class="error" role="alert">$it</p>""" } ?: ""}
        <form method="post" action="/cdn-cgi/access/code">
          <input type="hidden" name="redirect" value="${escape(redirect)}">
          <input type="hidden" name="email" value="${escape(email)}">
          <label for="code">Code</label>
          <input id="code" name="code" type="text" inputmode="numeric" autocomplete="one-time-code" maxlength="6" required>
          <button type="submit">Sign in</button>
        </form>
        <form method="post" action="/cdn-cgi/access/email">
          <input type="hidden" name="redirect" value="${escape(redirect)}">
          <input type="hidden" name="email" value="${escape(email)}">
          <button type="submit">Send the code again</button>
        </form>""",
    )

    private fun pangolinPasswordPage(redirect: String, error: String?) = page(
        "Authentication required",
        """<h1>Authentication required</h1>
        ${error?.let { """<div class="error" role="alert">$it</div>""" } ?: ""}
        <form method="post" action="/auth/password">
          <input type="hidden" name="redirect" value="${escape(redirect)}">
          <label>Email <input name="email" type="email" autocomplete="username"></label>
          <label>Password <input name="password" type="password" autocomplete="current-password"></label>
          <button type="submit">Log in</button>
        </form>""",
    )

    private fun pangolinOtpPage(redirect: String, email: String, error: String?) = page(
        "Two-factor authentication",
        """<h1>Two-factor authentication</h1>
        ${error?.let { """<div class="error" role="alert">$it</div>""" } ?: ""}
        <form method="post" action="/auth/otp">
          <input type="hidden" name="redirect" value="${escape(redirect)}">
          <input type="hidden" name="email" value="${escape(email)}">
          <label for="otp">Authenticator code</label>
          <input id="otp" name="otp" autocomplete="one-time-code" inputmode="numeric">
          <button type="submit">Verify</button>
        </form>""",
    )

    private fun passkeyPage() = page(
        "Sign in",
        """<h1>Sign in</h1><button type="button" id="passkey" onclick="navigator.credentials.get({publicKey:{}})">Sign in with a passkey</button>""",
    )

    private fun html(code: Int, body: String) = MockResponse.Builder().code(code)
        .addHeader("Content-Type", "text/html; charset=utf-8")
        .body(if (body.startsWith("<!doctype")) body else page("Proxy", body))
        .build()

    private fun redirect(to: HttpUrl) = MockResponse.Builder().code(302).addHeader("Location", to.toString()).build()

    companion object {
        const val SESSION_COOKIE = "CF_Authorization"
        const val CF_CALLBACK = "/cdn-cgi/access/authorized"
        const val PANGOLIN_CALLBACK = "/__pangolin/exchange"

        fun encode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")
        private fun escape(value: String) = value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")
        private fun parseForm(body: String): Map<String, String> = body.split('&').filter { it.contains('=') }.associate {
            java.net.URLDecoder.decode(it.substringBefore('='), "UTF-8") to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }
    }
}
