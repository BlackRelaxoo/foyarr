package io.github.blackrelaxoo.foyarr.testing.fakeproxy

import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl

/**
 * NetBird's reverse proxy, for [FakeProxy.Mode.NETBIRD]: the service stands on the app host, NetBird's
 * management and the identity provider on the login host. It answers as NetBird's documentation and
 * its open source describe (read on 2026-12-30, v0.84); pages and code are written for these tests,
 * nothing is copied.
 *
 * What matters for an app: the sign-in page stands on the service's own address and is drawn by a
 * script that sends the answer itself; a header is checked on every request, taken away before Jellyfin
 * sees it, and refused in plain text; a session belongs to one address and ends after a day.
 */
class FakeNetBird(private val appUrl: () -> HttpUrl, private val loginUrl: () -> HttpUrl) {
    enum class Method { PASSWORD, PIN, OIDC, HEADER }

    enum class Provider {
        /** NetBird's own, with a choice of connectors. */
        BUILT_IN,

        /** User name and password on one page, then a code. */
        KEYCLOAK,

        /** One question after the other, in a shadow tree. Needs scripts. */
        AUTHENTIK,

        /** The login name, then the password, on two pages. */
        ZITADEL,

        /** The address, the password, a number for the app, "Stay signed in?". Needs scripts. */
        MICROSOFT,
    }

    var methods: Set<Method> = setOf(Method.PASSWORD)
    val password = "open sesame"
    val pin = "135790"

    /** The header NetBird checks, and every value it accepts. */
    var headerName = "X-Foyarr-Token"
    val headerValues: MutableSet<String> = ConcurrentHashMap.newKeySet<String>().apply { add("token-of-the-living-room") }

    var provider = Provider.BUILT_IN

    /** What the built-in provider offers besides the email address. */
    var connectors: List<String> = listOf("Email")

    /** The built-in provider asks to set up an authenticator app, with a QR code. */
    var enrolsAuthenticator = false

    /** NetBird's own reason to keep somebody out who has signed in, as it writes it. */
    @Volatile var denied: String? = null

    /** Only devices inside NetBird may use the service. */
    @Volatile var netBirdOnly = false

    /** A rule for addresses or countries keeps the TV out. */
    @Volatile var forbidden = false

    /** The number on Microsoft's page was entered in the app. */
    @Volatile var approved = false

    val user = "sam"
    val userPassword = "correct horse"
    val code = "424242"

    private val sessions = ConcurrentHashMap.newKeySet<String>()
    private val codes = ConcurrentHashMap<String, String>() // one-time code -> session
    private val waiting = ConcurrentHashMap<String, String>() // state -> path to go back to
    private val signedIn = ConcurrentHashMap.newKeySet<String>() // sessions at the identity provider
    private val failures = AtomicInteger()

    /** Every method besides the header gives a session; all of them end, as after a day. */
    fun expireSessions() = sessions.clear()

    fun hasSessions() = sessions.isNotEmpty()

    fun createSession(): String = UUID.randomUUID().toString().also { sessions += it }

    fun forgetFailures() = failures.set(0)

    // --- The service's address -------------------------------------------------------------------

