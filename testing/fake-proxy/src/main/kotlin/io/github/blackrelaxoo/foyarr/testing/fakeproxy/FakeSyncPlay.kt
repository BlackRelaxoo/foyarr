package io.github.blackrelaxoo.foyarr.testing.fakeproxy

import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * SyncPlay groups with the rules of Jellyfin 12.4: a group is idle, waiting, paused or playing;
 * while one member loads the others stand still; "ready" from the last one sets everybody going
 * half a second later. Members are TVs with a WebSocket ([FakeRemote]) or [Guest]s, which answer
 * like one of Jellyfin's own apps. Behind the server's own clock, which may differ from the TV's.
 */
class FakeSyncPlay(
    private val remote: FakeRemote,
    private val nameOf: (userId: String) -> String,
    /** Whether this user may see the item. */
    private val visible: (userId: String, itemId: String) -> Boolean,
    private val lengthTicks: (itemId: String) -> Long,
) {
    enum class State { Idle, Waiting, Paused, Playing }

    private class Entry(val itemId: String, val id: String = newId())

    /** One device in a group. */
    private inner class Member(val id: String, val userId: String, val name: String, val send: (String, JsonElement) -> Unit) {
        var loads = false
        var ignored = false
        var pingMs = 500L
        val holdsUp: Boolean get() = loads && !ignored
    }

    private inner class Group(val name: String) {
        val id = newId()
        val members = mutableListOf<Member>()
        var state = State.Idle
        var entries = listOf<Entry>()
        var index = -1
        var changedAt: Instant = now()
        var position = 0L
        var since: Instant = now()

        /** Goes on playing once everybody is ready. */
        var resumes = false

        /** Started without waiting; members that load stop nobody until something else happens. */
        var forced = false
        val current: Entry? get() = entries.getOrNull(index)
    }

    private val groups = mutableListOf<Group>()

    init {
        remote.onGone = ::sessionEnded
    }

    /** How far the server's clock is ahead of this machine's. */
    @Volatile var clockAhead: Duration = Duration.ZERO

    /** Users that may use no groups, or only join them; as set in the dashboard. */
    val access = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Everything asked for, as "user Request", in order. */
    val requests = CopyOnWriteArrayList<String>()

    /** Request names that answer 500. */
    @Volatile var failing: Set<String> = emptySet()

    val groupNames: List<String> @Synchronized get() = groups.map { it.name }
    val state: State? @Synchronized get() = groups.firstOrNull()?.state
    val queue: List<String> @Synchronized get() = groups.firstOrNull()?.entries.orEmpty().map { it.itemId }
    val playing: String? @Synchronized get() = groups.firstOrNull()?.current?.itemId

    /** Where the first group is now. */
    val positionMs: Long @Synchronized get() = groups.firstOrNull()?.let(::positionNow)?.div(TICKS) ?: 0
    val members: List<String> @Synchronized get() = groups.firstOrNull()?.members.orEmpty().map { it.name }

    fun now(): Instant = Instant.now().plus(clockAhead)

    fun count(request: String): Int = requests.count { it.endsWith(" $request") }

    private fun positionNow(group: Group): Long =
        if (group.state == State.Playing) group.position + Duration.between(group.since, now()).toNanos().coerceAtLeast(0) / 100 else group.position

    // --- Requests -----------------------------------------------------------------------------

    /** The answer to `SyncPlay/`[path]: a status and a body, or null for 204. */
    internal fun handle(userId: String, method: String, path: String, body: JsonObject): Pair<Int, String?> {
        requests += "${nameOf(userId)} $path"
        if (path in failing) return 500 to null
        val may = access[userId] ?: "CreateAndJoinGroups"
        if (may == "None" || (may == "JoinGroups" && path == "New")) return 403 to null
        return synchronized(this) {
            val mine = groups.firstOrNull { group -> group.members.any { it.id == userId } }
            when {
                method == "GET" && path == "List" -> 200 to JsonArray(groups.filter { group -> group.entries.all { visible(userId, it.itemId) } }.map(::info)).toString()
                method == "GET" -> groups.firstOrNull { it.id == path.replace("-", "") }?.let { 200 to info(it).toString() } ?: (404 to null)
                path == "New" -> 200 to info(create(tv(userId), body.text("GroupName"))).toString()
                path == "Join" -> {
                    join(tv(userId), body.text("GroupId").replace("-", ""))
                    204 to null
                }
                path == "Ping" -> {
                    mine?.members?.first { it.id == userId }?.pingMs = body.long("Ping")
                    204 to null
                }
                mine == null -> 403 to null
                else -> {
                    ask(mine, mine.members.first { it.id == userId }, path, body)
                    204 to null
                }
            }
        }
    }

    internal fun time(): String = buildJsonObject {
        put("RequestReceptionTime", now().toString())
        put("ResponseTransmissionTime", now().toString())
    }.toString()

    /** The TV's connection closed: Jellyfin ends its session, and with it its place in the group. */
    @Synchronized
    fun sessionEnded(userId: String) = groups.toList().forEach { group -> group.members.firstOrNull { it.id == userId }?.let { leave(group, it) } }

    private fun tv(userId: String) = Member(userId, userId, nameOf(userId)) { type, data -> remote.send(userId, type, data) }

    private fun create(member: Member, name: String): Group {
        groups.toList().forEach { group -> group.members.firstOrNull { it.id == member.id }?.let { leave(group, it) } }
        val group = Group(name)
        groups += group
        group.members += member
        update(group, listOf(member), "GroupJoined", info(group))
        command(group, listOf(member), "Stop")
        return group
    }

    private fun join(member: Member, id: String) {
        val group = groups.firstOrNull { it.id == id } ?: return member.send("SyncPlayGroupUpdate", updateJson(NOBODY, "GroupDoesNotExist", JsonPrimitive("")))
        if (group.entries.any { !visible(member.userId, it.itemId) }) return update(group, listOf(member), "LibraryAccessDenied", JsonPrimitive(""))
        group.members.removeAll { it.id == member.id }
        group.members += member
        update(group, listOf(member), "GroupJoined", info(group))
        update(group, group.members - member, "UserJoined", JsonPrimitive(member.name))
        if (group.state == State.Idle) return command(group, listOf(member), "Stop")
        standStill(group)
        update(group, listOf(member), "PlayQueue", queueJson(group, "NewPlaylist"))
        member.loads = true
        command(group, group.members.filter { !it.loads }, "Pause")
    }

    /** From playing or paused to waiting, at the position reached. */
    private fun standStill(group: Group) {
        if (group.state == State.Waiting) return
        group.resumes = group.state == State.Playing
        group.position = positionNow(group)
        group.since = now()
        group.state = State.Waiting
    }

    private fun leave(group: Group, member: Member) {
        member.loads = false
        if (group.state == State.Waiting && group.members.none { it.holdsUp }) goOn(group)
        group.members -= member
        update(group, listOf(member), "GroupLeft", JsonPrimitive(group.id))
        update(group, group.members, "UserLeft", JsonPrimitive(member.name))
        if (group.members.isEmpty()) groups -= group
    }

    /** Nobody loads any more. */
    private fun goOn(group: Group, delayMs: Long = maxOf(500, (group.members.maxOfOrNull { it.pingMs } ?: 0) * 2)) {
        if (group.resumes) {
            group.state = State.Playing
            group.since = now().plusMillis(delayMs)
            command(group, group.members, "Unpause")
            state(group, "Unpause")
        } else {
            group.state = State.Paused
            command(group, group.members, "Pause")
            state(group, "Ready")
        }
    }

    private fun ask(group: Group, member: Member, request: String, body: JsonObject) {
        val entry = body.text("PlaylistItemId").replace("-", "")
        when (request) {
            "Leave" -> leave(group, member)
            "SetIgnoreWait" -> {
                member.ignored = body.bool("IgnoreWait")
                if (group.state == State.Waiting && group.members.none { it.holdsUp }) goOn(group)
            }
            "SetNewQueue" -> {
                val ids = body.ids("PlayingQueue")
                // Not for everybody: Jellyfin only writes that into its log.
                if (ids.isEmpty() || group.members.any { someone -> ids.any { !visible(someone.userId, it) } }) return
                group.entries = ids.map { Entry(it) }
                begin(group, body.long("PlayingItemPosition").toInt(), body.long("StartPositionTicks"), "NewPlaylist")
            }
            "Queue" -> {
                val new = body.ids("ItemIds").map { Entry(it) }
                val next = body.text("Mode") == "QueueNext"
                group.entries = if (next) group.entries.take(group.index + 1) + new + group.entries.drop(group.index + 1) else group.entries + new
                group.changedAt = now()
                update(group, group.members, "PlayQueue", queueJson(group, if (next) "QueueNext" else "Queue"))
            }
            "NextItem", "PreviousItem" -> {
                val to = group.index + if (request == "NextItem") 1 else -1
                if (entry == group.current?.id && to in group.entries.indices) begin(group, to, 0, request)
            }
            "SetPlaylistItem" -> group.entries.indexOfFirst { it.id == entry }.takeIf { it >= 0 }?.let { begin(group, it, 0, "SetCurrentItem") }
            "Unpause" -> when (group.state) {
                State.Idle -> if (group.current != null) begin(group, group.index, 0, "NewPlaylist")
                State.Waiting -> if (group.resumes) {
                    group.members.forEach { it.loads = false }
                    goOn(group)
                    group.forced = true
                } else {
                    group.resumes = true
                    state(group, request)
                }
                State.Paused -> {
                    group.resumes = true
                    goOn(group)
                }
                State.Playing -> command(group, listOf(member), "Unpause")
            }
            "Pause" -> when (group.state) {
                State.Idle -> command(group, listOf(member), "Stop")
                State.Waiting -> {
                    group.resumes = false
                    state(group, request)
                }
                State.Playing -> {
                    group.position = positionNow(group)
                    group.since = now()
                    group.state = State.Paused
                    command(group, group.members, "Pause")
                    state(group, request)
                }
                State.Paused -> command(group, listOf(member), "Pause")
            }
            "Stop" -> {
                val all = group.state != State.Idle
                group.state = State.Idle
                command(group, if (all) group.members else listOf(member), "Stop")
            }
            "Seek" -> {
                if (group.state == State.Idle) return command(group, listOf(member), "Stop")
                standStill(group)
                group.position = body.long("PositionTicks").coerceIn(0, group.current?.let { lengthTicks(it.itemId) } ?: 0)
                group.since = now()
                group.forced = false
                command(group, group.members, "Seek")
                group.members.forEach { it.loads = true }
                state(group, request)
            }
            "Buffering" -> {
                if (wrongTitle(group, member, entry) || (group.state == State.Playing && group.forced) || group.state == State.Idle) return
                val moved = group.state == State.Playing
                standStill(group)
                member.loads = true
                command(group, if (moved) group.members.filter { !it.loads } else listOf(member), "Pause")
                state(group, "Buffer")
            }
            "Ready" -> {
                if (wrongTitle(group, member, entry)) return
                when (group.state) {
                    State.Idle -> command(group, listOf(member), "Stop")
                    State.Playing -> command(group, listOf(member), "Unpause")
                    State.Paused -> command(group, listOf(member), "Pause")
                    State.Waiting -> {
                        if (kotlin.math.abs(body.long("PositionTicks") - group.position) > MAX_OFF * TICKS) {
                            member.loads = true
                            command(group, listOf(member), "Seek")
                            state(group, request)
                            return
                        }
                        member.loads = false
                        if (group.members.none { it.holdsUp }) goOn(group) else if (group.resumes) command(group, listOf(member), "Pause")
                    }
                }
            }
        }
    }

    private fun begin(group: Group, index: Int, position: Long, reason: String) {
        group.index = index
        group.changedAt = now()
        group.position = position
        group.since = now()
        group.state = State.Waiting
        group.resumes = true
        group.forced = false
        update(group, group.members, "PlayQueue", queueJson(group, reason))
        group.members.forEach { it.loads = true }
    }

    private fun wrongTitle(group: Group, member: Member, entry: String): Boolean {
        if (entry == group.current?.id) return false
        update(group, listOf(member), "PlayQueue", queueJson(group, "SetCurrentItem"))
        member.loads = true
        return true
    }

    // --- Messages -----------------------------------------------------------------------------

    private fun command(group: Group, to: List<Member>, command: String) = to.toList().forEach {
        it.send("SyncPlayCommand", buildJsonObject {
            put("GroupId", group.id)
            put("PlaylistItemId", group.current?.id ?: NOBODY)
            put("When", group.since.toString())
            put("PositionTicks", group.position)
            put("Command", command)
            put("EmittedAt", now().toString())
        })
    }

    private fun state(group: Group, reason: String) = update(group, group.members, "StateUpdate", buildJsonObject {
        put("State", group.state.name)
        put("Reason", reason)
    })

    private fun update(group: Group, to: List<Member>, type: String, data: JsonElement) = to.toList().forEach { it.send("SyncPlayGroupUpdate", updateJson(group.id, type, data)) }

    private fun updateJson(group: String, type: String, data: JsonElement) = buildJsonObject {
        put("GroupId", group)
        put("Data", data)
        put("Type", type)
    }

    private fun info(group: Group) = buildJsonObject {
        put("GroupId", group.id)
        put("GroupName", group.name)
        put("State", group.state.name)
        put("Participants", buildJsonArray { group.members.map { it.name }.distinct().forEach { add(JsonPrimitive(it)) } })
        put("LastUpdatedAt", now().toString())
    }

    private fun queueJson(group: Group, reason: String) = buildJsonObject {
        put("Reason", reason)
        put("LastUpdate", group.changedAt.toString())
        put("Playlist", buildJsonArray { group.entries.forEach { entry -> add(buildJsonObject { put("ItemId", entry.itemId); put("PlaylistItemId", entry.id) }) } })
        put("PlayingItemIndex", group.index)
        put("StartPositionTicks", positionNow(group))
        put("IsPlaying", group.state == State.Playing)
        put("ShuffleMode", "Sorted")
        put("RepeatMode", "RepeatNone")
    }

    // --- Others -------------------------------------------------------------------------------

    /**
     * Somebody with one of Jellyfin's own apps. Once in a group it opens what the group plays and
     * is ready [loadMs] later, by itself; [ready] false: it goes on loading until told otherwise.
     */
    inner class Guest(val name: String, private val userId: String = "guest-$name") {
        private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "guest-$name").apply { isDaemon = true } }
        @Volatile var loadMs = 20L
        @Volatile var ready = true

        /** Commands and updates as they came, by name. */
        val received = CopyOnWriteArrayList<String>()
        private val member = Member(userId, userId, name, ::receive)
        private val group: Group? get() = groups.firstOrNull { member in it.members }

        private fun receive(type: String, data: JsonElement) {
            data as JsonObject
            val what = if (type == "SyncPlayCommand") data.text("Command") else data.text("Type")
            received += what
            val loads = what == "Seek" || (what == "PlayQueue" && (data["Data"] as JsonObject).text("Reason") in setOf("NewPlaylist", "SetCurrentItem", "NextItem", "PreviousItem"))
            if (loads && ready) timer.schedule({ sayReady() }, loadMs, TimeUnit.MILLISECONDS)
        }

        /** Ready at the place the group is at. */
        fun sayReady() = act("Ready") { group -> put("PositionTicks", group.position) }
        fun saysItLoads() = act("Buffering") { group -> put("PositionTicks", positionNow(group)) }

        fun create(name: String) = synchronized(this@FakeSyncPlay) { create(member, name); Unit }
        fun join() = synchronized(this@FakeSyncPlay) { join(member, groups.first().id) }
        fun leave() = act("Leave") {}
        fun play(vararg itemIds: String, startMs: Long = 0) = act("SetNewQueue") {
            put("PlayingQueue", buildJsonArray { itemIds.forEach { add(JsonPrimitive(it)) } })
            put("PlayingItemPosition", 0)
            put("StartPositionTicks", startMs * TICKS)
        }
        fun pause() = act("Pause") {}
        fun resume() = act("Unpause") {}
        fun stop() = act("Stop") {}
        fun seek(positionMs: Long) = act("Seek") { put("PositionTicks", positionMs * TICKS) }
        fun next() = act("NextItem") {}

        private fun act(request: String, body: kotlinx.serialization.json.JsonObjectBuilder.(Group) -> Unit) = synchronized(this@FakeSyncPlay) {
            val group = group ?: return@synchronized
            ask(group, member, request, buildJsonObject {
                put("PlaylistItemId", group.current?.id ?: NOBODY)
                body(group)
            })
        }
    }

    private companion object {
        const val TICKS = 10_000L
        const val MAX_OFF = 500L
        const val NOBODY = "00000000000000000000000000000000"
        fun newId() = UUID.randomUUID().toString().replace("-", "")
        fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()
        fun JsonObject.long(name: String) = (this[name] as? JsonPrimitive)?.let { it.longOrNull ?: it.intOrNull?.toLong() } ?: 0
        fun JsonObject.bool(name: String) = (this[name] as? JsonPrimitive)?.booleanOrNull == true
        fun JsonObject.ids(name: String) = (this[name] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.replace("-", "") }
    }
}
