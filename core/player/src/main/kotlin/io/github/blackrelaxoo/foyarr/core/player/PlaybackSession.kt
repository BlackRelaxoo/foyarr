package io.github.blackrelaxoo.foyarr.core.player

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.proxyChallenge
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.settings.TrackChoice
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.player.together.Steering
import io.github.blackrelaxoo.foyarr.core.player.together.SteppedPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Highest bitrates in bits per second at home and away; null for no limit. */
data class BitrateLimits(
    val home: Int?,
    val away: Int?,
    /** What a tight connection allowed a moment ago; the start is no higher than this (W7). */
    val awayNow: Int? = null,
) {
    /** Where playback starts. */
    fun start(onHomeNetwork: Boolean): Int? = if (onHomeNetwork) home else listOfNotNull(away, awayNow).minOrNull()
}

/** Subtitle formats the player shows itself; off means the server burns them in. */
data class SubtitleSupport(val pgs: Boolean = true, val ass: Boolean = true)

/**
 * One film from PlaybackInfo to the stop report: asks the server, plays, reports, and handles the
 * end, errors and an expired proxy session. Also switches tracks (in the player when it can, by
 * asking the server again when it must), and loads the extras: chapters, segments, trickplay and
 * the next episode. Lives on the main thread with [player]; reports go out on [reportScope], which
 * must outlive the screen. The player screen is a thin layer on top.
 */