    fun handleApp(request: RecordedRequest, upstream: (RecordedRequest) -> MockResponse): MockResponse {
        val url = request.url
        if (forbidden) return plain(403, "Forbidden")
        if (netBirdOnly) return errorPage(404, "Service Not Found", "The requested service could not be found.")
        if (url.encodedPath.startsWith(FILES)) return MockResponse.Builder().addHeader("Content-Type", "application/javascript").body("").build()
        url.queryParameter("error")?.let { return errorPage(403, "Access Denied", url.queryParameter("error_description") ?: "An error occurred during authentication") }
        cookie(request, SESSION_COOKIE)?.takeIf { it in sessions }?.let { return upstream(request) }
        if (Method.HEADER in methods) {
            val value = request.headers[headerName]
            if (!value.isNullOrEmpty()) {
                if (value in headerValues) return upstream(request.without(headerName))
                return if (failures.incrementAndGet() > ALLOWED_FAILURES) tooMany() else plain(401, "Unauthorized")
            }
        }
        if (Method.OIDC in methods) {
            url.queryParameter("nb_session_code")?.let { given ->
                val session = codes.remove(given) ?: return@let
                val clean = url.newBuilder().removeAllQueryParameters("nb_session_code").build()
                return withSession(clean.encodedPath + (clean.encodedQuery?.let { "?$it" } ?: ""), session)
            }
        }
        var wrong: String? = null
        if (request.method == "POST") {
            val form = fields(request)
            val scripted = request.headers["Content-Type"].orEmpty().startsWith("multipart/")
            val given = (form["password"]?.takeIf { Method.PASSWORD in methods }?.let { it == password })
                ?: (form["pin"]?.takeIf { Method.PIN in methods }?.let { it == pin })
            if (given != null) {
                if (failures.get() >= ALLOWED_FAILURES) return tooMany()
                if (given) return withSession(url.encodedPath, createSession())
                failures.incrementAndGet()
                // The page's script writes this line. A browser without scripts (JsoupBrowser) gets it from here.
                if (!scripted) wrong = "Authentication failed. Please try again."
            }
        }
        if (methods == setOf(Method.OIDC)) return redirect(authorize(url).toString())
        return page(401, "Authentication Required", signInPage(url, wrong))
    }

    private fun withSession(path: String, session: String) = MockResponse.Builder().code(303)
        .addHeader("Set-Cookie", "$SESSION_COOKIE=$session; Path=/; Max-Age=86400; HttpOnly; Secure; SameSite=Lax")
        .addHeader("Location", path)
        .build()

    private fun authorize(url: HttpUrl): HttpUrl {
        val state = UUID.randomUUID().toString()
        waiting[state] = url.encodedPath
        return loginUrl().newBuilder().encodedPath("/idp/authorize")
            .addQueryParameter("client_id", "netbird")
            .addQueryParameter("redirect_uri", loginUrl().resolve(CALLBACK).toString())
            .addQueryParameter("response_type", "code")
            .addQueryParameter("state", state)
            .build()
    }

    // --- NetBird's management and the identity provider -------------------------------------------

    fun handleLogin(request: RecordedRequest): MockResponse {
        val url = request.url
        val form = if (request.method == "POST") fields(request) else emptyMap()
        val state = form["state"] ?: url.queryParameter("state").orEmpty()
        return when (url.encodedPath) {
            CALLBACK -> {
                val path = waiting.remove(state) ?: return page(400, "Error", "<p>Unknown state</p>")
                val back = appUrl().newBuilder().encodedPath(path)
                denied?.let { back.addQueryParameter("error", "access_denied").addQueryParameter("error_description", it) }
                    ?: back.addQueryParameter("nb_session_code", UUID.randomUUID().toString().also { codes[it] = createSession() })
                redirect(back.build().toString())
            }
            "/idp/authorize" -> if (cookie(request, PROVIDER_COOKIE)?.let(signedIn::contains) == true) finish(state) else start(state)
            "/idp/user" -> user(form, state)
            "/idp/password" -> password(form, state)
            "/idp/code" -> if (form["code"] == code) finish(state) else html(codePage(state, "Invalid code"))
            "/idp/stay" -> finish(state)
            "/idp/approved" -> MockResponse.Builder().addHeader("Content-Type", "application/json").body("$approved").build()
            "/idp/finish" -> finish(state)
            "/idp/microsoft/stay" -> html(document("Stay signed in?", """<h1>Stay signed in?</h1><form method="post" action="/idp/stay">${hidden(state)}<input type="submit" name="stay" value="No"><input type="submit" name="stay" value="Yes"></form>"""))
            "/idp/local" -> html(passwordPage(state, null))
            else -> MockResponse.Builder().code(404).build()
        }
    }

    private fun start(state: String): MockResponse = html(
        when (provider) {
            Provider.BUILT_IN -> document(
                "Sign in - NetBird",
                "<h1>Sign in</h1>" + connectors.joinToString("") {
                    val target = if (it == "Email") "/idp/local?state=$state" else "https://accounts.google.com/o/oauth2/auth"
                    """<a href="$target">Continue with $it</a><br>"""
                },
            )
            Provider.KEYCLOAK -> passwordPage(state, null)
            Provider.AUTHENTIK -> authentikPage(state)
            Provider.ZITADEL -> userPage(state, null)
            Provider.MICROSOFT -> userPage(state, null)
        },
    )

