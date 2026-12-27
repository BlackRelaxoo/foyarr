package io.github.blackrelaxoo.foyarr.core.auth.proxylogin

import kotlinx.coroutines.delay

/**
 * A [LoginBrowser] on top of a real browser engine that can run JavaScript in the page: the
 * Android WebView in the app, Chromium in tests. Reading and filling pages is done by the shared
 * [LoginScripts]; subclasses only load pages and run scripts.
 */
abstract class ScriptedLoginBrowser(private val scripts: LoginScripts) : LoginBrowser {

    /** Runs [script] in the current page and returns its result as text, or null. */
    protected abstract suspend fun evaluate(script: String): String?

    /** True while a page is loading. */
    protected abstract suspend fun isLoading(): Boolean

    /**
     * Waits for a page that differs from [previous] and has stayed the same for one poll
     * (pages built by JavaScript fill in over a few hundred milliseconds). A page with nothing
     * to fill or click may still be rendering, so it is returned only after [EMPTY_PAGE_MS]
     * (for example the server's own JSON once the sign-in is done).
     */
    override suspend fun awaitPage(previous: PageSnapshot?, timeoutMs: Long): PageSnapshot? {
        val deadline = System.currentTimeMillis() + timeoutMs
        var last: PageSnapshot? = null
        var emptySince = 0L
        while (true) {
            val page = if (isLoading()) null else scripts.parseSnapshot(evaluate(scripts.snapshot()))
            if (page != null) {
                val now = System.currentTimeMillis()
                val settled = page.sameStateAs(last)
                val actionable = page.fields.isNotEmpty() || page.buttons.isNotEmpty()
                if (actionable || !settled) emptySince = now
                last = page
                val ready = actionable || now - emptySince >= EMPTY_PAGE_MS
                if (settled && ready && !page.sameStateAs(previous)) return page
            }
            if (System.currentTimeMillis() >= deadline) return last ?: previous
            delay(POLL_MS)
        }
    }

    override suspend fun apply(plan: FillPlan): Boolean = evaluate(scripts.fill(plan)) != "missing"

    override suspend fun typeText(text: String) {
        evaluate(scripts.keyboard("type", text))
    }

    override suspend fun nextField() {
        evaluate(scripts.keyboard("next"))
    }

    override suspend fun submit() {
        evaluate(scripts.keyboard("submit"))
    }

    private companion object {
        const val POLL_MS = 250L
        const val EMPTY_PAGE_MS = 1_500L
    }
}
