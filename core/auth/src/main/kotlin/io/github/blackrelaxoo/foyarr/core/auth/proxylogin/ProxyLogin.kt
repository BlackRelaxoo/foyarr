package io.github.blackrelaxoo.foyarr.core.auth.proxylogin

import io.github.blackrelaxoo.foyarr.core.auth.pairing.Button
import io.github.blackrelaxoo.foyarr.core.auth.pairing.Field
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallenge
import kotlinx.serialization.Serializable

/**
 * Knowledge about one kind of proxy sign-in page. All proxy-specific rules live behind this
 * interface, so a fix after a real-world test touches one implementation only:
 * [CloudflareAccessLogin] and [GenericProxyLogin] (Pangolin and others).
 */
interface ProxyLogin {
    val kind: Kind

    /** What to do with the page the WebView shows now. */
    fun interpret(page: PageSnapshot): LoginStep

    /** How to put the phone's answer into the page. Null if the form no longer matches. */
    fun plan(page: PageSnapshot, answer: PhoneAction.SubmitForm): FillPlan?

    /** Wording for step 2 on the TV, which depends on what the proxy asks for. */
    fun stepTwoHint(page: PageSnapshot?): StepTwoHint

    enum class Kind { CLOUDFLARE_ACCESS, GENERIC }

    companion object {
        fun forChallenge(challenge: ProxyChallenge): ProxyLogin = when (challenge) {
            is ProxyChallenge.CloudflareAccess -> CloudflareAccessLogin()
            is ProxyChallenge.OtherProxy -> GenericProxyLogin()
        }
    }
}

/** Step 2 on the setup screen, so it matches what the person will type. */
enum class StepTwoHint { EMAIL_AND_CODE, CREDENTIALS, CODE, GENERIC }

sealed interface LoginStep {
    /** Ask the phone to fill these fields. */
    data class Ask(
        val purpose: String?,
        val title: String?,
        val fields: List<Field>,
        val buttons: List<Button>,
        val error: String?,
    ) : LoginStep

    /** Something to do without asking, for example choosing "email code" among sign-in methods. */
    data class Auto(val plan: FillPlan) : LoginStep

    /** A method that cannot work in a WebView, with the reason for the person. */
    data class Unsupported(val reason: UnsupportedReason) : LoginStep

    /** The page cannot be read: show it on the TV and use the phone as a keyboard. */
    data object Unreadable : LoginStep
}

enum class UnsupportedReason(val code: String) { GOOGLE("google"), PASSKEY("passkey"), BASIC_AUTH("basic_auth") }

/** Values to put into the page, then what to click. Interpreted by `login/fill.js`. */
@Serializable
data class FillPlan(
    val values: List<FillValue> = emptyList(),
    /** Button or link to click afterwards. */
    val click: String? = null,
    /** Without [click]: submit the form that contains this field. */
    val submitFormOf: String? = null,
)

@Serializable
data class FillValue(val ref: String, val value: String)

/** Shared helpers for both implementations. */
internal object LoginPages {
    fun field(field: PageField, kind: String = fieldKind(field)): Field =
        Field(id = field.ref, kind = kind, label = label(field), autocomplete = field.autocomplete, length = field.maxLength?.takeIf { it in 1..64 })

    fun fieldKind(field: PageField): String = when {
        field.isPassword -> "password"
        field.isEmail -> "email"
        field.isOneTimeCode -> "code"
        field.type == "number" || field.type == "tel" -> "number"
        else -> "text"
    }

    fun label(field: PageField): String? = (field.label ?: field.placeholder ?: field.name)?.trim()?.takeIf { it.isNotEmpty() }

    /** The submit control that belongs with [fields]: same form, else the first submit button. */
    fun submitFor(page: PageSnapshot, fields: List<PageField>): PageButton? {
        val form = fields.firstOrNull()?.form
        return page.buttons.firstOrNull { it.kind == "submit" && form != null && it.form == form }
            ?: page.buttons.firstOrNull { it.kind == "submit" }
            ?: page.buttons.firstOrNull { it.kind == "button" && form != null && it.form == form }
    }

    fun genericPlan(page: PageSnapshot, answer: PhoneAction.SubmitForm): FillPlan? {
        val values = answer.values.mapNotNull { (ref, value) -> page.fields.firstOrNull { it.ref == ref }?.let { FillValue(ref, value) } }
        if (values.size != answer.values.size) return null
        val clicked = answer.button?.let { ref -> page.buttons.firstOrNull { it.ref == ref } }
        val fields = page.fields.filter { field -> values.any { it.ref == field.ref } }
        val submit = clicked ?: submitFor(page, fields)
        return FillPlan(values, click = submit?.ref, submitFormOf = if (submit == null) values.firstOrNull()?.ref else null)
    }
}
