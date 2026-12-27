package io.github.blackrelaxoo.foyarr.core.auth.proxylogin

import io.github.blackrelaxoo.foyarr.core.auth.pairing.Button
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction

/**
 * Any other proxy (Pangolin, Authelia-like pages): forwards the visible fields with their own
 * labels to the phone, one page at a time, and clicks the form's submit button.
 */
class GenericProxyLogin : ProxyLogin {
    override val kind = ProxyLogin.Kind.GENERIC

    override fun interpret(page: PageSnapshot): LoginStep {
        if (page.url.contains("accounts.google.com")) return LoginStep.Unsupported(UnsupportedReason.GOOGLE)
        val error = page.errors.joinToString(" ").ifBlank { null }
        if (page.fields.isNotEmpty()) {
            val form = page.fields.first().form
            val fields = page.fields.filter { it.form == form }
            val submit = LoginPages.submitFor(page, fields)
            return LoginStep.Ask(
                purpose = null,
                title = page.headings.firstOrNull() ?: page.title.ifBlank { null },
                fields = fields.map { LoginPages.field(it) },
                buttons = listOfNotNull(submit?.let { Button(it.ref, it.label, primary = true) }),
                error = error,
            )
        }
        val choices = page.buttons.filterNot { GOOGLE.containsMatchIn(it.label) || PASSKEY.containsMatchIn(it.label) }
        return when {
            choices.isNotEmpty() -> LoginStep.Ask(
                purpose = "choose",
                title = page.headings.firstOrNull(),
                fields = emptyList(),
                buttons = choices.take(MAX_CHOICES).map { Button(it.ref, it.label) },
                error = error,
            )
            page.passkey -> LoginStep.Unsupported(UnsupportedReason.PASSKEY)
            page.google -> LoginStep.Unsupported(UnsupportedReason.GOOGLE)
            else -> LoginStep.Unreadable
        }
    }

    override fun plan(page: PageSnapshot, answer: PhoneAction.SubmitForm): FillPlan? = LoginPages.genericPlan(page, answer)

    override fun stepTwoHint(page: PageSnapshot?): StepTwoHint {
        val fields = page?.fields.orEmpty()
        return when {
            fields.any { it.isPassword } -> StepTwoHint.CREDENTIALS
            fields.any { it.isOneTimeCode } -> StepTwoHint.CODE
            else -> StepTwoHint.GENERIC
        }
    }

    private companion object {
        const val MAX_CHOICES = 6
        val GOOGLE = Regex("google", RegexOption.IGNORE_CASE)
        val PASSKEY = Regex("passkey|security key|sicherheitsschl", RegexOption.IGNORE_CASE)
    }
}
