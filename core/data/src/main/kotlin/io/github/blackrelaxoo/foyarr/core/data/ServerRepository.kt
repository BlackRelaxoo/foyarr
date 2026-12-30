package io.github.blackrelaxoo.foyarr.core.data

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.network.CustomHeader
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A server saved on this TV, with its custom headers (for example a proxy service token). */
data class ServerConfig(
    val address: ServerAddress,
    val customHeaders: List<CustomHeader> = emptyList(),
    /** Jellyfin's server name and version from the last successful check, for Diagnostics. */
    val name: String? = null,
    val version: String? = null,
    /** Which proxy sign-in was used last, for Diagnostics: CLOUDFLARE_ACCESS, GENERIC or null. */
    val proxy: String? = null,
    /** Jellyfin's server id, known after the first successful check. Profiles point to it. */
    val id: String? = null,
    /** This device's key for the server, given when it is saved first. */
    val key: String = "",
    /** The name the person gave it on this TV, instead of Jellyfin's [name]. */
    val label: String? = null,
    /** When Jellyfin last answered, for "last online 5 min ago". 0: not known. */
    val lastOnlineAt: Long = 0,
    /** The server's network card for Wake-on-LAN, typed in once by an admin. Stored encrypted. */
    val wakeMac: String? = null,
) {
    /** What the server is called on screen. */
    val displayName: String get() = label?.takeIf { it.isNotBlank() } ?: name?.takeIf { it.isNotBlank() } ?: address.host

    override fun toString(): String = "ServerConfig(key=$key, headers=${customHeaders.size}, proxy=$proxy)"
}

interface ServerRepository {
    /** Every saved server, in the order the person chose. */
    val servers: StateFlow<List<ServerConfig>>

    /** The server in use now: the one whose profile is signed in, or the last one chosen. */
    val server: StateFlow<ServerConfig?>

    /**
     * Adds a server, or updates the saved one with the same key, Jellyfin id or address, and makes
     * it the one in use. Its name on this TV, its place and its Wake-on-LAN address are kept.
     */
    fun save(config: ServerConfig): ServerConfig

    /** Makes the server with [key] the one in use. */
    fun select(key: String)

    fun update(key: String, change: (ServerConfig) -> ServerConfig)

    /** Moves a server [by] places up (negative) or down in the list. */
    fun move(key: String, by: Int)

    /** Forgets one server; another one (the first) is in use afterwards, if there is one. */
    fun remove(key: String)

    /** The server a profile belongs to; servers saved before milestone 3 have no id yet. */
    fun forProfile(serverId: String): ServerConfig? =
        servers.value.firstOrNull { it.id == serverId } ?: servers.value.singleOrNull { it.id == null }
}

/**
 * Keeps the servers in the encrypted [SecretStore]: addresses are private and header values are
 * credentials. Every saved host is also registered with [AppLog] so it never appears in a log.
 */