class PlaybackSession(
    val player: ExoPlayer,
    private val api: PlaybackApi,
    private val capabilities: () -> DeviceCapabilities,
    private val scope: CoroutineScope,
    private val reportScope: CoroutineScope,
    private val progressIntervalMs: Long = 10_000,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    /** The remembered audio and subtitle choice of a series. */
    private val trackChoice: (seriesId: String) -> TrackChoice? = { null },
    private val bitrateLimits: () -> BitrateLimits = { BitrateLimits(null, null) },
    private val subtitleSupport: () -> SubtitleSupport = { SubtitleSupport() },
    val subtitleDelay: SubtitleDelay = SubtitleDelay(),
    soundFromServer: Boolean = false,
    /** Away from home, lower the quality before playback stops to load (W7). */
    private val adaptAway: () -> Boolean = { false },
    /** The limit [adaptAway] chose; null once it is back at the usual one. */
    private val onAdapted: (Int?) -> Unit = {},
    /** What to suggest after a film (W21); null for nothing. */
    private val afterFilm: suspend (itemId: String) -> NextEpisode? = { null },
    /**
     * Watching together: where what the person does goes instead of to the player. The group then
     * moves everybody's player through [stepped], and also begins the film. Null: only this player.
     */
    private val steering: () -> Steering? = { null },
) {
    sealed interface State {
        data object Loading : State
        data class Playing(val stream: PlaybackStream) : State
        data class Failed(val reason: Failure) : State
        data object Ended : State

        /** The proxy session expired at [positionMs]; nothing more is sent to the server. */
        data class Expired(val positionMs: Long) : State
        data object Stopped : State
    }

    enum class Failure { UNAVAILABLE, NETWORK, PLAYER }

    private val mutableState = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = mutableState.asStateFlow()

    /** Milliseconds from [start] to the first picture, null until it is on screen. */
    private val mutableFirstPicture = MutableStateFlow<Long?>(null)
    val firstPictureMs: StateFlow<Long?> = mutableFirstPicture.asStateFlow()

    private val mutableExtras = MutableStateFlow(PlaybackExtras.NONE)
    val extras: StateFlow<PlaybackExtras> = mutableExtras.asStateFlow()

    /** The subtitle lines (text or pictures) to draw now; the app draws them itself. */
    private val mutableCues = MutableStateFlow<List<Cue>>(emptyList())
    val cues: StateFlow<List<Cue>> = mutableCues.asStateFlow()

    /** True when the server is in the local network; decides which quality limit applies. */
    var onHomeNetwork: Boolean = false
        private set

    private var reporter: PlaybackReporter? = null
    private var opening: Job? = null
    private var startedAt = 0L
    private var released = false
    private var startPositionMs = 0L
    private var itemId = ""
    private var options = PlayOptions()
    private var tracksPending = false
    private var live = false

    /** A channel being opened. The server takes a tuner for it, so an answer nobody waits for is given back. */
    private var tuning: Deferred<Result<ResolvedStream>>? = null

    private suspend fun tune(block: suspend () -> ResolvedStream): ResolvedStream {
        val answer = reportScope.async { runCatching { block() } }
        tuning = answer
        val result = answer.await()
        tuning = null
        return result.getOrThrow()
    }

    private fun giveBack(): Job? {
        val answer = tuning ?: return null
        tuning = null
        return reportScope.launch { answer.await().getOrNull()?.let { api.closeLive(it.stream) } }
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_ENDED -> {
                    reporter?.stopped()
                    // A channel never ends by itself: its stream broke off.
                    mutableState.value = if (live) State.Failed(Failure.NETWORK) else State.Ended
                }
                else -> Unit
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            reporter?.pauseChanged()
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            guard.reset()
            if (reason == Player.DISCONTINUITY_REASON_SEEK) reporter?.seeked()
        }

        override fun onRenderedFirstFrame() {
            if (mutableFirstPicture.value != null) return
            val ms = clock() - startedAt
            mutableFirstPicture.value = ms
            val stream = (state.value as? State.Playing)?.stream
            AppLog.i(TAG, "First picture after $ms ms (${stream?.info?.delivery}, ${stream?.info?.videoCodec})")
        }

        override fun onTracksChanged(tracks: Tracks) {
            val stream = (state.value as? State.Playing)?.stream ?: return
            if (tracksPending && !tracks.isEmpty) {
                tracksPending = false
                applyTracks(stream)
            }
        }

        override fun onCues(cueGroup: CueGroup) {
            mutableCues.value = cueGroup.cues
        }

        override fun onPlayerError(error: PlaybackException) {
            if (error.proxyChallenge()) {
                proxyExpired()
            } else {
                AppLog.w(TAG, "Playback failed: ${error.errorCodeName}")
                reporter?.stopped()
                mutableState.value = State.Failed(Failure.PLAYER)
            }
        }
    }

    init {
        player.addListener(listener)
    }

    /** "No sound?" (W9): the server converts the sound to stereo AAC; kept for the next episodes by the caller. */
    var soundFromServer: Boolean = soundFromServer
        private set

    private fun effectiveCapabilities(): DeviceCapabilities = capabilities().let { if (soundFromServer) it.soundFromServer() else it }

    private val resolver = StreamResolver(api, ::effectiveCapabilities, bitrateLimits, subtitleSupport, trackChoice)

    /**
     * Asks the server how to play [itemId] and starts at [startMs]. Without chosen tracks, an
     * episode gets the tracks remembered for its series, otherwise Jellyfin's defaults (the
     * user's language preferences). The quality limit depends on home or away. [prepared]: the
     * answers fetched ahead while the episode before ended ([NextPreload]); used when they fit.
     */
    fun start(
        itemId: String,
        startMs: Long,
        options: PlayOptions = PlayOptions(),
        queue: List<String> = emptyList(),
        prepared: ResolvedStream? = null,
        /** A TV or radio channel. */
        live: Boolean = false,
        /** The channel before: its tuner is given back first, for servers with only one. */
        after: Job? = null,
    ) {
        this.live = live
        startedAt = clock()
        startPositionMs = startMs
        this.itemId = itemId
        queued = queue.firstOrNull()
        opening = scope.launch {
            val resolved = try {
                if (live) {
                    withTimeoutOrNull(TUNER_WAIT_MS) { after?.join() }
                    tune { resolver.resolve(itemId, 0, options) }
                } else {
                    prepared?.takeIf { it.stream.itemId == itemId && startMs == 0L && options == PlayOptions() } ?: resolver.resolve(itemId, startMs, options)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: ProxyExpiredException) {
                expire(startMs)
                return@launch
            } catch (e: PlaybackUnavailableException) {
                AppLog.w(TAG, "No playable stream: ${e.reason}")
                mutableState.value = State.Failed(Failure.UNAVAILABLE)
                return@launch
            } catch (e: Exception) {
                AppLog.w(TAG, "PlaybackInfo failed: ${e::class.simpleName}")
                mutableState.value = State.Failed(Failure.NETWORK)
                return@launch
            }
            onHomeNetwork = resolved.onHomeNetwork
            // What another device put next while this was loading stays shown.
            mutableExtras.update { before -> resolved.extras.copy(next = before.next?.takeIf { it.itemId == queued }) }
            this@PlaybackSession.options = resolved.options
            if (released) return@launch
            AppLog.i(TAG, "PlaybackInfo after ${clock() - startedAt} ms" + if (resolved === prepared) " (fetched ahead)" else "")
            play(resolved.stream, startMs)
            if (live) return@launch
            if (!onHomeNetwork) watchConnection()
            loadLater(itemId, resolved.extras.seriesId, resolved.extras.movie)
        }
    }

    /** The person chose a quality for this title; nothing changes it then. */
    private var qualityByHand = options.maxBitrate != null
    private val guard = QualityGuard()
    private var watching: Job? = null

    /** W7: once a second, whether the connection still carries the stream. Only away from home. */
    private fun watchConnection() {
        watching?.cancel()
        watching = scope.launch {
            while (!released) {
                delay(QualityGuard.EVERY_MS)
                val stream = (state.value as? State.Playing)?.stream ?: continue
                if (qualityByHand || !adaptAway() || mutableFirstPicture.value == null || opening?.isActive == true) {
                    guard.reset()
                    continue
                }
                val bitrate = listOfNotNull(if (stream.info.delivery == Delivery.TRANSCODE) stream.info.maxBitrate else stream.info.bitrate, options.maxBitrate).minOrNull() ?: continue
                val usual = bitrateLimits().away
                val sample = QualityGuard.Sample(clock(), player.currentPosition, player.bufferedPosition, player.isLoading, player.playWhenReady, speed)
                val limit = guard.next(sample, bitrate, usual, source = stream.info.bitrate) ?: continue
                AppLog.i(TAG, "Quality for this connection: ${bitrate / 1000} to ${limit.bitsPerSecond?.div(1000) ?: "no limit"} kbit/s")
                onAdapted(limit.bitsPerSecond.takeIf { it != usual })
                options = options.copy(maxBitrate = limit.bitsPerSecond)
                reopen()
            }
        }
    }

    private fun play(stream: PlaybackStream, startMs: Long) {
        forgetReplay()
        guard.reset()
        reporter = PlaybackReporter(api, stream, scope, reportScope, { player.currentPosition }, { !player.playWhenReady }, progressIntervalMs)
        mutableState.value = State.Playing(stream)
        tracksPending = true
        mutableCues.value = emptyList()
        // A channel starts where it is now.
        if (stream.live) player.setMediaItem(FoyarrPlayer.mediaItem(stream)) else player.setMediaItem(FoyarrPlayer.mediaItem(stream), startMs)
        player.prepare()
        player.playWhenReady = steering() == null
        // Reported now, not when the player is ready: the first picture often comes earlier,
        // and a stop without a start would lose the position.
        reporter?.started()
    }

    /**
     * Segments and what comes next are not needed for the first picture. Next is the first of
     * the queue (a collection, a shuffled series, or what someone added from another device),
     * otherwise the series' next episode, or after a [film] a suggestion.
     */
    private fun loadLater(itemId: String, seriesId: String?, film: Boolean) {
        scope.launch {
            try {
                val segments = withContext(Dispatchers.IO) { api.segments(itemId) }
                mutableExtras.update { it.copy(segments = segments) }
                val waiting = queued
                val next = if (waiting != null) {
                    named(waiting)
                } else if (seriesId != null) {
                    withContext(Dispatchers.IO) { api.nextEpisode(itemId, seriesId) }
                } else if (film) {
                    withContext(Dispatchers.IO) { afterFilm(itemId) }
                } else {
                    null
                }
                // Meanwhile something else may have been queued; [setNext] shows that itself.
                if (waiting == queued) mutableExtras.update { it.copy(next = next) }
                if (seriesId != null) {
                    val previous = withContext(Dispatchers.IO) { api.previousEpisode(itemId, seriesId) }
                    mutableExtras.update { it.copy(previous = previous) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: ProxyExpiredException) {
                proxyExpired()
            }
        }
    }

    /** What was queued to follow; null when the series or a suggestion decides. */
    @Volatile private var queued: String? = null

    private suspend fun named(itemId: String): NextEpisode =
        withContext(Dispatchers.IO) { api.extras(itemId) }.let { NextEpisode(itemId, it.name.orEmpty(), it.season, it.episode, it.artwork) }

    /** [itemId] follows after this title, whatever was to come before. */
    fun setNext(itemId: String) {
        if (released || live) return
        queued = itemId
        scope.launch {
            try {
                val next = named(itemId)
                if (queued == itemId) mutableExtras.update { it.copy(next = next) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: ProxyExpiredException) {
                proxyExpired()
            }
        }
    }

    fun togglePause() {
        steering()?.let { return it.togglePause() }
        if (state.value is State.Playing) player.playWhenReady = !player.playWhenReady
    }

    fun resume() {
        steering()?.let { return it.resume() }
        if (state.value is State.Playing) player.playWhenReady = true
    }

    fun pause() {
        steering()?.let { return it.pause() }
        if (state.value is State.Playing) player.playWhenReady = false
    }

    /** Watching together, somebody here went back a little on their own; until here the group waits for nobody. */
    private var asideUntilMs = 0L

    /** This player as the group moves it. */
    val stepped: SteppedPlayer = object : SteppedPlayer {
        override val loaded: Boolean get() = !released && state.value is State.Playing
        override val ready: Boolean get() = loaded && player.playbackState == Player.STATE_READY
        override val ended: Boolean get() = released || state.value is State.Ended
        override val playing: Boolean get() = !released && player.playWhenReady
        override val positionMs: Long get() = this@PlaybackSession.positionMs
        override val durationMs: Long get() = if (loaded) player.duration.coerceAtLeast(0) else 0
        override val aside: Boolean get() = replay != null || this@PlaybackSession.positionMs < asideUntilMs
        override fun play() {
            if (loaded) player.playWhenReady = true
        }
        override fun pause() {
            if (loaded) player.playWhenReady = false
        }
        override fun seekTo(positionMs: Long) {
            asideUntilMs = 0
            moveTo(positionMs)
        }
        override fun setSpeed(speed: Float) = this@PlaybackSession.setSpeed(speed)
    }

    fun seekBy(deltaMs: Long) {
        if (state.value !is State.Playing) return
        seekTo(player.currentPosition + deltaMs)
    }

    fun seekTo(positionMs: Long) {
        if (state.value !is State.Playing) return
        steering()?.seekTo(positionMs) ?: moveTo(positionMs)
    }

    private fun moveTo(positionMs: Long) {
        if (state.value !is State.Playing) return
        val duration = player.duration.takeIf { it > 0 }
        val target = positionMs.coerceAtLeast(0).let { if (duration != null) it.coerceAtMost(duration) else it }
        player.seekTo(target)
    }

    /**
     * To the start of the next chapter (W14); false without one.
     */
    fun nextChapter(): Boolean {
        val target = extras.value.chapters.firstOrNull { it.startMs > positionMs + 500 } ?: return false
        seekTo(target.startMs)
        return true
    }

    /** To the start of this chapter, or of the one before when this one only just began; false without chapters. */
    fun previousChapter(): Boolean {
        val chapters = extras.value.chapters
        if (chapters.size < 2) return false
        seekTo((chapters.lastOrNull { it.startMs <= positionMs - CHAPTER_RESTART_MS } ?: chapters.first()).startMs)
        return true
    }

    /** Subtitles on just for a replayed part: [before] is what the person had, [track] what shows meanwhile. */
    private class Replay(val before: Int?, val track: Int) {
        var part: LongRange = LongRange.EMPTY
        var ending: Job? = null
    }

    private var replay: Replay? = null

    /**
     * The person's own subtitle choice, null for none. Differs from what shows only while
     * "What did they say?" replays; whatever is remembered or reported must be this one.
     */
    val chosenSubtitle: Int?
        get() = replay.let { if (it != null) it.before else (state.value as? State.Playing)?.stream?.subtitleIndex }

    /**
     * "What did they say?" (W13): goes back a few seconds and shows subtitles just for that part,
     * in the language spoken, else in one of [languages]. Afterwards it is as before: off, or the
     * forced lines only. Full subtitles that are on already stay on.
     * False when there are none the player can show itself; it goes back all the same.
     */
    fun sayAgain(languages: List<String> = emptyList()): Boolean {
        val stream = (state.value as? State.Playing)?.stream ?: return false
        val from = positionMs
        // Together with others only this player goes back; it catches up afterwards.
        if (steering() != null) asideUntilMs = maxOf(asideUntilMs, from)
        moveTo(from - SAY_AGAIN_MS)
        val start = from - SAY_AGAIN_MS - SAY_AGAIN_SLACK_MS
        replay?.let {
            // Pressed again: further back, and on until where it was pressed first.
            it.part = start..maxOf(it.part.last, from + SAY_AGAIN_AFTER_MS)
            return true
        }
        if (stream.subtitle?.full == true) return true
        val spoken = stream.audioTracks.firstOrNull { it.index == stream.audioIndex }?.language
        val usable = stream.subtitleTracks.filter { it.full && showsLocally(stream, it) }
        val track = (listOfNotNull(spoken) + languages).firstNotNullOfOrNull { language -> usable.firstOrNull { Languages.same(it.language, language) } } ?: return false
        val now = Replay(stream.subtitleIndex, track.index)
        now.part = start..(from + SAY_AGAIN_AFTER_MS)
        replay = now
        // If the stream has to be asked for again meanwhile, it comes with the person's own choice.
        options = options.copy(subtitleIndex = now.before ?: TrackChooser.OFF)
        switched(stream.copy(subtitleIndex = track.index))
        now.ending = scope.launch {
            do delay(SAY_AGAIN_TICK_MS) while (state.value is State.Playing && positionMs in now.part)
            if (replay !== now) return@launch
            replay = null
            val last = (state.value as? State.Playing)?.stream ?: return@launch
            switched(last.copy(subtitleIndex = now.before))
        }
        return true
    }

    /** The replayed part is over without putting anything back: something else decides what shows now. */
    private fun forgetReplay() {
        replay?.ending?.cancel()
        replay = null
    }

    private val SourceTrack.full: Boolean get() = !forced && !facts.forced

    /** The player can show [track] on its own, without a new stream from the server. */
    private fun showsLocally(stream: PlaybackStream, track: SourceTrack): Boolean =
        track.delivery == SubtitleDelivery.EXTERNAL && track.deliveryUrl != null ||
            track.delivery == SubtitleDelivery.EMBED && stream.info.delivery != Delivery.TRANSCODE

    /**
     * After a subtitle was downloaded (W12): the server reads the file in a moment, so it is asked
     * until the new track is there; then it shows. False when it never appeared.
     */
    suspend fun showDownloadedSubtitle(attempts: Int = 20, everyMs: Long = 2_000): Boolean {
        val before = (state.value as? State.Playing)?.stream ?: return false
        val known = before.subtitleTracks.map { it.facts }
        repeat(attempts) {
            delay(everyMs)
            if (released) return false
            val stream = try {
                ask(options)
            } catch (e: CancellationException) {
                throw e
            } catch (_: ProxyExpiredException) {
                proxyExpired()
                return false
            } catch (_: Exception) {
                return@repeat
            }
            if (stream.subtitleTracks.size <= known.size) return@repeat
            val left = known.toMutableList()
            val new = stream.subtitleTracks.lastOrNull { !left.remove(it.facts) } ?: stream.subtitleTracks.last { it.external }
            options = options.copy(subtitleIndex = new.index)
            reopen()
            return true
        }
        return false
    }

    /** PlaybackInfo again for what plays now. */
    private suspend fun ask(options: PlayOptions): PlaybackStream {
        val profile = withContext(Dispatchers.Default) { subtitleSupport().let { DeviceProfiles.build(effectiveCapabilities(), it.pgs, it.ass) } }
        val position = if (live) 0 else player.currentPosition
        return withContext(Dispatchers.IO) { api.open(itemId, position, profile, options) }
    }

    val speed: Float get() = player.playbackParameters.speed

    fun setSpeed(speed: Float) {
        if (!released) player.setPlaybackSpeed(speed)
    }

    /** The quality limit in use, null for none. */
    val maxBitrate: Int? get() = options.maxBitrate

    /** Plays the audio track [index]: in the player when it plays the file directly, otherwise the server is asked again. */
    fun selectAudio(index: Int) {
        val stream = (state.value as? State.Playing)?.stream ?: return
        if (stream.audioIndex == index) return
        options = options.copy(audioIndex = index)
        if (stream.info.delivery != Delivery.TRANSCODE && audioGroup(stream, index) != null) {
            switched(stream.copy(audioIndex = index))
        } else {
            reopen()
        }
    }

    /**
     * Shows subtitle [index], or none for null. Text and PGS subtitles switch in the player; a
     * subtitle the server must burn into the picture (and leaving one) needs a new stream.
     */
    fun selectSubtitle(index: Int?) {
        val stream = (state.value as? State.Playing)?.stream ?: return
        // While "What did they say?" shows a track, choosing it keeps it.
        if (stream.subtitleIndex == index && replay == null) return
        forgetReplay()
        options = options.copy(subtitleIndex = index ?: TrackChooser.OFF)
        val track = stream.subtitleTracks.firstOrNull { it.index == index }
        val local = !stream.burnedIn && (track == null || showsLocally(stream, track))
        if (local) switched(stream.copy(subtitleIndex = index)) else reopen()
    }

    /**
     * "No sound?" (W9): [on] asks the server again for sound it converts to stereo AAC (nothing as
     * a bitstream), and continues at the current position; off goes back to the device's formats.
     */
    fun setSoundFromServer(on: Boolean) {
        if (soundFromServer == on) return
        soundFromServer = on
        AppLog.i(TAG, if (on) "Sound from the server" else "Sound from the device again")
        if (state.value is State.Playing) reopen()
    }

    /** Back to what the channel sends now, after a pause. */
    fun toLive() {
        if (live && !released) {
            reopen()
            player.playWhenReady = true
        }
    }

    /** Plays with a new quality limit (null: none) from where it is now; [byHand]: it stays that way. */
    fun setMaxBitrate(bitsPerSecond: Int?, byHand: Boolean = true) {
        qualityByHand = byHand
        if (state.value !is State.Playing || options.maxBitrate == bitsPerSecond) return
        options = options.copy(maxBitrate = bitsPerSecond)
        reopen()
    }

    private fun switched(stream: PlaybackStream) {
        mutableState.value = State.Playing(stream)
        // Jellyfin remembers the reported track for the next time, so only the person's own choice is reported.
        reporter?.stream = stream.copy(subtitleIndex = chosenSubtitle)
        applyTracks(stream)
        reporter?.seeked()
    }

    /** Asks the server again with [options] and continues at the current position; the old stream plays until the new one is there. */
    private fun reopen() {
        val wasPlaying = player.playWhenReady
        val given = giveBack()
        opening?.cancel()
        // The tuner first: many servers have one for each channel, or only one.
        if (live) {
            reporter?.stopped()
            player.stop()
        }
        opening = scope.launch {
            val stream = try {
                if (live) {
                    withTimeoutOrNull(TUNER_WAIT_MS) { given?.join(); reporter?.done?.join() }
                    tune { ResolvedStream(ask(options), extras.value, options, onHomeNetwork) }.stream
                } else {
                    ask(options)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: ProxyExpiredException) {
                proxyExpired()
                return@launch
            } catch (e: Exception) {
                AppLog.w(TAG, "Switching streams failed: ${e::class.simpleName}")
                if (live) mutableState.value = State.Failed(Failure.NETWORK)
                return@launch
            }
            if (released) return@launch
            val position = player.currentPosition
            reporter?.stopped()
            play(stream, position)
            player.playWhenReady = wasPlaying
        }
    }

    /** Points the player at the stream's audio and subtitle tracks (Jellyfin indexes to the player's track groups). */
    @OptIn(UnstableApi::class)
    private fun applyTracks(stream: PlaybackStream) {
        if (released) return
        val builder = player.trackSelectionParameters.buildUpon()
        if (stream.info.delivery != Delivery.TRANSCODE) {
            stream.audioIndex?.let { audioGroup(stream, it) }?.let { builder.setOverrideForType(TrackSelectionOverride(it.mediaTrackGroup, 0)) }
        }
        val subtitle = stream.subtitle
        val group = subtitle?.takeIf { !stream.burnedIn }?.let { textGroup(stream, it) }
        if (group == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            mutableCues.value = emptyList()
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
        }
        player.trackSelectionParameters = builder.build()
    }

    /** The n-th audio track inside the file is Jellyfin's n-th audio stream that is not a separate file. */
    private fun audioGroup(stream: PlaybackStream, index: Int): Tracks.Group? {
        val position = stream.audioTracks.filter { !it.external }.indexOfFirst { it.index == index }
        if (position < 0) return null
        return player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.getOrNull(position)
    }

    @OptIn(UnstableApi::class)
    private fun textGroup(stream: PlaybackStream, track: SourceTrack): Tracks.Group? {
        val text = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        val id = "${FoyarrPlayer.EXTERNAL_ID}${track.index}"
        if (track.delivery == SubtitleDelivery.EXTERNAL) {
            return text.firstOrNull { group -> group.getTrackFormat(0).id?.let { it == id || it.endsWith(":$id") } == true }
        }
        val position = stream.subtitleTracks.filter { !it.external && it.delivery != SubtitleDelivery.EXTERNAL }.indexOfFirst { it.index == track.index }
        val embedded = text.filter { group -> group.getTrackFormat(0).id?.contains(FoyarrPlayer.EXTERNAL_ID) != true }
        return embedded.getOrNull(position)
    }

    /** Where playback is now, or where it will start. */
    val positionMs: Long
        get() = if (released) startPositionMs else if (state.value is State.Playing || state.value is State.Ended) player.currentPosition else startPositionMs

    /**
     * Back, the end, or the app went to the background: reports the stop and frees the decoder.
     * Returns the reports, which complete once the stop report was sent.
     */
    fun stop(): Job? {
        if (released) return reporter?.done
        val given = giveBack()
        opening?.cancel()
        reporter?.stopped()
        release()
        if (state.value !is State.Expired) mutableState.value = State.Stopped
        return given ?: reporter?.done
    }

    /** The proxy asks for a sign-in again: pause where we are, send nothing more. */
    fun proxyExpired() {
        if (released) return
        expire(if (state.value is State.Playing) player.currentPosition else startPositionMs)
    }

    private fun expire(positionMs: Long) {
        AppLog.i(TAG, "Proxy sign-in expired during playback")
        reporter?.abandon() // first, so the pause below queues no report that cannot arrive
        player.playWhenReady = false
        startPositionMs = positionMs
        release()
        mutableState.value = State.Expired(positionMs)
    }

    private fun release() {
        if (released) return
        startPositionMs = if (state.value is State.Playing) player.currentPosition else startPositionMs
        released = true
        player.removeListener(listener)
        player.release()
    }

    /** What the device actually decodes now, for the info overlay: codec, size and bitrate. */
    @OptIn(UnstableApi::class)
    fun decodedVideo(): Format? = if (released) null else player.videoFormat

    @OptIn(UnstableApi::class)
    fun decodedAudio(): Format? = if (released) null else player.audioFormat

    /** The trickplay picture for [positionMs] of the playing version: sheet URL and where on it. */
    fun trickplay(positionMs: Long): Pair<String, TrickplayFrame>? {
        val stream = (state.value as? State.Playing)?.stream ?: return null
        val sourceId = stream.mediaSourceId?.replace("-", "") ?: return null
        val info = extras.value.trickplay[sourceId] ?: return null
        val frame = info.frame(positionMs, player.duration.coerceAtLeast(0)) ?: return null
        val url = api.trickplayUrl(stream.itemId, stream.mediaSourceId, info.width, frame.sheet) ?: return null
        return url.toString() to frame
    }

    companion object {
        private const val TAG = "Player"

        /** How far "What did they say?" goes back. */
        const val SAY_AGAIN_MS = 10_000L
        private const val SAY_AGAIN_SLACK_MS = 2_000L

        /** How long the subtitles stay after the place where it was pressed. */
        private const val SAY_AGAIN_AFTER_MS = 1_000L
        private const val SAY_AGAIN_TICK_MS = 250L
        private const val CHAPTER_RESTART_MS = 3_000L

        /** How long the next channel waits for the tuner of the one before. */
        private const val TUNER_WAIT_MS = 3_000L
    }
}
