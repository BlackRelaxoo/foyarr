package io.github.blackrelaxoo.foyarr.core.auth.proxylogin

import io.github.blackrelaxoo.foyarr.core.auth.pairing.Button
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction

/**
 * Cloudflare Access with the "one-time PIN" method: an email address, then the code from the
 * email. If the team offers several methods, the email code is chosen automatically. Google
 * sign-in refuses WebViews and is reported instead of failing silently.
 */
class CloudflareAccessLogin : ProxyLogin {
    override val kind = ProxyLogin.Kind.CLOUDFLARE_ACCESS
    private val generic = GenericProxyLogin()

    override fun interpret(page: PageSnapshot): LoginStep {
        if (isGooglePage(page.url)) return LoginStep.Unsupported(UnsupportedReason.GOOGLE)
        val error = page.errors.joinToString(" ").ifBlank { null }
        val email = page.fields.firstOrNull { it.isEmail }
        val code = page.fields.firstOrNull { it.isOneTimeCode && !it.isEmail }
        when {
            code != null -> return ask("email_code", code, "code", page, error)
            email != null -> return ask("email", email, "email", page, error)
        }
        if (page.fields.isEmpty()) {
            page.buttons.firstOrNull { OTP_METHOD.containsMatchIn(it.label) }?.let { return LoginStep.Auto(FillPlan(click = it.ref)) }
            if (page.passkey) return LoginStep.Unsupported(UnsupportedReason.PASSKEY)
            if (page.google) return LoginStep.Unsupported(UnsupportedReason.GOOGLE)
        }
        return generic.interpret(page)
    }

    private fun ask(purpose: String, field: PageField, kind: String, page: PageSnapshot, error: String?): LoginStep.Ask {
        val submit = LoginPages.submitFor(page, listOf(field))
        return LoginStep.Ask(
            purpose = purpose,
            title = page.headings.firstOrNull(),
            fields = listOf(LoginPages.field(field, kind)),
            buttons = listOfNotNull(
                submit?.let { Button(it.ref, it.label, primary = true) },
                // "Send the code again", offered on the phone when the page has it.
                page.buttons.firstOrNull { it != submit && RESEND.containsMatchIn(it.label) }?.takeIf { purpose == "email_code" }?.let { Button(it.ref, it.label) },
            ),
            error = error,
        )
    }

    override fun plan(page: PageSnapshot, answer: PhoneAction.SubmitForm): FillPlan? = LoginPages.genericPlan(page, answer)

    override fun stepTwoHint(page: PageSnapshot?) = StepTwoHint.EMAIL_AND_CODE

    private fun isGooglePage(url: String) = url.contains("accounts.google.com")

    private companion object {
        val RESEND = Regex("""resend|send (it |the code )?again|new code|erneut|noch einmal|neuen code""", RegexOption.IGNORE_CASE)
        val OTP_METHOD = Regex("""one-time|\bpin\b|e-?mail|\bcode\b|einmal""", RegexOption.IGNORE_CASE)
    }
}
