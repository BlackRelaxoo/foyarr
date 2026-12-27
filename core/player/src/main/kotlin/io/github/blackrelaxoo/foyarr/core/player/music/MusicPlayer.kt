package io.github.blackrelaxoo.foyarr.core.player.music

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.proxyChallenge
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.music.Song
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.player.PlaybackApi
import io.github.blackrelaxoo.foyarr.core.player.PlaybackReporter
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A song in the queue; the same song may be in it twice, so each place has its own [uid]. */
data class QueueEntry(val uid: Long, val song: Song)

enum class RepeatMode { OFF, ALL, ONE }

data class MusicState(
    /** In the order it plays, also when shuffled. */
    val queue: List<QueueEntry> = emptyList(),
    val index: Int = 0,
    /** Playing or about to; false when paused. */
    val playing: Boolean = false,
    val loading: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val problem: Problem? = null,
) {
    /** [EXPIRED]: the proxy wants a new sign-in; the song waits where it is. */
    enum class Problem { NETWORK, UNPLAYABLE, EXPIRED }

    val current: Song? get() = queue.getOrNull(index)?.song
    val active: Boolean get() = queue.isNotEmpty()
}

/** Whose music it is: where the songs come from and where the reports go. */
class MusicSource(val profileId: String, val api: PlaybackApi, val streams: MusicStreams)

/**
 * The music of the whole app: one queue that plays on while screens change, films excepted, and in
 * the background as long as the TV allows it. All calls on the main thread. [scope] is the app's
 * main thread, [reportScope] sends the reports.
 */