    private fun user(form: Map<String, String>, state: String): MockResponse =
        if (form["login"] == user) html(passwordPage(state, null)) else html(userPage(state, "User could not be found"))

    private fun password(form: Map<String, String>, state: String): MockResponse {
        val right = form["password"] == userPassword && (form["login"] ?: user) == user
        // Authentik's page sends its questions itself and only wants to know.
        if (form["script"] != null) return MockResponse.Builder().code(if (right) 200 else 401).build()
        if (!right) return html(passwordPage(state, "Invalid username or password."))
        return when {
            provider == Provider.KEYCLOAK -> html(codePage(state, null))
            provider == Provider.MICROSOFT -> html(numberPage(state))
            provider == Provider.BUILT_IN && enrolsAuthenticator -> html(codePage(state, null, enrol = true))
            else -> finish(state)
        }
    }

    private fun finish(state: String): MockResponse {
        val session = UUID.randomUUID().toString().also { signedIn += it }
        return MockResponse.Builder().code(303)
            .addHeader("Set-Cookie", "$PROVIDER_COOKIE=$session; Path=/; HttpOnly; Secure; SameSite=Lax")
            .addHeader("Location", loginUrl().resolve("$CALLBACK?code=x&state=$state").toString())
            .build()
    }

    // --- Pages ------------------------------------------------------------------------------------

    private fun userPage(state: String, error: String?) = document(
        "Sign in",
        """<h1>Welcome back</h1><form method="post" action="/idp/user">${hidden(state)}
        <label for="login">Login name</label><input id="login" name="login" type="text" autocomplete="username">
        ${error?.let { """<div class="lgn-error">$it</div>""" } ?: ""}
        <input type="password" name="moved" tabindex="-1" aria-hidden="true">
        <button type="submit">Next</button></form>""",
    )

    private fun passwordPage(state: String, error: String?): String {
        val line = when {
            error == null -> ""
            provider == Provider.KEYCLOAK -> """<span id="input-error" aria-live="polite">$error</span>"""
            provider == Provider.BUILT_IN -> """<div class="nb-error">$error</div>"""
            provider == Provider.MICROSOFT -> """<div id="passwordError" role="alert" aria-live="assertive">$error</div>"""
            else -> """<div class="lgn-error">$error</div>"""
        }
        val askUser = provider == Provider.KEYCLOAK || provider == Provider.BUILT_IN
        return document(
            "Sign in",
            """<h1>Sign in to your account</h1><form method="post" action="/idp/password">${hidden(state)}
            ${if (askUser) """<label for="login">Username or email</label><input id="login" name="login" type="text">""" else ""}
            <label for="password">Password</label><input id="password" name="password" type="password">$line
            <label><input type="checkbox" name="remember"> Remember me</label>
            <input type="submit" value="Sign in"></form>""",
        )
    }

    private fun codePage(state: String, error: String?, enrol: Boolean = false) = document(
        "Two-factor authentication",
        """<h1>Two-factor authentication</h1>
        ${if (enrol) """<img alt="QR code" width="160" height="160" src="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg'/%3E">""" else ""}
        <form method="post" action="/idp/code">${hidden(state)}<label for="code">One-time code</label>
        <input id="code" name="code" autocomplete="one-time-code" inputmode="numeric">${error?.let { """<span id="input-error" aria-live="polite">$it</span>""" } ?: ""}
        <button type="submit">Verify</button></form>""",
    )

    private fun numberPage(state: String) = document(
        "Sign in to your account",
        """<h1>Approve sign in request</h1><p>Open your app, and enter the number shown to sign in.</p>
        <div id="idRichContext_DisplaySign">42</div><a href="/idp/other">I can't use my app right now</a>
        <script>setInterval(function () { fetch('/idp/approved').then(function (r) { return r.text(); }).then(function (t) {
          if (t === 'true') location.href = '/idp/microsoft/stay?state=$state'; }); }, 200);</script>""",
    )

