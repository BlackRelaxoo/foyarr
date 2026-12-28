package io.github.blackrelaxoo.foyarr.core.player.together

import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.together.GroupInfo
import io.github.blackrelaxoo.foyarr.core.data.together.GroupItem
import io.github.blackrelaxoo.foyarr.core.data.together.GroupMessage
import io.github.blackrelaxoo.foyarr.core.data.together.GroupState
import io.github.blackrelaxoo.foyarr.core.data.together.ServerClock
import io.github.blackrelaxoo.foyarr.core.data.together.SyncPlay
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Takes what a person does with the keys when it is meant for more than this one player. */
interface Steering {
    fun resume()
    fun pause()
    fun togglePause()
    fun seekTo(positionMs: Long)
}

/**
 * Watching together with other devices of the household: the group this TV is in, what the group
 * plays, and this TV's player in step with it. Whatever somebody here starts, pauses or seeks goes
 * to the server and comes back for everybody, this TV included. The same requests and messages as
 * Jellyfin's own apps use, so a group may be mixed. No UI, and nothing Android but the clock given
 * to it. Everything on one thread, the player's.
 */
class WatchTogether(
    /** The player's thread, as long as the app. */
    private val scope: CoroutineScope,
    /** For the goodbye, which nobody waits for. */
    private val background: CoroutineScope,
    /** Milliseconds that only ever go forward. */
    clock: () -> Long,
) {
    data class Group(
        val id: String,
        val name: String,
        val members: List<String>,
        val state: GroupState,
        val items: List<GroupItem> = emptyList(),
        val index: Int = -1,
        /** Devices besides this one, as far as it can tell: the server names people, and one may watch on two TVs. */
        val others: Int = 0,
    ) {
        val count: Int get() = maxOf(members.size, others + 1)
        val current: GroupItem? get() = items.getOrNull(index)
        val next: GroupItem? get() = if (index < 0) null else items.getOrNull(index + 1)
        val previous: GroupItem? get() = items.getOrNull(index - 1)
    }

    /** A title the group watches and this TV should open. [number] tells the same title asked for twice apart. */
    data class Opening(val item: GroupItem, val startMs: Long, val number: Int)

    sealed interface Event {
        data class MemberJoined(val name: String) : Event
        data class MemberLeft(val name: String) : Event

        /** The group is over, or the server no longer has this TV in it. */
        data object Ended : Event

        /** Somebody ended the film for everybody. */
        data object Stopped : Event

        /** The title chosen here is not for everybody in the group, so the server did not take it. */
        data object NotForEverybody : Event
        data object NoAnswer : Event
    }

    enum class Outcome { JOINED, GONE, DENIED, NO_CONNECTION, NO_ANSWER }

    private val mutableGroup = MutableStateFlow<Group?>(null)
    val group: StateFlow<Group?> = mutableGroup.asStateFlow()

    private val mutableOpening = MutableStateFlow<Opening?>(null)

    /** Set while the group watches something this TV does not show; [opened] or a player for it clears it. */
    val opening: StateFlow<Opening?> = mutableOpening.asStateFlow()

    private val mutableEvents = MutableSharedFlow<Event>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<Event> = mutableEvents.asSharedFlow()

    private val time = ServerClock(clock)
    private var api: SyncPlay? = null
    private var connected = false

    /** Whoever waits for the answer to "create" or "join". */
    private var pending: CompletableDeferred<Outcome>? = null

    /** Whoever waits for the group to take a title. */
    private var taken: CompletableDeferred<Unit>? = null

    /** What the player here shows, what follows it, and what to ask for to follow after that. */
    private class Shown(val itemId: String, val queue: List<String>, val more: suspend () -> List<String>)
    private var shown: Shown? = null

    /** This TV shows none of what the group plays (it could not be opened), and nobody waits for it. */
    private var standsAside = false

    /** This TV is making the group, so what plays here becomes the group's. */
    private var creating = false

    /** A title chosen here is on its way to the group. */
    private var sharing = false
    private var lastQueueAt = 0L
    private var openings = 0
    private var clockJob: Job? = null
    private var stepper: Job? = null

    private val inStep = InStep(
        serverNow = time::now,
        tell = object : InStep.Tell {
            override fun loading(positionMs: Long) = report("loading") { api, entry -> api.loading(time.now(), positionMs, playing = true, entry) }
            override fun ready(positionMs: Long) = report("ready", again = true) { api, entry -> api.ready(time.now(), positionMs, playing = false, entry) }
        },
    )

    /** The group plays, as opposed to being paused or waiting. */
    val running: Boolean get() = inStep.running

    /** Everything here is ready, and somebody else still loads. */
    val waitsForOthers: Boolean
        get() = mutableGroup.value?.state == GroupState.WAITING && !inStep.owed && !inStep.running && inStep.player?.ready == true

    /** A film is on this TV's screen, with or without a group. */
    val shows: Boolean get() = inStep.player != null

    /** This TV's player follows the group. */
    val steers: Boolean get() = mutableGroup.value != null && inStep.player != null && !standsAside

    val steering = object : Steering {
        override fun resume() = ask("resume") { it.resume() }
        override fun pause() = ask("pause") { it.pause() }

        // While the group waits, OK starts it without those who are not ready.
        override fun togglePause() = if (inStep.running) pause() else resume()
        override fun seekTo(positionMs: Long) = ask("seek") { it.seek(positionMs.coerceAtLeast(0)) }
    }

    // --- The connection -----------------------------------------------------------------------

    /** Somebody is in; [api] asks in their name. */
    fun begin(api: SyncPlay) {
        this.api = api
        time.forget()
    }

    /** The WebSocket is there, for the first time or again. The server forgets who was in a group when it breaks. */
    suspend fun connected() {
        connected = true
        val before = mutableGroup.value ?: return
        AppLog.i(TAG, "Back into the group")
        repeat(TRIES) {
            when (join(before.id)) {
                Outcome.JOINED -> return
                Outcome.NO_ANSWER, Outcome.NO_CONNECTION -> delay(TELL_AGAIN_MS)
                Outcome.GONE, Outcome.DENIED -> return over()
            }
        }
        over()
    }

    fun disconnected() {
        connected = false
    }

    /** The profile or the app is left: so is the group. */
    fun end() {
        leaveQuietly()
        api = null
        connected = false
        pending?.cancel()
        pending = null
        forget()
    }

    // --- Groups -------------------------------------------------------------------------------

    /** The groups there are; null when the server did not say. */
    suspend fun groups(): List<GroupInfo>? = quietly("groups") { it.groups() }

    /** A new group with this TV in it. What plays here becomes what the group watches. */
    suspend fun create(name: String): Outcome {
        creating = true
        return try {
            enter { it.create(name) }
        } finally {
            creating = false
        }
    }

    /** Into the group [id], where it is now. */
    suspend fun join(id: String): Outcome = enter { it.join(id) }

    private suspend fun enter(ask: suspend (SyncPlay) -> Unit): Outcome {
        val api = api ?: return Outcome.NO_CONNECTION
        if (!connected) return Outcome.NO_CONNECTION
        val answer = CompletableDeferred<Outcome>()
        pending = answer
        return try {
            ask(api)
            withTimeoutOrNull(ANSWER_MS) { answer.await() } ?: Outcome.NO_ANSWER
        } catch (e: CancellationException) {
            throw e
        } catch (_: ProxyExpiredException) {
            Outcome.NO_ANSWER // the app asks to sign in once more by itself
        } catch (e: Exception) {
            AppLog.w(TAG, "No group: ${e::class.simpleName}")
            Outcome.NO_ANSWER
        } finally {
            if (pending === answer) pending = null
        }
    }

    /** Only this TV; the others watch on. */
    fun leave() {
        AppLog.i(TAG, "Left the group")
        leaveQuietly()
        forget()
    }

    private fun leaveQuietly() {
        val api = api ?: return
        if (mutableGroup.value == null) return
        background.launch {
            try {
                api.leave()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The server notices by itself when the connection closes.
                AppLog.w(TAG, "Goodbye did not arrive: ${e::class.simpleName}")
            }
        }
    }

    private fun over() {
        if (mutableGroup.value == null) return
        AppLog.i(TAG, "The group is over")
        forget()
        mutableEvents.tryEmit(Event.Ended)
    }

    /** What still plays here plays on, for this TV alone. */
    private fun forget() {
        mutableGroup.value = null
        mutableOpening.value = null
        inStep.normalSpeed()
        inStep.clear()
        clockJob?.cancel()
        clockJob = null
        stepper?.cancel()
        stepper = null
        standsAside = false
        sharing = false
        lastQueueAt = 0
        taken?.cancel()
        taken = null
    }

    // --- What plays ---------------------------------------------------------------------------

    /**
     * [player] shows [itemId] on this TV now. When that is what the group watches, it goes where the
     * group is; otherwise the title is started for everybody, with [queue] after it. [more] are
     * titles to follow at the end, asked for once the group has the first one.
     */
    fun attach(player: SteppedPlayer, itemId: String, startMs: Long, queue: List<String>, more: suspend () -> List<String>) {
        inStep.player = player
        shown = Shown(itemId, queue, more)
        val group = mutableGroup.value ?: return
        inStep.normalSpeed()
        mutableOpening.value = null
        if (group.state != GroupState.IDLE && group.current?.itemId == itemId) {
            follow()
        } else {
            share(listOf(itemId) + queue, startMs, more)
        }
        wake()
    }

    fun detach(player: SteppedPlayer) {
        if (inStep.player !== player) return
        inStep.player = null
        shown = null
    }

    /** Where the group is in [itemId], for a player that is about to be made for it; null when it watches something else. */
    fun placeIn(itemId: String): Long? {
        val group = mutableGroup.value ?: return null
        return if (group.state != GroupState.IDLE && group.current?.itemId == itemId) inStep.positionMs else null
    }

    /** What the group watches, on this TV too, after it was left out here. */
    fun watchAlong() {
        val group = mutableGroup.value?.takeIf { it.state != GroupState.IDLE } ?: return
        mutableOpening.value = Opening(group.current ?: return, inStep.positionMs ?: 0, ++openings)
    }

    private fun share(itemIds: List<String>, startMs: Long, more: suspend () -> List<String> = { emptyList() }) {
        val api = api ?: return
        inStep.hold(startMs, answer = false)
        follow()
        sharing = true
        scope.launch {
            try {
                val rest = when {
                    offered(api, itemIds, startMs) -> more()
                    // One of those that follow may be the one somebody must not see.
                    itemIds.size > 1 && offered(api, itemIds.take(1), startMs) -> emptyList()
                    else -> {
                        AppLog.i(TAG, "The group did not take the title")
                        inStep.clear()
                        mutableEvents.tryEmit(Event.NotForEverybody)
                        return@launch
                    }
                }
                sharing = false
                if (rest.isNotEmpty()) api.queue(rest, next = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: ProxyExpiredException) {
                // The app asks to sign in once more by itself.
            } catch (e: Exception) {
                AppLog.w(TAG, "The title did not get to the group: ${e::class.simpleName}")
                if (sharing) alone()
                mutableEvents.tryEmit(Event.NoAnswer)
            } finally {
                sharing = false
            }
        }
    }

    /** The group did not hear of the title: it plays here, and nobody waits for this TV. */
    private fun alone() {
        inStep.clear()
        standAside()
        inStep.player?.play()
    }

    /** The server says nothing at all when it does not take a title; everybody hears of one it took. */
    private suspend fun offered(api: SyncPlay, itemIds: List<String>, startMs: Long): Boolean {
        val answer = CompletableDeferred<Unit>()
        taken = answer
        try {
            api.start(itemIds, startMs)
            return withTimeoutOrNull(TAKEN_MS) { answer.await() } != null
        } finally {
            if (taken === answer) taken = null
        }
    }

    /** The next title of the group's queue; false when there is none. */
    fun next(): Boolean {
        val group = mutableGroup.value ?: return false
        val current = group.current ?: return false
        if (group.next == null) return false
        ask("next") { it.next(current.entryId) }
        return true
    }

    fun previous(): Boolean {
        val group = mutableGroup.value ?: return false
        val current = group.current ?: return false
        if (group.previous == null) return false
        ask("previous") { it.previous(current.entryId) }
        return true
    }

    fun queue(itemIds: List<String>, next: Boolean) = ask("queue") { it.queue(itemIds, next) }

    /** The film ends for everybody; the group stays. */
    fun stopForAll() = ask("stop") { it.stop() }

    /** The title cannot be shown here: nobody waits for this TV until the next one. */
    fun standAside() {
        mutableOpening.value = null
        if (standsAside || mutableGroup.value == null) return
        standsAside = true
        ask("stand aside", quiet = true) { it.waitForMe(false) }
    }

    private fun follow() {
        if (!standsAside) return
        standsAside = false
        ask("follow", quiet = true) { it.waitForMe(true) }
    }

    // --- What the server says -----------------------------------------------------------------

    /** Messages one by one, in the server's order. */
    suspend fun handle(message: GroupMessage) {
        when (message) {
            is GroupMessage.Joined -> joined(message.group)
            GroupMessage.Left -> over()
            GroupMessage.Gone -> pending?.complete(Outcome.GONE)
            GroupMessage.Denied -> pending?.complete(Outcome.DENIED)
            is GroupMessage.MemberJoined -> {
                change { it.copy(members = (it.members + message.name).distinct(), others = it.others + 1) }
                members(Event.MemberJoined(message.name))
            }
            is GroupMessage.MemberLeft -> {
                change { it.copy(others = (it.others - 1).coerceAtLeast(0)) }
                members(Event.MemberLeft(message.name))
            }
            is GroupMessage.State -> change { it.copy(state = message.state) }
            is GroupMessage.Queue -> queue(message)
            is GroupMessage.Command -> command(message)
        }
    }

    private fun change(change: (Group) -> Group) = mutableGroup.update { it?.let(change) }

    /** Somebody may be there with two devices, so the server is asked who is left. */
    private fun members(event: Event) {
        val id = mutableGroup.value?.id ?: return
        mutableEvents.tryEmit(event)
        scope.launch {
            val now = quietly("members") { it.group(id) }
            when {
                now != null -> change { if (it.id == id) it.copy(members = now.members) else it }
                event is Event.MemberLeft -> change { if (it.id == id) it.copy(members = it.members - event.name) else it }
            }
        }
    }

    private suspend fun joined(info: GroupInfo) {
        val again = mutableGroup.value?.takeIf { it.id == info.id }
        if (again == null) forget()
        lastQueueAt = 0
        // A group that was there before has somebody else in it: an empty one is gone.
        val others = if (creating) 0 else (info.members.size - 1).coerceAtLeast(1)
        mutableGroup.value = Group(info.id, info.name, info.members, info.state, again?.items.orEmpty(), again?.index ?: -1, others)
        AppLog.i(TAG, if (again == null) "In a group of ${info.members.size}" else "In the group again")
        // What plays here becomes what the group watches, unless it watches something already.
        // Decided now: whatever is opened while the clock is asked shares itself.
        val mine = shown.takeIf { again == null && (creating || info.state == GroupState.IDLE) && inStep.player?.ended == false }
        pending?.complete(Outcome.JOINED)
        val api = api ?: return
        // Before anything that names a moment: what time is it there?
        quietly("time") { time.measure(it::time) }
        watchClock(api)
        val player = inStep.player
        if (mine != null && mine === shown && player != null && !sharing) {
            inStep.normalSpeed()
            share(listOf(mine.itemId) + mine.queue, player.positionMs, mine.more)
            wake()
        }
    }

    private fun watchClock(api: SyncPlay) {
        clockJob?.cancel()
        clockJob = scope.launch {
            var asked = 0
            while (true) {
                quietly("ping") { api.ping(time.pingMs) }
                delay(if (asked++ < QUICK_LOOKS) QUICK_LOOK_MS else LOOK_MS)
                quietly("time") { time.measure(api::time) }
            }
        }
    }

    private fun queue(update: GroupMessage.Queue) {
        val before = mutableGroup.value ?: return
        if (update.changedAtMs < lastQueueAt) return
        lastQueueAt = update.changedAtMs
        change { it.copy(items = update.items, index = update.index) }
        val current = update.current ?: return
        taken?.complete(Unit)
        if (!update.begins && current.entryId == before.current?.entryId) return
        change { it.copy(state = GroupState.WAITING) }
        inStep.hold(update.startMs, answer = true)
        if (inStep.player?.ended == false && shown?.itemId == current.itemId) {
            mutableOpening.value = null
        } else {
            // What plays here now is not what the group is about any more.
            inStep.player?.pause()
            inStep.player = null
            shown = null
            mutableOpening.value = Opening(current, update.startMs, ++openings)
        }
        follow()
        wake()
    }

    private fun command(command: GroupMessage.Command) {
        val group = mutableGroup.value ?: return
        if (command.action == GroupMessage.Action.STOP) {
            // To somebody who just joined an idle group with a film of their own it does not apply.
            if (sharing) return
            val played = group.state != GroupState.IDLE
            change { it.copy(state = GroupState.IDLE) }
            inStep.clear()
            mutableOpening.value = null
            if (played && inStep.player != null) mutableEvents.tryEmit(Event.Stopped)
            return
        }
        if (command.entryId != group.current?.entryId) return
        when (command.action) {
            GroupMessage.Action.PLAY -> {
                change { it.copy(state = GroupState.PLAYING) }
                // Without the server's time: now.
                inStep.run(if (time.known) command.atMs else time.now(), command.positionMs)
            }
            GroupMessage.Action.PAUSE -> {
                // Somebody joined or loads. When it is a pause, the server says so next.
                change { if (it.state == GroupState.PLAYING) it.copy(state = GroupState.WAITING) else it }
                inStep.hold(command.positionMs, answer = false)
            }
            GroupMessage.Action.SEEK -> inStep.hold(command.positionMs, answer = true)
            GroupMessage.Action.STOP -> Unit
        }
        wake()
    }

    /** Something changed: look at the player now, not at the next tick. */
    private fun wake() {
        stepper?.cancel()
        if (mutableGroup.value == null) return
        stepper = scope.launch {
            while (true) {
                val wait = if (standsAside) InStep.TICK_MS else inStep.step()
                delay(wait)
            }
        }
    }

    // --- Requests -----------------------------------------------------------------------------

    private fun report(what: String, again: Boolean = false, send: suspend (SyncPlay, String) -> Unit) {
        val api = api ?: return
        val entry = mutableGroup.value?.current?.entryId ?: return
        scope.launch {
            try {
                send(api, entry)
            } catch (e: CancellationException) {
                throw e
            } catch (_: ProxyExpiredException) {
                // The app asks to sign in once more by itself; afterwards it joins again.
            } catch (e: Exception) {
                AppLog.w(TAG, "Not told ($what): ${e::class.simpleName}")
                if (!again) return@launch
                delay(TELL_AGAIN_MS)
                if (mutableGroup.value?.current?.entryId == entry) inStep.tellAgain()
            }
        }
    }

    private fun ask(what: String, quiet: Boolean = false, request: suspend (SyncPlay) -> Unit) {
        val api = api ?: return
        scope.launch {
            try {
                request(api)
            } catch (e: CancellationException) {
                throw e
            } catch (_: ProxyExpiredException) {
                // The app asks to sign in once more by itself.
            } catch (e: Exception) {
                AppLog.w(TAG, "Request failed ($what): ${e::class.simpleName}")
                if (!quiet) mutableEvents.tryEmit(Event.NoAnswer)
            }
        }
    }

    private suspend fun <T> quietly(what: String, request: suspend (SyncPlay) -> T): T? {
        val api = api ?: return null
        return try {
            request(api)
        } catch (e: CancellationException) {
            throw e
        } catch (_: ProxyExpiredException) {
            null
        } catch (e: Exception) {
            AppLog.w(TAG, "No answer ($what): ${e::class.simpleName}")
            null
        }
    }

    private companion object {
        const val TAG = "Together"

        /** How long joining may take, and how long the group has to take a title. */
        const val ANSWER_MS = 10_000L
        const val TAKEN_MS = 2_500L
        const val TELL_AGAIN_MS = 2_000L
        const val TRIES = 3

        /** The clock is asked a few times at once, then now and then. */
        const val QUICK_LOOKS = 4
        const val QUICK_LOOK_MS = 700L
        const val LOOK_MS = 45_000L
    }
}