@OptIn(UnstableApi::class)
class MusicPlayer(
    /** Made with the first song, for the source that plays. */
    private val createPlayer: (MusicSource) -> Player,
    private val scope: CoroutineScope,
    private val reportScope: CoroutineScope,
    private val retryDelaysMs: List<Long> = listOf(1_000, 4_000, 10_000),
    private val random: Random = Random.Default,
) {
    private val mutableState = MutableStateFlow(MusicState())
    val state: StateFlow<MusicState> = mutableState.asStateFlow()

    var player: Player? = null
        private set
    var source: MusicSource? = null
        private set

    private var nextUid = 0L

    /** The queue as it was put together, to return to when shuffle is switched off. */
    private var original: List<QueueEntry> = emptyList()

    /** Songs this TV could not play as they are after all: the server converts them. */
    private val converted = mutableSetOf<String>()
    private var reporter: PlaybackReporter? = null
    private var reportedUid: Long? = null

    /** The reports of the song before, to send those of the next one after them. */
    private var lastReport: Job? = null

    /** Where the song that just ended was, for its stop report; null while it plays. */
    private var endedAtMs: Long? = null
    private var retry: Job? = null
    private var retries = 0
    private var failuresInARow = 0

    val positionMs: Long get() = player?.currentPosition?.coerceAtLeast(0) ?: 0
    val durationMs: Long get() = player?.duration?.takeIf { it != C.TIME_UNSET && it > 0 } ?: state.value.current?.durationMs ?: 0

    private val listener = object : Player.Listener {
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (oldPosition.mediaItemIndex != newPosition.mediaItemIndex || reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION || reason == Player.DISCONTINUITY_REASON_REMOVE) {
                endedAtMs = oldPosition.positionMs
            } else if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                reporter?.seeked()
            }
        }

        override fun onEvents(player: Player, events: Player.Events) = sync()

        override fun onPlayerError(error: PlaybackException) = failed(error)
    }

    /** Plays [songs] from [start]; what was queued before is gone. */
    fun play(source: MusicSource, songs: List<Song>, start: Int = 0, shuffle: Boolean = false) {
        if (songs.isEmpty()) return
        endReport()
        val player = playerFor(source)
        val entries = songs.map(::entry)
        original = entries
        val first = start.coerceIn(entries.indices)
        val queue = if (shuffle) listOf(entries[first]) + (entries - entries[first]).shuffled(random) else entries
        failuresInARow = 0
        fresh()
        mutableState.update { MusicState(queue = queue, index = if (shuffle) 0 else first, playing = true, loading = true, shuffle = shuffle, repeat = it.repeat) }
        player.setMediaItems(queue.map(::item), if (shuffle) 0 else first, 0)
        player.prepare()
        player.play()
    }

    fun playNext(source: MusicSource, songs: List<Song>) = insert(source, songs, state.value.index + 1)
    fun addToQueue(source: MusicSource, songs: List<Song>) = insert(source, songs, state.value.queue.size)

    private fun insert(source: MusicSource, songs: List<Song>, at: Int) {
        val player = player
        if (player == null || !state.value.active || this.source?.profileId != source.profileId) return play(source, songs)
        val entries = songs.map(::entry)
        val current = state.value.queue.getOrNull(state.value.index)
        original = if (at == state.value.queue.size) original + entries else original.toMutableList().apply { addAll(indexOf(current) + 1, entries) }
        mutableState.update { it.copy(queue = it.queue.toMutableList().apply { addAll(at, entries) }) }
        player.addMediaItems(at, entries.map(::item))
    }

    fun toggle() = if (state.value.playing) pause() else resume()

    fun pause() {
        retry?.cancel()
        player?.pause()
    }

    /** Also after an error, and from the start when the queue had ended. */
    fun resume() {
        val player = player ?: return
        fresh()
        mutableState.update { it.copy(problem = null) }
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0, 0)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    /** After "Sign in once more": the song goes on by itself if the sign-in stopped it. */
    fun signedInAgain() {
        if (state.value.problem == MusicState.Problem.EXPIRED) resume()
    }

    fun next() = step(1)

    /** The song before, or the beginning of this one when it has played for a moment. */
    fun previous() {
        if (positionMs > RESTART_AFTER_MS || state.value.queue.size == 1) seekTo(0) else step(-1)
    }

    private fun step(by: Int) {
        val queue = state.value.queue
        if (queue.isEmpty()) return
        val to = state.value.index + by
        when {
            to in queue.indices -> jumpTo(to)
            state.value.repeat == RepeatMode.ALL -> jumpTo(to.mod(queue.size))
            by < 0 -> seekTo(0)
        }
    }

    fun jumpTo(index: Int) {
        val player = player ?: return
        if (index !in state.value.queue.indices) return
        fresh()
        mutableState.update { it.copy(problem = null) }
        player.seekTo(index, 0)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs.coerceIn(0, durationMs.coerceAtLeast(0)))
    }

    fun remove(uid: Long) {
        val index = state.value.queue.indexOfFirst { it.uid == uid }
        if (index < 0) return
        if (state.value.queue.size == 1) return stop()
        original = original.filter { it.uid != uid }
        mutableState.update { it.copy(queue = it.queue.filter { entry -> entry.uid != uid }, index = if (index < it.index) it.index - 1 else it.index.coerceAtMost(it.queue.size - 2)) }
        player?.removeMediaItem(index)
    }

    fun move(uid: Long, by: Int) {
        val from = state.value.queue.indexOfFirst { it.uid == uid }
        val to = from + by
        if (from < 0 || to !in state.value.queue.indices) return
        val current = state.value.queue.getOrNull(state.value.index)
        val queue = state.value.queue.toMutableList().apply { add(to, removeAt(from)) }
        if (!state.value.shuffle) original = queue
        mutableState.update { it.copy(queue = queue, index = queue.indexOf(current).coerceAtLeast(0)) }
        player?.moveMediaItem(from, to)
    }

    /** The song goes on; what comes after it is mixed, or back in its own order. */
    fun setShuffle(on: Boolean) {
        val player = player ?: return
        val current = state.value.queue.getOrNull(state.value.index) ?: return
        if (on == state.value.shuffle) return
        val queue = if (on) listOf(current) + original.filter { it != current }.shuffled(random) else original
        val index = queue.indexOf(current).coerceAtLeast(0)
        val at = state.value.index
        mutableState.update { it.copy(queue = queue, index = index, shuffle = on) }
        // Around the current song, which is not touched and so does not stutter.
        if (at + 1 < player.mediaItemCount) player.removeMediaItems(at + 1, player.mediaItemCount)
        if (at > 0) player.removeMediaItems(0, at)
        if (index + 1 < queue.size) player.addMediaItems(1, queue.drop(index + 1).map(::item))
        if (index > 0) player.addMediaItems(0, queue.take(index).map(::item))
    }

    fun setRepeat(mode: RepeatMode) {
        mutableState.update { it.copy(repeat = mode) }
        player?.repeatMode = mode.media3()
    }

    fun setFavorite(songId: String, favorite: Boolean) {
        fun List<QueueEntry>.mark() = map { if (it.song.id == songId) it.copy(song = it.song.copy(favorite = favorite)) else it }
        original = original.mark()
        mutableState.update { it.copy(queue = it.queue.mark()) }
    }

    /** Ends the music and empties the queue. */
    fun stop() {
        endReport()
        fresh()
        original = emptyList()
        converted.clear()
        player?.run {
            removeListener(listener)
            release()
        }
        player = null
        source = null
        mutableState.update { MusicState(repeat = it.repeat) }
    }

    private fun playerFor(new: MusicSource): Player {
        // Another profile: its own token and its own reports.
        if (source != null && source?.profileId != new.profileId) stop()
        player?.let { return it }
        source = new
        return createPlayer(new).also {
            player = it
            it.repeatMode = state.value.repeat.media3()
            it.addListener(listener)
        }
    }

    private fun entry(song: Song) = QueueEntry(nextUid++, song)
    private fun mustConvert(song: Song) = song.id in converted || source?.streams?.direct(song) == false
    private fun item(entry: QueueEntry) = source!!.streams.mediaItem(entry.song, mustConvert(entry.song), entry.uid)

    private fun fresh() {
        retry?.cancel()
        retry = null
        retries = 0
    }

    /** What the player says now, for the screens and the server. */
    private fun sync() {
        val player = player ?: return
        val uid = player.currentMediaItem?.localConfiguration?.tag as? Long
        val index = state.value.queue.indexOfFirst { it.uid == uid }
        if (index < 0) return
        val waiting = retry?.isActive == true
        val playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED && (player.playbackState != Player.STATE_IDLE || waiting)
        mutableState.update { it.copy(index = index, playing = playing, loading = playing && player.playbackState != Player.STATE_READY) }
        if (reportedUid != uid || (reporter != null && endedAtMs != null)) endReport()
        endedAtMs = null
        if (player.playbackState == Player.STATE_ENDED) return endReport()
        if (player.playbackState != Player.STATE_READY) return
        retries = 0
        failuresInARow = 0
        // Play may also come from the remote or the media session, past [resume].
        if (playing) mutableState.update { it.copy(problem = null) }
        val source = source ?: return
        if (reporter == null && player.playWhenReady) {
            val song = state.value.queue[index].song
            reportedUid = uid
            reporter = PlaybackReporter(
                source.api, source.streams.report(song, mustConvert(song)), scope, reportScope,
                position = { endedAtMs ?: positionMs },
                paused = { this.player?.playWhenReady != true },
                after = lastReport,
            ).also {
                it.started()
                lastReport = it.done
            }
            wasPlaying = true
        } else if (reporter != null && wasPlaying != player.playWhenReady) {
            wasPlaying = player.playWhenReady
            reporter?.pauseChanged()
        }
    }

    private var wasPlaying = false

    private fun endReport() {
        reporter?.stopped()
        reporter = null
        reportedUid = null
    }

    private fun failed(error: PlaybackException) {
        val player = player ?: return
        val entry = state.value.queue.getOrNull(player.currentMediaItemIndex) ?: return
        if (error.proxyChallenge() || generateSequence<Throwable>(error) { it.cause }.any { it is ProxyExpiredException }) {
            AppLog.i(TAG, "Music waits for the sign-in")
            reporter?.abandon()
            reporter = null
            reportedUid = null
            fresh()
            player.pause()
            mutableState.update { it.copy(playing = false, loading = false, problem = MusicState.Problem.EXPIRED) }
            return
        }
        AppLog.w(TAG, "Song failed: ${error.errorCodeName}")
        val network = error.errorCode in NETWORK_ERRORS
        val at = positionMs
        when {
            network && retries < retryDelaysMs.size -> {
                val wait = retryDelaysMs[retries++]
                retry = scope.launch {
                    delay(wait)
                    retry = null
                    player.prepare()
                }
                mutableState.update { it.copy(loading = true, playing = player.playWhenReady) }
            }
            network -> giveUp(MusicState.Problem.NETWORK)
            // The TV said it can play this, but it cannot: the server converts it from now on.
            !mustConvert(entry.song) -> {
                converted += entry.song.id
                val index = player.currentMediaItemIndex
                player.replaceMediaItem(index, item(entry))
                player.seekTo(index, at)
                player.prepare()
            }
            // A broken file must not end the album, but a server that breaks every song must not be asked forever.
            ++failuresInARow < MAX_FAILURES && player.currentMediaItemIndex + 1 < state.value.queue.size -> {
                player.seekTo(player.currentMediaItemIndex + 1, 0)
                player.prepare()
            }
            else -> giveUp(MusicState.Problem.UNPLAYABLE)
        }
    }

    private fun giveUp(problem: MusicState.Problem) {
        endReport()
        fresh()
        player?.pause()
        mutableState.update { it.copy(playing = false, loading = false, problem = problem) }
    }

    private fun RepeatMode.media3() = when (this) {
        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
    }

    private companion object {
        const val TAG = "Music"
        const val RESTART_AFTER_MS = 4_000L
        const val MAX_FAILURES = 3
        val NETWORK_ERRORS = setOf(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, PlaybackException.ERROR_CODE_TIMEOUT,
        )
    }
}
