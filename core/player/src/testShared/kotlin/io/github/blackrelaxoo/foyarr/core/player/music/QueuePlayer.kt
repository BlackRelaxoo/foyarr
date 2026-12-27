package io.github.blackrelaxoo.foyarr.core.player.music

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** A player that keeps a queue and a position but makes no sound; time passes only with [playFor]. */
@UnstableApi
class QueuePlayer(
    /** Every song fails while it loads. */
    private val broken: Boolean = false,
) : SimpleBasePlayer(Looper.getMainLooper()) {
    val items = mutableListOf<MediaItem>()
    var released = false
        private set
    private val uids = mutableListOf<Any>()
    private var index = 0
    private var position = 0L
    private var ready = false
    private var ended = false
    private var play = false
    private var repeat = Player.REPEAT_MODE_OFF
    private var error: PlaybackException? = null
    private var jumped = false

    /** Every song lasts this long. */
    val lengthMs = 180_000L

    override fun getState(): State = State.Builder()
        .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
        .setPlaylist(items.mapIndexed { i, item -> MediaItemData.Builder(uids[i]).setMediaItem(item).setDurationUs(lengthMs * 1_000).setIsSeekable(true).build() })
        .setCurrentMediaItemIndex(if (items.isEmpty()) 0 else index)
        .setContentPositionMs(PositionSupplier.getConstant(position))
        .setPlayWhenReady(play, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        .setPlaybackState(if (ended || (ready && items.isEmpty())) Player.STATE_ENDED else if (ready) Player.STATE_READY else Player.STATE_IDLE)
        .setPlayerError(error)
        .setRepeatMode(repeat)
        .apply {
            if (jumped) setPositionDiscontinuity(Player.DISCONTINUITY_REASON_AUTO_TRANSITION, position)
            jumped = false
        }
        .build()

    /** The song plays on by [ms], into the next one at its end. */
    fun playFor(ms: Long) {
        check(play && ready) { "not playing" }
        position = (position + ms).coerceAtMost(lengthMs)
        invalidateState()
        if (position >= lengthMs) {
            when {
                repeat == Player.REPEAT_MODE_ONE -> next(index)
                index + 1 < items.size -> next(index + 1)
                repeat == Player.REPEAT_MODE_ALL -> next(0)
                else -> ended = true
            }
        }
        invalidateState()
    }

    private fun next(to: Int) {
        position = 0
        index = to
        jumped = true
    }

    fun fail(code: Int, cause: Throwable? = null) {
        error = PlaybackException("test", cause, code)
        ready = false
        invalidateState()
    }

    private fun done(): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handlePrepare() = done().also {
        error = if (broken) PlaybackException("test", null, PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED) else null
        ready = !broken
    }
    override fun handleSetPlayWhenReady(playWhenReady: Boolean) = done().also { play = playWhenReady }
    override fun handleSetRepeatMode(repeatMode: Int) = done().also { repeat = repeatMode }
    override fun handleStop() = done().also { ready = false }
    override fun handleRelease() = done().also { released = true }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int) = done().also {
        index = mediaItemIndex
        position = positionMs.coerceAtLeast(0)
        ended = false
    }

    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) = done().also {
        items.clear()
        uids.clear()
        items += mediaItems
        uids.addAll(mediaItems.map { Any() })
        index = startIndex.coerceAtLeast(0)
        position = startPositionMs.coerceAtLeast(0)
        ended = false
    }

    override fun handleAddMediaItems(index: Int, mediaItems: List<MediaItem>) = done().also {
        items.addAll(index, mediaItems)
        uids.addAll(index, mediaItems.map { Any() })
        if (index <= this.index) this.index += mediaItems.size
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int) = done().also {
        repeat(toIndex - fromIndex) {
            items.removeAt(fromIndex)
            uids.removeAt(fromIndex)
        }
        when {
            index >= toIndex -> index -= toIndex - fromIndex
            index >= fromIndex -> {
                index = fromIndex.coerceAtMost((items.size - 1).coerceAtLeast(0))
                position = 0
            }
        }
    }

    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int) = done().also {
        val current = uids[index]
        val moved = items.subList(fromIndex, toIndex).toList()
        val ids = uids.subList(fromIndex, toIndex).toList()
        repeat(toIndex - fromIndex) { items.removeAt(fromIndex); uids.removeAt(fromIndex) }
        items.addAll(newIndex, moved)
        uids.addAll(newIndex, ids)
        index = uids.indexOf(current)
    }

    override fun handleReplaceMediaItems(fromIndex: Int, toIndex: Int, mediaItems: List<MediaItem>) = done().also {
        mediaItems.forEachIndexed { i, item -> items[fromIndex + i] = item }
    }
}