    private fun authentikPage(state: String) = document(
        "authentik",
        """<flow-executor></flow-executor><script>
        customElements.define('flow-executor', class extends HTMLElement {
          connectedCallback() { this.attachShadow({ mode: 'open' }); this.ask(''); }
          ask(error) {
            var that = this, user = this.user;
            this.shadowRoot.innerHTML = '<h1>Welcome to authentik!</h1><form>' +
              (user ? '<label for="p">Password</label><input id="p" type="password" name="password">' : '<label for="u">Email or username</label><input id="u" type="text" name="uidField" autocomplete="username webauthn">') +
              (error ? '<p class="pf-m-error">' + error + '</p>' : '') + '<button type="submit">' + (user ? 'Continue' : 'Log in') + '</button></form>';
            this.shadowRoot.querySelector('form').onsubmit = function (e) {
              e.preventDefault();
              var value = that.shadowRoot.querySelector('input').value;
              if (!user) { that.user = value; return that.ask(''); }
              fetch('/idp/password', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
                body: 'script=1&login=' + encodeURIComponent(user) + '&password=' + encodeURIComponent(value) }).then(function (r) {
                if (r.ok) location.href = '/idp/finish?state=$state'; else that.ask('Invalid password');
              });
            };
          }
        });</script>""",
    )

    /** NetBird's own page: complete without scripts, taken over by one where there are scripts. */
    private fun signInPage(url: HttpUrl, error: String?): String {
        val both = Method.PASSWORD in methods && Method.PIN in methods
        val pinFields = pin.indices.joinToString("") { """<input id="pin-$it" type="text" inputmode="numeric" maxlength="1" value="">""" }
        return """
        <script>window.__DATA__ = {"methods":{${listOfNotNull(
            """"header":""""".takeIf { Method.HEADER in methods },
            """"oidc":"${authorize(url)}"""".takeIf { Method.OIDC in methods },
            """"password":"password"""".takeIf { Method.PASSWORD in methods },
            """"pin":"pin"""".takeIf { Method.PIN in methods },
        ).joinToString(",").replace("&", "\\u0026")}}};</script>
        <div id="root"><h1>Authentication Required</h1><p>The service you are trying to access is protected.</p>
        <div id="error" ${if (error == null) "hidden" else ""} class="text-red-400 bg-red-800/20">${error.orEmpty()}</div>
        ${if (Method.OIDC in methods) """<button type="button" id="sso" data-oidc="${authorize(url).toString().replace("&", "&amp;")}">Sign in with SSO</button>""" else ""}
        ${if (both) """<div role="tablist"><button type="button" role="tab" id="tab-password">Password</button><button type="button" role="tab" id="tab-pin">PIN</button></div>""" else ""}
        ${if (Method.PASSWORD in methods) """<form method="post" id="by-password"><label for="password">Password</label><input id="password" name="password" type="password" placeholder="Enter password"><button type="button" tabindex="-1" aria-label="Toggle password visibility"></button><button type="submit">Sign in</button></form>""" else ""}
        ${if (Method.PIN in methods) """<form method="post" id="by-pin" ${if (both) "hidden" else ""}><label for="pin-0">Enter PIN Code</label>$pinFields<button type="submit">Submit</button></form>""" else ""}
        <a href="https://netbird.io">Powered by</a></div>
        <script>(function () {
          var root = document.getElementById('root'), all = function (s) { return Array.prototype.slice.call(document.querySelectorAll(s)); };
          // The real page is drawn by a script that has to be loaded first.
          root.hidden = true;
          setTimeout(function () { root.hidden = false; document.title = 'Authentication Required - NetBird Service'; }, 300);
          var error = document.getElementById('error'), sso = document.getElementById('sso'), busy = false;
          if (sso) sso.onclick = function () { location.href = sso.getAttribute('data-oidc'); };
          function values(form) { return all('#' + form.id + ' input').map(function (i) { return i.value; }).join(''); }
          function update() { all('form').forEach(function (form) {
            form.querySelector('[type=submit]').disabled = busy || values(form).length < (form.id === 'by-pin' ? 6 : 1);
          }); }
          function lock(on) { busy = on; all('input').forEach(function (i) { i.disabled = on; }); update(); }
          function send(form, name) {
            var body = new FormData(); body.append(name, values(form)); error.hidden = true; lock(true);
            fetch(location.href, { method: 'POST', body: body, redirect: 'manual' }).then(function (r) {
              if (r.type === 'opaqueredirect') { root.innerHTML = '<h1>Authenticated</h1><p>Loading service...</p><svg class="animate-spin"></svg>'; setTimeout(function () { location.reload(); }, 600); return; }
              error.textContent = r.status === 429 ? 'Too many authentication attempts. Try again in ' + r.headers.get('Retry-After') + ' seconds.' : 'Authentication failed. Please try again.';
              error.hidden = false; all('input').forEach(function (i) { i.value = ''; }); lock(false);
            });
          }
          all('form').forEach(function (form) {
            var pin = form.id === 'by-pin';
            form.onsubmit = function (e) { e.preventDefault(); send(form, pin ? 'pin' : 'password'); };
            form.oninput = function () { update(); if (pin && !busy && values(form).length === 6) send(form, 'pin'); };
          });
          ['password', 'pin'].forEach(function (name) {
            var tab = document.getElementById('tab-' + name);
            if (tab) tab.onclick = function () { all('form').forEach(function (f) { f.hidden = f.id !== 'by-' + name; }); };
          });
          update();
        })();</script>"""
    }

