package io.github.blackrelaxoo.foyarr.core.auth.proxylogin

import io.github.blackrelaxoo.foyarr.core.auth.pairing.Button
import io.github.blackrelaxoo.foyarr.core.auth.pairing.Field
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallenge.NetBird.Method

/**
 * NetBird's reverse proxy. Its own page (password, PIN, a button for single sign-on) stands on the
 * server's address and is drawn by JavaScript; with single sign-on the pages of an identity provider
 * follow: NetBird's built-in one, Authentik, Keycloak, Zitadel, Microsoft and others.
 *
 * One instance serves one sign-in: it remembers what it already chose by itself.
 */
class NetBirdLogin(private val methods: Set<Method> = emptySet()) : ProxyLogin {
    override val kind = ProxyLogin.Kind.NETBIRD
    override val signsInOnServer = true
    private val generic = GenericProxyLogin()
    private val chosen = mutableMapOf<String, Int>()
    private var pinTooShort = false

    override fun ownsServerPage(page: PageSnapshot) = page.netbird

    override fun refusal(page: PageSnapshot): UnsupportedReason? = when {
        !page.netbird || page.busy -> null
        page.title.startsWith("Access Denied") -> if (page.text.contains("pending approval")) UnsupportedReason.NETBIRD_PENDING else UnsupportedReason.NETBIRD_DENIED
        page.title.startsWith("Service Not Found") -> UnsupportedReason.NETBIRD_NOT_FOUND
        // Drawn completely, and nothing to answer: only a header opens this server.
        page.title.startsWith("Authentication Required") && page.headings.isNotEmpty() &&
            page.fields.isEmpty() && singleSignOn(page) == null && tab(page, PIN_TAB) == null -> UnsupportedReason.NETBIRD_HEADER
        else -> null
    }

    override fun interpret(page: PageSnapshot): LoginStep {
        refusal(page)?.let { return LoginStep.Unsupported(it) }
        return if (page.netbird) ownPage(page) else provider(page)
    }

    private fun ownPage(page: PageSnapshot): LoginStep {
        if (page.busy) return LoginStep.Wait
        val error = if (pinTooShort) "netbird_pin_length" else page.errors.firstOrNull()?.let(::errorCode)
        pinTooShort = false
        val sso = singleSignOn(page)
        val pin = pinFields(page)
        val password = page.fields.firstOrNull { it.isPassword }
        return when {
            password != null -> LoginStep.Ask(
                purpose = "netbird_password",
                title = null,
                fields = listOf(LoginPages.field(password, "password")),
                buttons = listOfNotNull(SUBMIT, tab(page, PIN_TAB)?.let { Button(it.ref, "netbird_use_pin") }, sso?.let { Button(it.ref, "netbird_use_sso") }),
                error = error,
            )
            pin.isNotEmpty() -> LoginStep.Ask(
                purpose = "netbird_pin",
                title = null,
                fields = listOf(Field(id = pin.first().ref, kind = "code", label = null, autocomplete = "off", length = pin.size)),
                buttons = listOfNotNull(SUBMIT, tab(page, PASSWORD_TAB)?.let { Button(it.ref, "netbird_use_password") }, sso?.let { Button(it.ref, "netbird_use_sso") }),
                error = error,
            )
            sso != null -> choose(page, listOf(sso), error)
            // Still being drawn.
            else -> LoginStep.Wait
        }
    }

    /** A page of the identity provider. */
    private fun provider(page: PageSnapshot): LoginStep {
        if (page.showOnTv) return LoginStep.Show
        if (page.fields.isEmpty()) {
            val offers = page.buttons.filter { WITH.containsMatchIn(it.label) }
            val usable = offers.filterNot { REFUSED.containsMatchIn(it.label) }
            if (usable.size == 1) return choose(page, usable, page.errors.firstOrNull())
        }
        return when (val step = generic.interpret(page)) {
            is LoginStep.Unsupported -> LoginStep.Unsupported(UnsupportedReason.NETBIRD_GOOGLE)
            else -> step
        }
    }

    /** Presses the only button there is. If that did not lead anywhere before, the person decides. */
    private fun choose(page: PageSnapshot, buttons: List<PageButton>, error: String?): LoginStep {
        val only = buttons.single()
        val times = chosen.merge(only.label, 1, Int::plus) ?: 1
        if (times <= 2) return LoginStep.Auto(FillPlan(click = only.ref))
        return LoginStep.Ask("choose", page.headings.firstOrNull(), emptyList(), listOf(Button(only.ref, only.label)), error)
    }

    override fun plan(page: PageSnapshot, answer: PhoneAction.SubmitForm): FillPlan? {
        if (!page.netbird) return LoginPages.genericPlan(page, answer)
        page.buttons.firstOrNull { it.ref == answer.button }?.let { return FillPlan(click = it.ref) }
        val (ref, value) = answer.values.entries.singleOrNull() ?: return null
        val pin = pinFields(page)
        if (pin.firstOrNull()?.ref == ref) {
            val digits = value.filter(Char::isDigit)
            if (digits.length != pin.size) {
                pinTooShort = true
                return null
            }
            // The page sends the PIN by itself with the last digit.
            return FillPlan(pin.zip(digits.toList()) { field, digit -> FillValue(field.ref, digit.toString()) })
        }
        if (page.fields.none { it.ref == ref && it.isPassword } || value.isEmpty()) return null
        // Its button cannot be pressed before something is typed, so it is not in the snapshot.
        return FillPlan(listOf(FillValue(ref, value)), submitFormOf = ref)
    }

    override fun stepTwoHint(page: PageSnapshot?): StepTwoHint = when {
        page != null && !page.netbird -> generic.stepTwoHint(page)
        page != null && pinFields(page).isNotEmpty() -> StepTwoHint.PIN
        page?.fields.orEmpty().any { it.isPassword } -> StepTwoHint.PASSWORD
        Method.PASSWORD in methods -> StepTwoHint.PASSWORD
        Method.PIN in methods -> StepTwoHint.PIN
        else -> StepTwoHint.GENERIC
    }

    private fun pinFields(page: PageSnapshot) = page.fields.filter { it.maxLength == 1 && it.inputMode == "numeric" }

    private fun singleSignOn(page: PageSnapshot) = page.buttons.firstOrNull { SSO.containsMatchIn(it.label) }

    private fun tab(page: PageSnapshot, label: Regex) = page.buttons.firstOrNull { label.matches(it.label) }

    /** NetBird's page speaks English only; the phone words these in its own language. */
    private fun errorCode(text: String): String = when {
        text.startsWith("Too many") -> "netbird_wait:" + (NUMBER.find(text)?.value ?: "")
        text.startsWith("Authentication failed") -> "netbird_wrong"
        else -> text
    }

    private companion object {
        val SUBMIT = Button("submit", "netbird_sign_in", primary = true)
        val SSO = Regex("""\bSSO\b""")
        val PIN_TAB = Regex("PIN")
        val PASSWORD_TAB = Regex("Password")
        val NUMBER = Regex("""\d+""")

        /** "Continue with Email", "Sign in with Microsoft": the providers a sign-in page offers. */
        val WITH = Regex("""^(continue|sign in|log in|login|weiter|anmelden)\s+(with|mit)\b""", RegexOption.IGNORE_CASE)
        val REFUSED = Regex("google|passkey|security key|sicherheitsschl", RegexOption.IGNORE_CASE)
    }
}
