package io.github.blackrelaxoo.foyarr.core.auth

import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.FillPlan
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.LoginBrowser
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.PageButton
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.PageField
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.PageSnapshot
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * A tiny browser for JVM tests: real HTTP (OkHttp with its own cookies, redirects followed),
 * HTML parsed with jsoup, forms submitted like a browser does. Reads pages with the same rules
 * as `login/snapshot.js` (visible inputs and buttons, labels, errors). The real script runs in
 * Chromium (Playwright tests) and in the Android WebView (emulator test).
 */
class JsoupBrowser : LoginBrowser {
    private val cookies = mutableMapOf<String, MutableList<Cookie>>()
    private val client = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager)
        .cookieJar(object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                synchronized(this@JsoupBrowser) {
                    val list = this@JsoupBrowser.cookies.getOrPut(url.host) { mutableListOf() }
                    cookies.forEach { c -> list.removeAll { it.name == c.name }; list += c }
                }
            }
            override fun loadForRequest(url: HttpUrl) = synchronized(this@JsoupBrowser) { cookies[url.host].orEmpty().filter { it.matches(url) } }
        })
        .build()

    private var url: HttpUrl? = null
    private var document: Document? = null
    private var version = 0
    private var snapshotVersion = -1
    private val values = mutableMapOf<String, String>()
    private var focused: String? = null
    val visited = mutableListOf<HttpUrl>()

    override suspend fun load(url: HttpUrl) {
        navigate(Request.Builder().url(url).build())
    }

    override fun currentUrl(): HttpUrl? = url

    override suspend fun awaitPage(previous: PageSnapshot?, timeoutMs: Long): PageSnapshot? {
        val doc = document ?: return null
        if (snapshotVersion != version) refs.clear()
        snapshotVersion = version
        return snapshot(doc)
    }

    override suspend fun apply(plan: FillPlan): Boolean {
        plan.values.forEach { values[it.ref] = it.value }
        val target = plan.click?.let(refs::get)
        when {
            // What NetBird's page does with its own script: the button for single sign-on, and the last digit of the PIN.
            target != null && target.hasAttr("data-oidc") -> navigate(Request.Builder().url(target.attr("data-oidc")).build())
            target == null && plan.submitFormOf == null && plan.values.size == 6 -> submit(refs[plan.values.first().ref]?.closest("form") ?: return false, null)
            target != null && target.tagName() == "a" -> navigate(Request.Builder().url(url!!.resolve(target.attr("href"))!!).build())
            target != null -> submit(target.closest("form") ?: return false, target)
            plan.submitFormOf != null -> submit(refs[plan.submitFormOf]?.closest("form") ?: return false, null)
        }
        return true
    }

    /** Remote-keyboard commands work on the live page, like keyboard.js does. */
    private fun ensureFresh() {
        val doc = document ?: return
        if (snapshotVersion != version) {
            refs.clear()
            snapshotVersion = version
            snapshot(doc)
        }
    }

    override suspend fun typeText(text: String) {
        ensureFresh()
        val ref = focused ?: fieldRefs().firstOrNull() ?: return
        focused = ref
        values[ref] = values[ref].orEmpty() + text
    }

    override suspend fun nextField() {
        ensureFresh()
        val list = fieldRefs()
        focused = list.getOrNull((list.indexOf(focused) + 1) % list.size.coerceAtLeast(1))
    }

    override suspend fun submit() {
        ensureFresh()
        val ref = focused ?: fieldRefs().firstOrNull() ?: return
        submit(refs[ref]?.closest("form") ?: return, null)
    }

    override fun cookieHeader(url: HttpUrl): String? = synchronized(this) {
        cookies[url.host]?.filter { it.matches(url) }?.joinToString("; ") { "${it.name}=${it.value}" }?.ifEmpty { null }
    }

    override fun clearCookies() = synchronized(this) { cookies.clear() }

    // --- Internals -------------------------------------------------------------------------------

    private val refs = mutableMapOf<String, Element>()

    private fun fieldRefs() = refs.filterValues { it.tagName() == "input" || it.tagName() == "textarea" }.keys.toList()

    private suspend fun submit(form: Element, button: Element?) {
        val body = FormBody.Builder()
        form.select("input, textarea").forEach { input ->
            // Six fields without a name are one PIN.
            if (input.id().startsWith("pin-")) return@forEach
            val name = input.attr("name").ifEmpty { return@forEach }
            val ref = refs.entries.firstOrNull { it.value == input }?.key
            body.add(name, ref?.let(values::get) ?: input.attr("value"))
        }
        form.select("input[id^=pin-]").takeIf { it.isNotEmpty() }?.let { digits ->
            body.add("pin", digits.joinToString("") { digit -> refs.entries.firstOrNull { it.value == digit }?.key?.let(values::get).orEmpty() })
        }
        if (button != null && button.attr("name").isNotEmpty()) body.add(button.attr("name"), button.attr("value"))
        val action = url!!.resolve(form.attr("action").ifEmpty { url!!.encodedPath })!!
        val request = if (form.attr("method").equals("post", true)) Request.Builder().url(action).post(body.build()) else Request.Builder().url(action)
        navigate(request.build())
    }

    private suspend fun navigate(request: Request): Unit = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            url = response.request.url
            visited += response.request.url
            val type = response.header("Content-Type").orEmpty()
            document = if (type.contains("html")) Jsoup.parse(response.body.string(), response.request.url.toString()) else Jsoup.parse("")
            values.clear()
            focused = null
            version++
        }
    }

    private fun visible(element: Element): Boolean = element.parents().plus(element).none {
        it.hasAttr("hidden") || it.attr("aria-hidden") == "true" || it.hasClass("hidden") || it.attr("style").contains("display:none")
    }

    private fun snapshot(doc: Document): PageSnapshot {
        fun ref(element: Element): String = refs.entries.firstOrNull { it.value == element }?.key ?: "f${refs.size + 1}".also { refs[it] = element }
        val forms = doc.select("form")
        fun formIndex(element: Element) = element.closest("form")?.let { forms.indexOf(it) }?.takeIf { it >= 0 }
        val fields = doc.select("input, textarea").filter { el ->
            val type = el.attr("type").lowercase()
            type in setOf("", "text", "email", "password", "tel", "number", "search", "url") && visible(el) && el.attr("tabindex") != "-1"
        }.map { el ->
            val label = doc.select("label[for=${el.id()}]").firstOrNull()?.text()?.takeIf { el.id().isNotEmpty() }
                ?: el.closest("label")?.ownText()?.trim()?.ifEmpty { null }
            PageField(
                ref = ref(el),
                type = el.attr("type").ifEmpty { "text" }.lowercase(),
                name = el.attr("name").ifEmpty { null },
                id = el.id().ifEmpty { null },
                label = label ?: el.attr("aria-label").ifEmpty { null },
                placeholder = el.attr("placeholder").ifEmpty { null },
                autocomplete = el.attr("autocomplete").ifEmpty { null },
                inputMode = el.attr("inputmode").ifEmpty { null },
                maxLength = el.attr("maxlength").toIntOrNull(),
                form = formIndex(el),
            )
        }
        val buttons = doc.select("button, input[type=submit], a[href]").filter(::visible).mapNotNull { el ->
            val label = (if (el.tagName() == "input") el.attr("value") else el.text()).trim().ifEmpty { return@mapNotNull null }
            val kind = when {
                el.tagName() == "a" -> "link"
                el.attr("type").ifEmpty { "submit" } == "submit" && formIndex(el) != null -> "submit"
                else -> "button"
            }
            PageButton(ref(el), label, kind, href = if (el.tagName() == "a") el.absUrl("href") else null, form = formIndex(el))
        }
        val netbird = doc.select("script[src^=/__netbird__/]").isNotEmpty()
        val clickText = buttons.joinToString(" ") { it.label + " " + it.href.orEmpty() }
        return PageSnapshot(
            url = url.toString(),
            title = doc.title(),
            headings = doc.select("h1, h2").map { it.text() }.take(3),
            fields = fields,
            buttons = buttons,
            errors = doc.select("[role=alert], .error, .nb-error, #input-error, .lgn-error" + if (netbird) ", [class*=text-red]" else "").map { it.text() }.filter { it.isNotBlank() }.distinct().take(3),
            passkey = Regex("passkey|security key", RegexOption.IGNORE_CASE).containsMatchIn(clickText),
            google = Regex("google", RegexOption.IGNORE_CASE).containsMatchIn(clickText),
            // The real script knows a reloaded page; here every page has its number.
            load = if (netbird) version.toString() else null,
            netbird = netbird,
            text = if (netbird) doc.body().text() else "",
            showOnTv = doc.select("img[alt=QR code]").any(::visible),
        )
    }
}
