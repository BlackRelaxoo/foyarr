package io.github.blackrelaxoo.foyarr.core.data.library

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A playback position the server has not received yet, with the time it was reached. */
@Serializable
data class PendingPosition(val itemId: String, val positionTicks: Long, val runTimeTicks: Long, val atEpochMs: Long)

/**
 * Positions kept on the device because the server could not be reached when playback reported
 * them (no network, server down, proxy session expired). They survive restarts and are sent by
 * [PositionSync] once the server answers again.
 */
interface PendingPositions {
    /** Increases with every change, so screens can show the kept positions at once. */
    val version: StateFlow<Int>
    fun all(profileId: String): List<PendingPosition>
    fun keep(profileId: String, position: PendingPosition)
    fun remove(profileId: String, itemId: String)
    fun removeProfile(profileId: String)
}

/** In the encrypted [SecretStore]: what someone watched is private. */
class StoredPendingPositions(private val store: SecretStore) : PendingPositions {
    private val mutableVersion = MutableStateFlow(0)
    override val version: StateFlow<Int> = mutableVersion.asStateFlow()

    @Synchronized
    override fun all(profileId: String): List<PendingPosition> {
        val text = store.getString(key(profileId)) ?: return emptyList()
        return runCatching { json.decodeFromString(serializer, text) }.getOrDefault(emptyList())
    }

    @Synchronized
    override fun keep(profileId: String, position: PendingPosition) {
        val list = all(profileId).filterNot { it.itemId == position.itemId } + position
        write(profileId, list)
    }

    @Synchronized
    override fun remove(profileId: String, itemId: String) {
        val list = all(profileId)
        if (list.none { it.itemId == itemId }) return
        write(profileId, list.filterNot { it.itemId == itemId })
    }

    @Synchronized
    override fun removeProfile(profileId: String) {
        store.remove(key(profileId))
        mutableVersion.value++
    }

    private fun write(profileId: String, list: List<PendingPosition>) {
        if (list.isEmpty()) store.remove(key(profileId)) else store.putString(key(profileId), json.encodeToString(serializer, list))
        mutableVersion.value++
    }

    private fun key(profileId: String) = "pending-positions-$profileId"

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        val serializer = ListSerializer(PendingPosition.serializer())
    }
}

/** What the server knows about one item for one user. */
data class RemoteUserData(val positionTicks: Long, val played: Boolean, val lastPlayed: Instant?)

/** The two calls [PositionSync] needs; [SdkLibraryRepository] implements them. */
interface UserDataRemote {
    /** Null when the item is gone from the server. */
    suspend fun userData(itemId: String): RemoteUserData?

    suspend fun sendPosition(itemId: String, positionTicks: Long, played: Boolean, at: Instant)
}

/**
 * Sends kept positions once the server answers again. A position is dropped instead of sent when
 * the server has a newer one (someone watched on another device meanwhile). Like Jellyfin's
 * defaults, a position under 5 % starts over and one over 90 % counts as watched.
 */
class PositionSync(private val pending: PendingPositions, private val profileId: String, private val remote: UserDataRemote) {

    enum class Outcome { SENT, NEWER_ON_SERVER, GONE, FAILED }

    suspend fun flush(): Map<String, Outcome> = lock.withLock {
        val results = mutableMapOf<String, Outcome>()
        for (position in pending.all(profileId)) {
            val outcome = try {
                send(position)
            } catch (e: ProxyExpiredException) {
                throw e
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Sending a kept position failed: ${e::class.simpleName}")
                Outcome.FAILED
            }
            results[position.itemId] = outcome
            if (outcome != Outcome.FAILED) pending.remove(profileId, position.itemId)
        }
        if (results.isNotEmpty()) AppLog.i(TAG, "Kept positions: ${results.values.groupingBy { it }.eachCount()}")
        results
    }

    private suspend fun send(position: PendingPosition): Outcome {
        val at = Instant.ofEpochMilli(position.atEpochMs)
        val server = remote.userData(position.itemId) ?: return Outcome.GONE
        if (server.lastPlayed != null && server.lastPlayed.isAfter(at)) return Outcome.NEWER_ON_SERVER
        val runtime = position.runTimeTicks
        val (ticks, played) = when {
            runtime > 0 && position.positionTicks >= runtime * MAX_RESUME_PCT / 100 -> 0L to true
            runtime > 0 && position.positionTicks < runtime * MIN_RESUME_PCT / 100 -> 0L to server.played
            else -> position.positionTicks to false
        }
        remote.sendPosition(position.itemId, ticks, played, at)
        return Outcome.SENT
    }

    private companion object {
        const val TAG = "PositionSync"
        const val MIN_RESUME_PCT = 5
        const val MAX_RESUME_PCT = 90

        /** One flush at a time across all profiles: positions must not be sent twice. */
        val lock = Mutex()
    }
}
