package io.github.blackrelaxoo.foyarr.core.data.together

import io.github.blackrelaxoo.foyarr.core.data.remote.ServerMessage
import io.github.blackrelaxoo.foyarr.core.data.remote.id
import io.github.blackrelaxoo.foyarr.core.data.remote.number
import io.github.blackrelaxoo.foyarr.core.data.remote.text
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** What the server says about the group this device is in; all times are the server's, in milliseconds. */
sealed interface GroupMessage {
    data class Joined(val group: GroupInfo) : GroupMessage

    /** This device is in no group any more, or was in none. */
    data object Left : GroupMessage
    data object Gone : GroupMessage

    /** The group watches something this user may not see. */
    data object Denied : GroupMessage
    data class MemberJoined(val name: String) : GroupMessage
    data class MemberLeft(val name: String) : GroupMessage
    data class State(val state: GroupState) : GroupMessage

    /**
     * What plays and what follows; [index] is -1 when nothing does. [begins]: everybody opens the
     * title at [index] and says when they are ready; otherwise only the queue changed.
     */
    data class Queue(val items: List<GroupItem>, val index: Int, val startMs: Long, val changedAtMs: Long, val begins: Boolean) : GroupMessage {
        val current: GroupItem? get() = items.getOrNull(index)
    }

    /** Everybody does [action] at [atMs], being at [positionMs]. */
    data class Command(val action: Action, val atMs: Long, val positionMs: Long, val entryId: String?) : GroupMessage

    enum class Action { PLAY, PAUSE, STOP, SEEK }

    companion object {
        private const val TICKS = 10_000L
        private val BEGINNINGS = setOf("NewPlaylist", "SetCurrentItem", "NextItem", "PreviousItem")

        /** Null for everything that is not about a group, and for what a newer server adds. */
        fun of(message: ServerMessage): GroupMessage? {
            val data = message.data as? JsonObject ?: return null
            return when (message.type) {
                "SyncPlayCommand" -> command(data)
                "SyncPlayGroupUpdate" -> update(data)
                else -> null
            }
        }

        private fun command(data: JsonObject): Command? {
            val action = when (data.text("Command")) {
                "Unpause" -> Action.PLAY
                "Pause" -> Action.PAUSE
                "Stop" -> Action.STOP
                "Seek" -> Action.SEEK
                else -> return null
            }
            return Command(action, data.instant("When") ?: return null, (data.number("PositionTicks") ?: 0) / TICKS, data.id("PlaylistItemId"))
        }

        private fun update(data: JsonObject): GroupMessage? {
            val inside = data["Data"]
            val name = (inside as? JsonPrimitive)?.contentOrNull.orEmpty()
            return when (data.text("Type")) {
                "GroupJoined" -> (inside as? JsonObject)?.let(::info)?.let(::Joined)
                "GroupLeft", "NotInGroup" -> Left
                "GroupDoesNotExist" -> Gone
                "LibraryAccessDenied" -> Denied
                "UserJoined" -> MemberJoined(name)
                "UserLeft" -> MemberLeft(name)
                "StateUpdate" -> state((inside as? JsonObject)?.text("State"))?.let(::State)
                "PlayQueue" -> (inside as? JsonObject)?.let(::queue)
                else -> null
            }
        }

        private fun info(data: JsonObject): GroupInfo? = GroupInfo(
            id = data.id("GroupId") ?: return null,
            name = data.text("GroupName").orEmpty(),
            state = state(data.text("State")) ?: GroupState.IDLE,
            members = (data["Participants"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
        )

        private fun state(name: String?): GroupState? = GroupState.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }

        private fun queue(data: JsonObject): Queue {
            val items = (data["Playlist"] as? JsonArray).orEmpty().mapNotNull { entry ->
                (entry as? JsonObject)?.let { GroupItem(it.id("ItemId") ?: return@mapNotNull null, it.id("PlaylistItemId") ?: return@mapNotNull null) }
            }
            return Queue(
                items = items,
                index = (data.number("PlayingItemIndex") ?: -1).toInt().takeIf { it in items.indices } ?: -1,
                startMs = (data.number("StartPositionTicks") ?: 0) / TICKS,
                changedAtMs = data.instant("LastUpdate") ?: 0,
                begins = data.text("Reason") in BEGINNINGS,
            )
        }
    }
}

/** A moment the server wrote down, in milliseconds since 1970. */
internal fun JsonObject.instant(name: String): Long? = text(name)?.let { written -> runCatching { Instant.parse(written).toEpochMilli() }.getOrNull() }
