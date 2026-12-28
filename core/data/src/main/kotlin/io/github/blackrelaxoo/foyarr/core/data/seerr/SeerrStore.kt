package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.network.CustomHeader
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** Something a profile asked for that arrived, or that an admin declined. Kept until the person has seen it. */
@Serializable
data class SeerrNews(
    val key: String,
    val kind: SeerrKind,
    val id: Int,
    val name: String,
    val atMs: Long,
    val declined: Boolean = false,
    /** The title in the library; null for a while if Seerr was faster than Jellyfin's scan. */
    val itemId: String? = null,
    val seasons: List<Int> = emptyList(),
    /** False: only the first episodes. */
    val complete: Boolean = true,
)

/** What is known about one profile's requests, so that every piece of news is told once. */
@Serializable
data class SeerrMemory(
    val mark: String? = null,
    /** Keys of arrivals told lately. */
    val told: List<String> = emptyList(),
    /** Declined requests and when this TV first saw that; Seerr keeps no date. Null: never asked. */
    val declined: Map<Int, Long>? = null,
    val news: List<SeerrNews> = emptyList(),
)

/**
 * Per saved Jellyfin server: whether it has the plugin, and the Seerr connected directly; per
 * profile: what is known about its requests. Encrypted like every other secret.
 */
class SeerrStore(private val secrets: SecretStore) {
    @Serializable
    private data class Header(val name: String, val value: String)

    @Serializable
    private data class Stored(val address: String, val apiKey: String, val headers: List<Header> = emptyList())

    @Serializable
    private data class Data(
        val servers: Map<String, Stored> = emptyMap(),
        val plugins: Map<String, SeerrPlugin> = emptyMap(),
        val profiles: Map<String, SeerrMemory> = emptyMap(),
    )

    private var data: Data = secrets.getString(NAME)?.let { runCatching { seerrJson.decodeFromString(Data.serializer(), it) }.getOrNull() } ?: Data()
    private val mutableConfigs = MutableStateFlow(read())

    /** By the key of the Jellyfin server. */
    val configs: StateFlow<Map<String, SeerrConfig>> = mutableConfigs.asStateFlow()
    private val mutablePlugins = MutableStateFlow(data.plugins)

    /** The plugin as each Jellyfin server described it last, by the server's key; servers without it are missing. */
    val plugins: StateFlow<Map<String, SeerrPlugin>> = mutablePlugins.asStateFlow()
    private val mutableProfiles = MutableStateFlow(data.profiles)

    /** By profile id. */
    val profiles: StateFlow<Map<String, SeerrMemory>> = mutableProfiles.asStateFlow()

    @Synchronized
    fun save(serverKey: String, config: SeerrConfig?) = change {
        it.copy(servers = if (config == null) it.servers - serverKey else it.servers + (serverKey to Stored(config.address.toString(), config.apiKey, config.headers.map { header -> Header(header.name, header.value) })))
    }

    @Synchronized
    fun savePlugin(serverKey: String, plugin: SeerrPlugin?) = change {
        it.copy(plugins = if (plugin == null) it.plugins - serverKey else it.plugins + (serverKey to plugin))
    }

    @Synchronized
    fun update(profileId: String, change: (SeerrMemory) -> SeerrMemory) = change { data ->
        data.copy(profiles = data.profiles + (profileId to change(data.profiles[profileId] ?: SeerrMemory())))
    }

    /** The person has seen this piece of news. */
    fun seen(profileId: String, news: SeerrNews) = update(profileId) { memory -> memory.copy(news = memory.news.filterNot { it.key == news.key }) }

    @Synchronized
    fun removeProfile(profileId: String) = change { it.copy(profiles = it.profiles - profileId) }

    /** The Jellyfin server is gone. */
    fun removeServer(serverKey: String) {
        save(serverKey, null)
        savePlugin(serverKey, null)
    }

    private fun change(edit: (Data) -> Data) {
        val next = edit(data)
        if (next == data) return
        data = next
        secrets.putString(NAME, seerrJson.encodeToString(Data.serializer(), next))
        mutableConfigs.value = read()
        mutablePlugins.value = next.plugins
        mutableProfiles.value = next.profiles
    }

    private fun read(): Map<String, SeerrConfig> = data.servers.mapNotNull { (key, stored) ->
        val address = ServerAddress.parse(stored.address) ?: return@mapNotNull null
        AppLog.registerSecret(stored.apiKey)
        AppLog.registerSecret(address.host)
        stored.headers.forEach { AppLog.registerSecret(it.value) }
        key to SeerrConfig(address, stored.apiKey, stored.headers.map { CustomHeader(it.name, it.value) })
    }.toMap()

    private companion object {
        const val NAME = "seerr"
    }
}
