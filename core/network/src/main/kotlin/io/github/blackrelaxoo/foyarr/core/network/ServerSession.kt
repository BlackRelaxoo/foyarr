package io.github.blackrelaxoo.foyarr.core.network

/** A header the person configured for one server, for example a proxy service token. */
data class CustomHeader(val name: String, val value: String) {
    /** Whether this can go into a request; anything else would stop every request to the server. */
    val sendable: Boolean get() = name.isNotEmpty() && name.all(::inName) && value.all(::inValue)

    /** Without what copy and paste brings along, such as line breaks and invisible characters. */
    fun cleaned() = CustomHeader(name.filter(::inName), value.filter(::inValue).trim())

    private fun inName(char: Char) = char in '!'..'~' && char !in "()<>@,;:\\\"/[]?={}"
    private fun inValue(char: Char) = char in ' '..'~'

    override fun toString(): String = "CustomHeader($name=<redacted>)"
}

/** Who this app is, for the Jellyfin `Authorization: MediaBrowser ...` header. */
data class ClientIdentity(
    val clientName: String,
    val clientVersion: String,
    val deviceName: String,
    val deviceId: String,
)

/**
 * The server the app currently talks to. Everything sensitive (cookies, the Jellyfin token, custom
 * headers) is only ever sent to [address]'s exact host.
 */
data class ServerSession(
    val address: ServerAddress,
    val accessToken: String? = null,
    val customHeaders: List<CustomHeader> = emptyList(),
) {
    override fun toString(): String =
        "ServerSession(token=${if (accessToken == null) "none" else "<redacted>"}, headers=${customHeaders.size})"
}

/** Supplies the current session to the network layer. Implemented by the data layer. */
fun interface ServerSessionSource {
    fun current(): ServerSession?

    /**
     * The session for a request to [host]: the current one, or the proxy session of another saved
     * server (its custom headers and cookies, never a Jellyfin token). Null for any other host.
     */
    fun forHost(host: String): ServerSession? = current()?.takeIf { it.address.host.equals(host, ignoreCase = true) }

    /** Every session the app knows, for removing their headers from requests to other hosts. */
    fun all(): List<ServerSession> = listOfNotNull(current())
}

/** Formats the Jellyfin authorization header. Jellyfin 12 rejects tokens in URLs by default. */
object JellyfinAuthorization {
    const val HEADER = "Authorization"

    fun headerValue(identity: ClientIdentity, accessToken: String?): String = buildString {
        append("MediaBrowser ")
        append("Client=\"").append(escape(identity.clientName)).append("\", ")
        append("Device=\"").append(escape(identity.deviceName)).append("\", ")
        append("DeviceId=\"").append(escape(identity.deviceId)).append("\", ")
        append("Version=\"").append(escape(identity.clientVersion)).append('"')
        if (!accessToken.isNullOrEmpty()) append(", Token=\"").append(escape(accessToken)).append('"')
    }

    private fun escape(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
}

/**
 * Holds the current session. The data layer replaces it when the server or profile changes, and
 * lists the other saved servers in [setSaved] so each keeps its own proxy session.
 */
class MutableServerSession(initial: ServerSession? = null) : ServerSessionSource {
    @Volatile private var session: ServerSession? = initial
    @Volatile private var saved: List<ServerSession> = emptyList()

    override fun current(): ServerSession? = session

    override fun forHost(host: String): ServerSession? =
        session?.takeIf { it.address.host.equals(host, ignoreCase = true) }
            ?: saved.firstOrNull { it.address.host.equals(host, ignoreCase = true) }?.copy(accessToken = null)

    override fun all(): List<ServerSession> = listOfNotNull(session) + saved

    /** Called when [set] moves to another server (not for a new token on the same one). */
    @Volatile var onServerChanged: (() -> Unit)? = null

    fun set(value: ServerSession?) {
        val changed = session?.address != value?.address
        session = value
        if (changed) onServerChanged?.invoke()
    }

    /** The saved servers with their custom headers; their Jellyfin tokens are never used from here. */
    fun setSaved(servers: List<ServerSession>) {
        saved = servers.map { it.copy(accessToken = null) }
    }
}