class SecretServerRepository(
    private val store: SecretStore,
    private val newKey: () -> String = { UUID.randomUUID().toString() },
) : ServerRepository {
    private val list = MutableStateFlow<List<ServerConfig>>(emptyList())
    private val current = MutableStateFlow<ServerConfig?>(null)
    override val servers: StateFlow<List<ServerConfig>> = list.asStateFlow()
    override val server: StateFlow<ServerConfig?> = current.asStateFlow()

    init {
        val (loaded, currentKey) = load()
        // A server stored before milestone 3 is written in the new form at once, so its key stays.
        if (loaded.isNotEmpty() && store.getString(KEY) == null) write(loaded, currentKey) else publish(loaded, currentKey)
    }

    @Synchronized
    override fun save(config: ServerConfig): ServerConfig {
        val all = list.value
        val existing = all.firstOrNull { config.key.isNotEmpty() && it.key == config.key }
            ?: all.firstOrNull { config.id != null && it.id == config.id }
            ?: all.firstOrNull { it.address == config.address }
        val saved = if (existing == null) {
            config.copy(key = config.key.ifEmpty { newKey() })
        } else {
            config.copy(
                key = existing.key,
                id = config.id ?: existing.id,
                label = config.label ?: existing.label,
                wakeMac = config.wakeMac ?: existing.wakeMac,
                lastOnlineAt = maxOf(config.lastOnlineAt, existing.lastOnlineAt),
            )
        }
        write(if (existing == null) all + saved else all.map { if (it.key == existing.key) saved else it }, saved.key)
        return saved
    }

    @Synchronized
    override fun select(key: String) {
        if (list.value.any { it.key == key } && current.value?.key != key) write(list.value, key)
    }

    @Synchronized
    override fun update(key: String, change: (ServerConfig) -> ServerConfig) {
        if (list.value.none { it.key == key }) return
        write(list.value.map { if (it.key == key) change(it).copy(key = key) else it }, current.value?.key)
    }

    @Synchronized
    override fun move(key: String, by: Int) {
        val all = list.value.toMutableList()
        val from = all.indexOfFirst { it.key == key }
        if (from < 0) return
        val to = (from + by).coerceIn(0, all.lastIndex)
        if (to == from) return
        all.add(to, all.removeAt(from))
        write(all, current.value?.key)
    }

    @Synchronized
    override fun remove(key: String) {
        val rest = list.value.filterNot { it.key == key }
        write(rest, current.value?.key?.takeIf { it != key } ?: rest.firstOrNull()?.key)
    }

    private fun write(all: List<ServerConfig>, currentKey: String?) {
        if (all.isEmpty()) {
            store.remove(KEY)
        } else {
            val stored = Stored(all.map(::toStored), currentKey)
            store.putString(KEY, json.encodeToString(Stored.serializer(), stored))
        }
        store.remove(LEGACY_KEY)
        publish(all, currentKey)
    }

    private fun publish(all: List<ServerConfig>, currentKey: String?) {
        all.forEach { server ->
            AppLog.registerSecret(server.address.host)
            server.customHeaders.forEach { AppLog.registerSecret(it.value) }
        }
        list.value = all
        current.value = all.firstOrNull { it.key == currentKey } ?: all.firstOrNull()
    }

    private fun load(): Pair<List<ServerConfig>, String?> {
        store.getString(KEY)?.let { text ->
            val stored = runCatching { json.decodeFromString(Stored.serializer(), text) }.getOrNull() ?: return emptyList<ServerConfig>() to null
            return stored.servers.mapNotNull(::fromStored) to stored.current
        }
        // Before milestone 3 there was exactly one server, stored on its own.
        val legacy = store.getString(LEGACY_KEY)
            ?.let { runCatching { json.decodeFromString(StoredServer.serializer(), it) }.getOrNull() }
            ?.let { fromStored(it.copy(key = it.key.ifEmpty { newKey() })) }
            ?: return emptyList<ServerConfig>() to null
        return listOf(legacy) to legacy.key
    }

    private fun toStored(config: ServerConfig) = StoredServer(
        address = config.address.toString(),
        headers = config.customHeaders.map { StoredServer.Header(it.name, it.value) },
        name = config.name,
        version = config.version,
        proxy = config.proxy,
        id = config.id,
        key = config.key,
        label = config.label,
        lastOnlineAt = config.lastOnlineAt,
        wakeMac = config.wakeMac,
    )

    private fun fromStored(stored: StoredServer): ServerConfig? {
        val address = ServerAddress.parse(stored.address) ?: return null
        return ServerConfig(
            address = address,
            customHeaders = stored.headers.map { CustomHeader(it.name, it.value) },
            name = stored.name,
            version = stored.version,
            proxy = stored.proxy,
            id = stored.id,
            key = stored.key.ifEmpty { newKey() },
            label = stored.label,
            lastOnlineAt = stored.lastOnlineAt,
            wakeMac = stored.wakeMac,
        )
    }

    @Serializable
    private data class Stored(val servers: List<StoredServer>, val current: String? = null)

    @Serializable
    private data class StoredServer(
        val address: String,
        val headers: List<Header> = emptyList(),
        val name: String? = null,
        val version: String? = null,
        val proxy: String? = null,
        val id: String? = null,
        val key: String = "",
        val label: String? = null,
        val lastOnlineAt: Long = 0,
        val wakeMac: String? = null,
    ) {
        @Serializable data class Header(val name: String, val value: String)
    }

    private companion object {
        const val KEY = "servers"
        const val LEGACY_KEY = "server"
        val json = Json { ignoreUnknownKeys = true }
    }
}

/** Presets for "Advanced options": service tokens that replace the proxy's interactive sign-in. */
enum class HeaderPreset(val headerNames: List<String>) {
    PANGOLIN(listOf("P-Access-Token-Id", "P-Access-Token")),
    CLOUDFLARE(listOf("CF-Access-Client-Id", "CF-Access-Client-Secret")),

    /** NetBird checks one header whose name the admin chooses; this one is a suggestion. */
    NETBIRD(listOf("X-Foyarr-Token", "")),
}
