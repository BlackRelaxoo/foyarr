package io.github.blackrelaxoo.foyarr.core.auth.invite

import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.LocalDate

/**
 * An invitation to a server (IDEAS I1): only what the guest would type anyway, never a token,
 * cookie, password or service token. Carried in the `#` part of the invitation page's address,
 * which browsers never send to the page's host, so the host of the page does not learn it.
 */
data class Invitation(
    val address: ServerAddress,
    /** Jellyfin's server name, shown to the guest. */
    val serverName: String? = null,
    /** The proxy in front of the server, as a hint for the guest's sign-in: [ProxyHint]. */
    val proxy: ProxyHint = ProxyHint.NONE,
    /** The last day the invitation can be used, or null for no end. */
    val expires: LocalDate? = null,
) {
    fun expired(today: LocalDate): Boolean = expires != null && today.isAfter(expires)

    override fun toString(): String = "Invitation(proxy=$proxy, expires=$expires)"
}

/** What the guest's TV will meet in front of Jellyfin. */
enum class ProxyHint(val code: String) {
    NONE("none"),
    CLOUDFLARE_ACCESS("cf"),
    NETBIRD("nb"),
    OTHER("other"),
    ;

    companion object {
        fun of(code: String?) = entries.firstOrNull { it.code == code } ?: NONE
    }
}

/**
 * The invitation link: `{page}#v=1&s={address}&n={name}&p={proxy}&e={yyyy-mm-dd}`. The TV accepts
 * the whole link, the part after `#`, or (no invitation at all) a plain address.
 */
object InvitationLink {
    private const val VERSION = "1"

    fun create(page: String, invitation: Invitation): String = buildString {
        append(page.substringBefore('#'))
        append("#v=").append(VERSION)
        append("&s=").append(encode(invitation.address.toString().trimEnd('/')))
        invitation.serverName?.takeIf { it.isNotBlank() }?.let { append("&n=").append(encode(it)) }
        if (invitation.proxy != ProxyHint.NONE) append("&p=").append(invitation.proxy.code)
        invitation.expires?.let { append("&e=").append(it) }
    }

    /** The invitation in [text] (a link or its `#` part), or null if [text] is not one. */
    fun parse(text: String): Invitation? {
        val trimmed = text.trim()
        val fragment = when {
            trimmed.contains('#') -> trimmed.substringAfter('#')
            trimmed.startsWith("v=") -> trimmed
            else -> return null
        }
        val values = fragment.split('&').mapNotNull { part ->
            val index = part.indexOf('=')
            if (index <= 0) null else part.substring(0, index) to decode(part.substring(index + 1))
        }.toMap()
        if (values["v"] != VERSION) return null
        val address = values["s"]?.let(ServerAddress::parse) ?: return null
        val expires = values["e"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return Invitation(address, values["n"]?.takeIf { it.isNotBlank() }, ProxyHint.of(values["p"]), expires)
    }

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
    private fun decode(value: String) = runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrDefault(value)
}
