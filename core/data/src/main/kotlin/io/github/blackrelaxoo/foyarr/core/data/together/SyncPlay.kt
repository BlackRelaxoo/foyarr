package io.github.blackrelaxoo.foyarr.core.data.together

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.proxyChallenge
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.library.hex
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.jellyfin.sdk.api.client.extensions.syncPlayApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.model.api.BufferRequestDto
import org.jellyfin.sdk.model.api.GroupQueueMode
import org.jellyfin.sdk.model.api.GroupStateType
import org.jellyfin.sdk.model.api.IgnoreWaitRequestDto
import org.jellyfin.sdk.model.api.JoinGroupRequestDto
import org.jellyfin.sdk.model.api.NewGroupRequestDto
import org.jellyfin.sdk.model.api.NextItemRequestDto
import org.jellyfin.sdk.model.api.PingRequestDto
import org.jellyfin.sdk.model.api.PlayRequestDto
import org.jellyfin.sdk.model.api.PreviousItemRequestDto
import org.jellyfin.sdk.model.api.QueueRequestDto
import org.jellyfin.sdk.model.api.ReadyRequestDto
import org.jellyfin.sdk.model.api.SeekRequestDto
import org.jellyfin.sdk.model.api.SyncPlayUserAccessType
import org.jellyfin.sdk.model.serializer.toUUID

/** What Jellyfin lets this user do with SyncPlay ("SyncPlay access" on the user's page in the dashboard). */
@Serializable
enum class TogetherAccess { NONE, JOIN, CREATE }

enum class GroupState { IDLE, WAITING, PAUSED, PLAYING }

/** One group on the server. [members] are user names, each once, however many devices somebody uses. */
data class GroupInfo(val id: String, val name: String, val state: GroupState, val members: List<String>)

/** One title in a group's queue; [entryId] is its place there, new each time a title is queued. */
data class GroupItem(val itemId: String, val entryId: String)

/** The server's answer to "what time is it?": when the question arrived and when the answer left, both on its own clock. */
data class ServerTime(val receivedAtMs: Long, val sentAtMs: Long)

/**
 * SyncPlay, Jellyfin's way for several devices to watch the same thing at the same moment. The
 * server keeps the group and tells everybody over the WebSocket what to do and when ([GroupMessage]);
 * these are the requests. Whatever a member asks for happens for the whole group. All of them throw
 * when the server does not take them, [ProxyExpiredException] when the proxy wants a sign-in.
 */
interface SyncPlay {
    /** What this user may do; null when the server did not say. */
    suspend fun access(): TogetherAccess?

    /** The groups this user may join. */
    suspend fun groups(): List<GroupInfo>
    suspend fun group(id: String): GroupInfo?
    suspend fun create(name: String)
    suspend fun join(id: String)
    suspend fun leave()

    /** [itemIds] for everybody, from the first one at [startMs]. */
    suspend fun start(itemIds: List<String>, startMs: Long)

    /** After what plays now ([next]) or at the end of the queue. */
    suspend fun queue(itemIds: List<String>, next: Boolean)
    suspend fun resume()
    suspend fun pause()
    suspend fun stop()
    suspend fun seek(positionMs: Long)

    /** The title after [entryId]; the server ignores it when the group is somewhere else already. */
    suspend fun next(entryId: String)
    suspend fun previous(entryId: String)

    /** This device has to load: the others wait. [atMs] is the server's time. */
    suspend fun loading(atMs: Long, positionMs: Long, playing: Boolean, entryId: String)

    /** This device can play on from [positionMs]. */
    suspend fun ready(atMs: Long, positionMs: Long, playing: Boolean, entryId: String)

    /** Whether the others wait for this device when it has to load. */
    suspend fun waitForMe(wait: Boolean)
    suspend fun ping(ms: Long)
    suspend fun time(): ServerTime
}

class SdkSyncPlay(apis: JellyfinApiFactory, address: ServerAddress, token: String) : SyncPlay {
    private val api = apis.create(address, token)
    private val group get() = api.syncPlayApi

