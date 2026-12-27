package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A title someone asked for on this TV; [arrived] until they looked at it. */
@Serializable
data class AskedFor(val kind: SeerrKind, val id: Int, val name: String, val askedAt: Long, val arrived: Boolean = false, val declined: Boolean = false)

/** Jellyseerr per saved Jellyfin server, and what each profile asked for. Encrypted like every other secret. */
class SeerrStore(private val secrets: SecretStore) {
    @Serializable
    private data class Stored(val address: String, val apiKey: String)

    @Serializable
    private data class Data(val servers: Map<String, Stored> = emptyMap(), val asked: Map<String, List<AskedFor>> = emptyMap())

    private var data: Data = secrets.getString(NAME)?.let { runCatching { json.decodeFromString(Data.serializer(), it) }.getOrNull() } ?: Data()
    private val mutableConfigs = MutableStateFlow(read())

    /** By the key of the Jellyfin server. */
    val configs: StateFlow<Map<String, SeerrConfig>> = mutableConfigs.asStateFlow()
    private val mutableAsked = MutableStateFlow(data.asked)

    /** By profile id. */
    val asked: StateFlow<Map<String, List<AskedFor>>> = mutableAsked.asStateFlow()

    @Synchronized
    fun save(serverKey: String, config: SeerrConfig?) = change {
        it.copy(servers = if (config == null) it.servers - serverKey else it.servers + (serverKey to Stored(config.address.toString(), config.apiKey)))
    }

    @Synchronized
    fun updateAsked(profileId: String, change: (List<AskedFor>) -> List<AskedFor>) = change { data ->
        val list = change(data.asked[profileId].orEmpty())
        data.copy(asked = if (list.isEmpty()) data.asked - profileId else data.asked + (profileId to list))
    }

    fun removeProfile(profileId: String) = updateAsked(profileId) { emptyList() }

    private fun change(edit: (Data) -> Data) {
        val next = edit(data)
        if (next == data) return
        data = next
        secrets.putString(NAME, json.encodeToString(Data.serializer(), next))
        mutableConfigs.value = read()
        mutableAsked.value = next.asked
    }

    private fun read(): Map<String, SeerrConfig> = data.servers.mapNotNull { (key, stored) ->
        val address = ServerAddress.parse(stored.address) ?: return@mapNotNull null
        AppLog.registerSecret(stored.apiKey)
        AppLog.registerSecret(address.host)
        key to SeerrConfig(address, stored.apiKey)
    }.toMap()

    private companion object {
        const val NAME = "seerr"
        val json = Json { ignoreUnknownKeys = true }
    }
}

/**
 * Asks Jellyseerr what became of the titles a profile asked for. Those that arrived or were
 * declined stay in the list, marked, until the person has seen the note about them.
 */
class SeerrArrivals(private val store: SeerrStore, private val profileId: String, private val client: SeerrClient, private val clock: () -> Long = System::currentTimeMillis) {
    suspend fun check() {
        store.asked.value[profileId].orEmpty().filter { !it.arrived && !it.declined }.forEach { asked ->
            val progress = client.progress(asked.kind, asked.id)
            store.updateAsked(profileId) { list ->
                list.mapNotNull {
                    when {
                        it.id != asked.id || it.kind != asked.kind -> it
                        progress == SeerrProgress.ARRIVED -> it.copy(arrived = true)
                        progress == SeerrProgress.DECLINED -> it.copy(declined = true)
                        clock() - it.askedAt > FORGET_MS -> null
                        else -> it
                    }
                }
            }
        }
    }

    private companion object {
        /** Half a year without an answer: no longer asked about. */
        const val FORGET_MS = 182L * 24 * 60 * 60 * 1000
    }
}
