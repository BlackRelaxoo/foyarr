package io.github.blackrelaxoo.foyarr.core.auth.proxylogin

import kotlinx.serialization.Serializable

/**
 * What the sign-in page in the WebView shows, read by `login/snapshot.js`. Every element the app
 * may fill or click gets a `ref`, written to the page as `data-foyarr-ref`.
 */
@Serializable
data class PageSnapshot(
    val url: String,
    val title: String = "",
    val headings: List<String> = emptyList(),
    val fields: List<PageField> = emptyList(),
    val buttons: List<PageButton> = emptyList(),
    val errors: List<String> = emptyList(),
    /** The page offers or requires a passkey / security key. */
    val passkey: Boolean = false,
    /** The page offers Google sign-in, which refuses WebViews. */
    val google: Boolean = false,
    /** Id of the loaded document; changes with every page load, even if the page looks the same. */
    val load: String? = null,
    /** One of NetBird's own pages, which stand on the server's address. */
    val netbird: Boolean = false,
    /** NetBird is checking what was typed. */
    val busy: Boolean = false,
    /** What NetBird's page says about why nobody gets in. */
    val text: String = "",
    /** A person has to see this page: a QR code for an authenticator app, or a number to compare. */
    val showOnTv: Boolean = false,
) {
    /** Two snapshots show the same state: used to wait for the page to react. */
    fun sameStateAs(other: PageSnapshot?): Boolean =
        other != null && load == other.load && url == other.url && fields.map { it.name to it.type } == other.fields.map { it.name to it.type } &&
            errors == other.errors && busy == other.busy && buttons.map { it.label } == other.buttons.map { it.label }
}

@Serializable
data class PageField(
    val ref: String,
    val type: String,
    val name: String? = null,
    val id: String? = null,
    val label: String? = null,
    val placeholder: String? = null,
    val autocomplete: String? = null,
    val inputMode: String? = null,
    val maxLength: Int? = null,
    val form: Int? = null,
) {
    private val hints get() = listOfNotNull(name, id, autocomplete, label, placeholder).joinToString(" ").lowercase()

    val isEmail: Boolean get() = type == "email" || autocomplete?.contains("email") == true || Regex("""\be-?mail\b""").containsMatchIn(hints)
    val isPassword: Boolean get() = type == "password"
    val isOneTimeCode: Boolean
        get() = autocomplete?.contains("one-time-code") == true ||
            Regex("""\b(otp|code|pin|token|totp|2fa|mfa)\b""").containsMatchIn(hints) ||
            (inputMode == "numeric" && (maxLength ?: 99) in 4..10)
}

@Serializable
data class PageButton(
    val ref: String,
    val label: String,
    /** submit, button or link */
    val kind: String,
    val href: String? = null,
    val form: Int? = null,
)