    private fun errorPage(status: Int, title: String, message: String) =
        page(status, title, """<div id="root"><div>Error $status</div><h1>$title</h1><p>$message</p><button type="button">Refresh Page</button><button type="button">Documentation</button></div>""")

    private fun page(status: Int, title: String, body: String) = MockResponse.Builder().code(status)
        .addHeader("Content-Type", "text/html")
        .body("""<!doctype html><html lang="en"><head><meta charset="utf-8"><title>$title - NetBird Service</title><script type="module" src="${FILES}assets/index.js"></script></head><body>$body</body></html>""")
        .build()

    private fun document(title: String, body: String) =
        """<!doctype html><html lang="en"><head><meta charset="utf-8"><title>$title</title></head><body><main>$body</main></body></html>"""

    private fun html(body: String) = MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8").body(body).build()

    private fun hidden(state: String) = """<input type="hidden" name="state" value="$state">"""

    private fun plain(status: Int, text: String) = MockResponse.Builder().code(status)
        .addHeader("Content-Type", "text/plain; charset=utf-8").addHeader("X-Content-Type-Options", "nosniff").body(text + "\n").build()

    private fun tooMany() = plain(429, "too many authentication attempts; try again later").newBuilder().addHeader("Retry-After", "30").build()

    private fun redirect(to: String) = MockResponse.Builder().code(302).addHeader("Location", to).build()

    private fun cookie(request: RecordedRequest, name: String): String? =
        Regex("""(?:^|;\s*)$name=([^;\s]+)""").find(request.headers["Cookie"].orEmpty())?.groupValues?.get(1)

    private fun RecordedRequest.without(header: String) = RecordedRequest(
        connectionIndex, exchangeIndex, handshake, handshakeServerNames, method, target, version, url,
        headers.newBuilder().removeAll(header).build(), body, bodySize, chunkSizes, failure,
    )

    private fun fields(request: RecordedRequest): Map<String, String> {
        val body = request.body?.utf8().orEmpty()
        if (request.headers["Content-Type"].orEmpty().startsWith("multipart/")) {
            return Regex("""name="([^"]+)"\r\n(?:[^\r\n]+\r\n)*\r\n(.*?)\r\n--""", RegexOption.DOT_MATCHES_ALL).findAll(body).associate { it.groupValues[1] to it.groupValues[2] }
        }
        return body.split('&').filter { '=' in it }.associate { decode(it.substringBefore('=')) to decode(it.substringAfter('=')) }
    }

    private fun decode(value: String) = URLDecoder.decode(value, "UTF-8")

    companion object {
        const val SESSION_COOKIE = "nb_session"
        const val CALLBACK = "/api/reverse-proxy/callback"
        private const val FILES = "/__netbird__/"
        private const val PROVIDER_COOKIE = "idp_session"
        private const val ALLOWED_FAILURES = 5
    }
}