    override suspend fun access(): TogetherAccess? = try {
        when (call { api.userApi.getCurrentUser().content.policy }?.syncPlayAccess) {
            SyncPlayUserAccessType.CREATE_AND_JOIN_GROUPS -> TogetherAccess.CREATE
            SyncPlayUserAccessType.JOIN_GROUPS -> TogetherAccess.JOIN
            SyncPlayUserAccessType.NONE -> TogetherAccess.NONE
            null -> null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: ProxyExpiredException) {
        throw e
    } catch (_: Exception) {
        null
    }

    override suspend fun groups(): List<GroupInfo> = call { group.syncPlayGetGroups().content.map { it.toInfo() } }

    override suspend fun group(id: String): GroupInfo? = call { group.syncPlayGetGroup(id.toUUID()).content.toInfo() }
    override suspend fun create(name: String) = call { group.syncPlayCreateGroup(NewGroupRequestDto(name)); Unit }
    override suspend fun join(id: String) = call { group.syncPlayJoinGroup(JoinGroupRequestDto(id.toUUID())); Unit }
    override suspend fun leave() = call { group.syncPlayLeaveGroup(); Unit }

    override suspend fun start(itemIds: List<String>, startMs: Long) = call {
        group.syncPlaySetNewQueue(PlayRequestDto(playingQueue = itemIds.map { it.toUUID() }, playingItemPosition = 0, startPositionTicks = startMs * TICKS))
        Unit
    }

    override suspend fun queue(itemIds: List<String>, next: Boolean) = call {
        group.syncPlayQueue(QueueRequestDto(itemIds.map { it.toUUID() }, if (next) GroupQueueMode.QUEUE_NEXT else GroupQueueMode.QUEUE))
        Unit
    }

    override suspend fun resume() = call { group.syncPlayUnpause(); Unit }
    override suspend fun pause() = call { group.syncPlayPause(); Unit }
    override suspend fun stop() = call { group.syncPlayStop(); Unit }
    override suspend fun seek(positionMs: Long) = call { group.syncPlaySeek(SeekRequestDto(positionMs * TICKS)); Unit }
    override suspend fun next(entryId: String) = call { group.syncPlayNextItem(NextItemRequestDto(entryId.toUUID())); Unit }
    override suspend fun previous(entryId: String) = call { group.syncPlayPreviousItem(PreviousItemRequestDto(entryId.toUUID())); Unit }

    override suspend fun loading(atMs: Long, positionMs: Long, playing: Boolean, entryId: String) = call {
        group.syncPlayBuffering(BufferRequestDto(atMs.dateTime(), positionMs * TICKS, playing, entryId.toUUID()))
        Unit
    }

    override suspend fun ready(atMs: Long, positionMs: Long, playing: Boolean, entryId: String) = call {
        group.syncPlayReady(ReadyRequestDto(atMs.dateTime(), positionMs * TICKS, playing, entryId.toUUID()))
        Unit
    }

    override suspend fun waitForMe(wait: Boolean) = call { group.syncPlaySetIgnoreWait(IgnoreWaitRequestDto(!wait)); Unit }
    override suspend fun ping(ms: Long) = call { group.syncPlayPing(PingRequestDto(ms)); Unit }

    override suspend fun time(): ServerTime = call {
        // Read by hand: the SDK turns it into the TV's local time, which is ambiguous for an hour each autumn.
        val answer = Json.parseToJsonElement(api.request(pathTemplate = "/GetUtcTime").body.decodeToString()) as JsonObject
        ServerTime(requireNotNull(answer.instant("RequestReceptionTime")), requireNotNull(answer.instant("ResponseTransmissionTime")))
    }

    private suspend fun <T> call(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.proxyChallenge()) throw ProxyExpiredException()
        throw e
    }

    private fun Long.dateTime(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())

    private companion object {
        const val TICKS = 10_000L
    }
}

private fun org.jellyfin.sdk.model.api.GroupInfoDto.toInfo() = GroupInfo(
    id = groupId.hex(),
    name = groupName,
    state = when (state) {
        GroupStateType.IDLE -> GroupState.IDLE
        GroupStateType.WAITING -> GroupState.WAITING
        GroupStateType.PAUSED -> GroupState.PAUSED
        GroupStateType.PLAYING -> GroupState.PLAYING
    },
    members = participants,
)
