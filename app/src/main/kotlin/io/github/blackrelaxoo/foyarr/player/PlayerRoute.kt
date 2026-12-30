package io.github.blackrelaxoo.foyarr.player

import androidx.compose.ui.platform.LocalDensity
import io.github.blackrelaxoo.foyarr.together.LeaveQuestion
import io.github.blackrelaxoo.foyarr.core.player.together.WatchTogether
import io.github.blackrelaxoo.foyarr.core.data.settings.SkipMode
import io.github.blackrelaxoo.foyarr.core.data.together.TogetherAccess
import io.github.blackrelaxoo.foyarr.core.data.remote.RemoteCommand
import androidx.compose.ui.platform.LocalResources
import androidx.media3.common.Player
import androidx.compose.ui.keepScreenOn
import io.github.blackrelaxoo.foyarr.remote.NowPlaying
import android.media.AudioDeviceInfo
import android.media.AudioDeviceCallback
import android.media.AudioManager
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import io.github.blackrelaxoo.foyarr.playRequest
import io.github.blackrelaxoo.foyarr.core.player.PlaybackStream
import io.github.blackrelaxoo.foyarr.core.player.Languages
import io.github.blackrelaxoo.foyarr.core.player.AudioOutput
import io.github.blackrelaxoo.foyarr.core.player.AudioDelay
import io.github.blackrelaxoo.foyarr.core.player.NextEpisode
import io.github.blackrelaxoo.foyarr.core.data.library.Suggestion
import io.github.blackrelaxoo.foyarr.core.data.library.AfterFilm
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.common.color
import io.github.blackrelaxoo.foyarr.common.inVideo
import io.github.blackrelaxoo.foyarr.common.LogoRoom
import io.github.blackrelaxoo.foyarr.common.PauseInfo
import io.github.blackrelaxoo.foyarr.common.logo
import io.github.blackrelaxoo.foyarr.common.ScreensaverHost
import android.app.Activity
import kotlinx.coroutines.withTimeoutOrNull
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import android.os.SystemClock
import io.github.blackrelaxoo.foyarr.core.data.settings.LearnedIntro
import android.content.Context
import android.content.ContextWrapper
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Format
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.PlayRequest
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.settings.NextUpMode
import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleStyle
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.player.Delivery
import io.github.blackrelaxoo.foyarr.core.player.FoyarrPlayer
import io.github.blackrelaxoo.foyarr.core.player.PlayOptions
import io.github.blackrelaxoo.foyarr.core.player.PlaybackExtras
import io.github.blackrelaxoo.foyarr.core.player.PlaybackSession
import io.github.blackrelaxoo.foyarr.core.player.PlaybackApi
import io.github.blackrelaxoo.foyarr.core.player.StreamResolver
import io.github.blackrelaxoo.foyarr.core.player.NextPreload
import io.github.blackrelaxoo.foyarr.core.player.StreamInfo
import io.github.blackrelaxoo.foyarr.core.player.SubtitleDelay
import io.github.blackrelaxoo.foyarr.core.player.SubtitleSupport
import io.github.blackrelaxoo.foyarr.core.player.TrackChooser
import io.github.blackrelaxoo.foyarr.details.rememberImages
import io.github.blackrelaxoo.foyarr.remote.RemoteControlled
import io.github.blackrelaxoo.foyarr.remote.RemoteTarget
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Plays [request] for [profile]. The session lives as long as this screen: Back, the end of the
 * film and the app going to the background all stop it cleanly and return to where playing
 * started. Here live the rules around the picture: skipping segments, the next episode and its
 * countdown, "still watching?", remembered tracks and speed per series, quality, refresh rate.
 */
@Composable
fun PlayerRoute(container: AppContainer, app: AppViewModel, profile: Profile, request: PlayRequest) {
    val cinema = remember(profile.id) { container.settings.profile(profile.id).value.cinemaMode }
    // Another app's player cannot keep in step, and intros would only play here.
    val alone = remember { container.together.group.value == null }
    val external = remember { alone && container.settings.device.value.externalPlayer && !container.settings.profile(profile.id).value.kids }
    // An episode seen before asks once per series: again, or on with the next new one (W18).
    val asks = remember { request.seenSeries?.takeIf { request.startMs == 0L && it !in app.seenAsked } }
    if (asks != null) {
        SeenBefore(container, app, profile, request, asks)
    } else if (external) {
        ExternalPlayback(container, app, profile, request)
    } else if (cinema && alone && !request.introsChecked && request.main == null && request.startMs == 0L && request.queue.isEmpty()) {
        CinemaStart(container, app, profile, request)
    } else {
        Playing(container, app, profile, request)
    }
}

/**
 * Cinema mode, as in the official app: before a film that starts from the beginning, the server's
 * intro plugin may want intros and trailers played. Asked for briefly on a black screen; without an
 * answer the film starts as usual.
 */
@Composable
private fun CinemaStart(container: AppContainer, app: AppViewModel, profile: Profile, request: PlayRequest) {
    Box(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("cinema-start"))
    BackHandler { app.playbackEnded(profile.id, request.itemId, null) }
    LaunchedEffect(request) {
        val film = request.copy(introsChecked = true)
        val intros = try {
            withTimeoutOrNull(INTROS_TIMEOUT_MS) { container.playback(profile)?.intros(request.itemId) }.orEmpty()
        } catch (_: ProxyExpiredException) {
            emptyList() // the film's own start meets the sign-in and handles it
        }
        val first = intros.firstOrNull()
        app.replacePlayer(profile.id, if (first == null) film else PlayRequest(first.id, first.name, 0, queue = intros.drop(1).map { it.id }, main = film, introsChecked = true))
    }
}

@Composable
private fun SeenBefore(container: AppContainer, app: AppViewModel, profile: Profile, request: PlayRequest, seriesId: String) {
    Box(Modifier.fillMaxSize().background(FoyarrColors.Background))
    var next by remember { mutableStateOf<MediaItem?>(null) }
    fun play(chosen: PlayRequest) {
        app.seenAsked += seriesId
        app.replacePlayer(profile.id, chosen.copy(seenSeries = null))
    }
    LaunchedEffect(request) {
        val found = try {
            withTimeoutOrNull(INTROS_TIMEOUT_MS) { container.library(profile)?.nextToWatch(seriesId) }
        } catch (_: ProxyExpiredException) {
            null // the episode's own start meets the sign-in and handles it
        }
        // Nothing new in the series: no question.
        if (found == null || found.id == request.itemId) play(request) else next = found
    }
    val back = { app.playbackEnded(profile.id, request.itemId, null) }
    val new = next
    if (new == null) BackHandler(onBack = back) else {
        WatchedAlready(request.name, new, onAgain = { play(request) }, onContinue = { play(new.playRequest()) }, onBack = back)
    }
}

/** A suggestion after a film as the player's next title. */
private fun AfterFilm.asNext() = NextEpisode(
    itemId = play.id,
    name = title.name,
    season = play.seasonNumber.takeIf { play.kind == ItemKind.EPISODE },
    episode = play.episodeNumber.takeIf { play.kind == ItemKind.EPISODE },
    image = title.wide ?: title.backdrop ?: title.poster,
    suggestion = why,
    logo = title.logo,
)

@Composable
private fun Playing(container: AppContainer, app: AppViewModel, profile: Profile, request: PlayRequest) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val activity = remember(context) { context.findActivity() }
    // The player belongs to the main thread, whatever the screen itself runs on.
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val settings = container.settings
    // How a title is asked for; the next episode fetched ahead is asked for the same way.
    fun resolver(api: PlaybackApi) = StreamResolver(
        api = api,
        capabilities = { container.capabilities.tuned(settings.device.value.advanced).let { if (app.soundFromServer) it.soundFromServer() else it } },
        bitrateLimits = { container.bitrateLimits() },
        subtitleSupport = { settings.device.value.let { SubtitleSupport(pgs = it.pgsDirect, ass = it.assDirect) } },
        trackChoice = { seriesId -> settings.profile(profile.id).value.seriesTracks[seriesId] },
    )
    val library = remember(profile.id) { container.library(profile) }
    val together = container.together
    val startedInGroup = remember { together.group.value != null }
    // The sound's delay belongs to what it comes out of (W10): soundbar, headphones, the TV's speakers.
    val audioOutput = rememberAudioOutput()
    val audioDelay = remember { AudioDelay() }
    val session = remember {
        container.playback(profile)?.let { api ->
            val delay = SubtitleDelay()
            PlaybackSession(
                player = FoyarrPlayer.create(context, container.httpClient, delay, runCatching { container.nextCache }.getOrNull(), settings.device.value.advanced, audioDelay),
                api = api,
                capabilities = { container.capabilities.tuned(settings.device.value.advanced) },
                scope = scope,
                reportScope = container.backgroundScope,
                trackChoice = { seriesId -> settings.profile(profile.id).value.seriesTracks[seriesId] },
                bitrateLimits = { container.bitrateLimits() },
                subtitleSupport = { settings.device.value.let { SubtitleSupport(pgs = it.pgsDirect, ass = it.assDirect) } },
                subtitleDelay = delay,
                // "No sound?" carries on into the next episode.
                soundFromServer = app.soundFromServer,
                adaptAway = { settings.device.value.adaptAway },
                onAdapted = container.awayQuality::set,
                afterFilm = { id -> if (settings.profile(profile.id).value.afterFilm) library?.afterFilm(id)?.asNext() else null },
                steering = { together.steering.takeIf { together.steers } },
            ).also {
                // Resuming goes back a few seconds when the person wants that, so the scene is remembered.
                val rewind = settings.device.value.resumeRewindSeconds * 1000L
                val own = if (request.group != 0) request.startMs else if (request.startMs > 0) (request.startMs - rewind).coerceAtLeast(0) else 0
                // In a group: where the others are, or this title for everybody.
                val start = together.placeIn(request.itemId) ?: own
                if (request.main == null) {
                    together.attach(it.stepped, request.itemId, start, request.queue) {
                        if (request.queue.isEmpty() && settings.profile(profile.id).value.nextUp != NextUpMode.OFF) api.episodesAfter(request.itemId) else emptyList()
                    }
                }
                // The answers fetched ahead during the last episode's credits, when this is that episode.
                val prepared = app.preload?.takeIf { p -> p.itemId == request.itemId }?.handOver()
                app.preload?.takeIf { p -> p.itemId != request.itemId }?.cancel()
                app.preload = null
                it.start(request.itemId, start, PlayOptions(request.mediaSourceId, request.audioIndex, request.subtitleIndex), request.queue, prepared)
            }
        }
    }
    if (session == null) {
        LaunchedEffect(Unit) { app.backToProfiles(profile.id) }
        return
    }
    // What follows this title; other devices may add to it ("Play next", "Play last").
    var queue by remember { mutableStateOf(request.queue) }
    var afterFilm by remember { mutableStateOf(request.main?.queue.orEmpty()) }
    // Leaving during the intros returns to the film, not to an intro.
    var left by remember { mutableStateOf(false) }
    val exit = {
        // The group may say "stop" at the same moment; Back leads one screen back, not two.
        if (!left) {
            left = true
            together.detach(session.stepped)
            app.playbackEnded(profile.id, request.main?.itemId ?: request.itemId, session.stop())
        }
    }
    // Only this TV; a group watches on without it.
    val leave = {
        if (together.steers) together.leave()
        exit()
    }
    // Cinema mode: the next intro, or the film once they are over.
    fun afterIntro(skipAll: Boolean) {
        val main = request.main?.copy(queue = afterFilm) ?: return
        val next = request.queue.firstOrNull()
        app.playNext(profile.id, if (next == null || skipAll) main else PlayRequest(next, "", 0, queue = request.queue.drop(1), main = main, introsChecked = true), session.stop())
    }
    val profileSettings by settings.profile(profile.id).collectAsStateWithLifecycle()
    val device by settings.device.collectAsStateWithLifecycle()
    val images = rememberImages(container, profile)
    val density = LocalDensity.current

    DisposableEffect(session) {
        onDispose {
            container.nowPlaying.value = null
            together.detach(session.stepped)
            session.stop()
        }
    }
    // Any server request (video, reports, subtitles, pictures) that meets the proxy's sign-in ends playback here.
    LaunchedEffect(session) {
        // The signal comes from a network thread, the player lives on the main thread.
        withContext(Dispatchers.Main.immediate) { container.proxyMonitor.challenges.collect { session.proxyExpired() } }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) leave() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val state by session.state.collectAsStateWithLifecycle()
    val ownExtras by session.extras.collectAsStateWithLifecycle()
    // Together with others: the group's queue says what comes next, not this profile.
    val group by together.group.collectAsStateWithLifecycle()
    var inGroup by remember { mutableStateOf(together.steers) }
    // Read live: what runs for as long as the film (the loop below) keeps the functions of the first composition.
    val extras by remember { derivedStateOf { if (inGroup) ownExtras.copy(next = null, previous = null) else ownExtras } }
    val cues by session.cues.collectAsStateWithLifecycle()
    val firstPicture by session.firstPictureMs.collectAsStateWithLifecycle()
    val stream = (state as? PlaybackSession.State.Playing)?.stream

    // What happens around the picture.
    var keyPressed by remember { mutableStateOf(false) }
    val rules = remember {
        PlayerRules(
            // Skipping skips for everybody, so in a group nothing is skipped without a key press.
            skipMode = { kind -> settings.profile(profile.id).value.skipMode(kind).let { if (it == SkipMode.AUTO && together.steers) SkipMode.ASK else it } },
            countdownLengthMs = { settings.profile(profile.id).value.nextCountdownSeconds * 1000L },
        )
    }
    var stillWatching by remember { mutableStateOf(false) }
    var skipped by remember { mutableStateOf<SegmentKind?>(null) }
    var manualQuality by remember { mutableStateOf(false) }
    var delayMs by remember { mutableLongStateOf(0) }
    audioDelay.ms = device.audioDelays[audioOutput.name] ?: 0
    var infoRequested by remember { mutableIntStateOf(0) }
    val zoom = Zoom.of(profileSettings.zoom)
    // The sleep timer (W5) lives in the app, so it carries on into the next episode.
    var sleep by remember { mutableStateOf(app.sleep) }
    fun setSleep(timer: SleepTimer?) {
        sleep = timer
        app.sleep = timer
    }
    // Where this series' intro is, learned from skipping when the server knows none (W6).
    val learner = remember { IntroLearner() }
    val segments = remember(extras.segments, extras.seriesId, profileSettings.learnedIntros) {
        withLearnedIntro(extras.segments, extras.seriesId?.let { profileSettings.learnedIntros[it] })
    }

    fun advance(auto: Boolean) {
        if (together.steers) {
            together.next()
            return
        }
        val next = extras.next ?: return leave()
        if (next.suggestion != null) {
            // Never a second suggestion on its own: someone has to press a key in between.
            if (auto && app.suggestedAlone) return leave()
            app.suggestedAlone = auto
            app.idleEpisodes = 0
            app.playNext(profile.id, PlayRequest(next.itemId, next.name, 0), session.stop())
            return
        }
        if (auto) {
            val idle = PlayerRules.idleAfterAutoAdvance(keyPressed, app.idleEpisodes)
            if (idle == null) {
                stillWatching = true
                session.pause()
                return
            }
            app.idleEpisodes = idle
        } else {
            app.idleEpisodes = 0
        }
        val rest = if (queue.firstOrNull() == next.itemId) queue.drop(1) else emptyList()
        app.playNext(profile.id, PlayRequest(next.itemId, next.name, 0, queue = rest), session.stop())
    }

    fun resumed() = if (together.steers) request.copy(group = PlayRequest.REJOINS) else request
    ResumePoint(app) { Destination.Player(profile.id, resumed().copy(startMs = session.positionMs)) }
    LaunchedEffect(state) {
        when (val current = state) {
            PlaybackSession.State.Ended -> if (!stillWatching) {
                if (request.main != null) {
                    afterIntro(skipAll = false)
                } else if (sleep?.afterEpisode == true) {
                    leave()
                } else if (together.steers) {
                    // Everybody's TV asks; the server goes on once.
                    if (!together.next()) {
                        together.stopForAll()
                        exit()
                    }
                } else if (extras.next != null && profileSettings.nextUp != NextUpMode.OFF && !rules.nextCancelled) advance(auto = true) else leave()
            }
            is PlaybackSession.State.Expired -> app.playbackInterrupted(profile.id, resumed(), current.positionMs)
            // Nobody waits for a TV that cannot play it.
            is PlaybackSession.State.Failed -> if (together.steers) together.standAside()
            else -> Unit
        }
    }

    fun rememberTracks(audioIndex: Int?, subtitleIndex: Int?) {
        val seriesId = extras.seriesId ?: return
        val playing = stream ?: return
        val choice = TrackChooser.remember(playing.audioTracks, playing.subtitleTracks, audioIndex, subtitleIndex)
        settings.updateProfile(profile.id) { it.copy(seriesTracks = it.seriesTracks + (seriesId to choice)) }
    }
    // Tracks chosen on the details page count as the series' choice too.
    LaunchedEffect(stream != null, extras.seriesId) {
        val playing = stream ?: return@LaunchedEffect
        if (request.audioIndex != null || request.subtitleIndex != null) rememberTracks(playing.audioIndex, session.chosenSubtitle)
    }
    // "Start delay": some TVs need a moment after switching modes before they show a picture.
    LaunchedEffect(stream != null) {
        val seconds = device.advanced.startDelaySeconds
        if (stream == null || seconds <= 0 || together.steers) return@LaunchedEffect
        session.player.playWhenReady = false
        delay(seconds * 1000L)
        session.player.playWhenReady = true
    }
    // Speed is remembered per series.
    LaunchedEffect(stream != null, extras.seriesId) {
        val seriesId = extras.seriesId ?: return@LaunchedEffect
        if (stream != null && !together.steers) profileSettings.seriesSpeed[seriesId]?.let(session::setSpeed)
    }
    // The TV's refresh rate follows the film when the setting is on; back to normal afterwards.
    val frameRate = extras.frameRate ?: firstPicture?.let { session.decodedVideo()?.frameRate?.takeIf { it > 0 } }
    LaunchedEffect(device.matchRefreshRate, frameRate, device.advanced.tvScales) {
        if (device.matchRefreshRate && frameRate != null && activity != null) {
            // "Let the TV scale": the film's own resolution too, when the TV has a mode for it.
            val size = stream?.info?.let { info -> if (device.advanced.tvScales && info.width != null && info.height != null) info.width!! to info.height!! else null }
            RefreshRate.apply(activity, frameRate, size)
        }
    }
    DisposableEffect(activity) { onDispose { activity?.let(RefreshRate::reset) } }
    LaunchedEffect(skipped) {
        if (skipped != null) {
            delay(SKIPPED_NOTICE_MS)
            skipped = null
        }
    }

    val currentExtras by rememberUpdatedState(extras)
    val currentSettings by rememberUpdatedState(profileSettings)
    val currentSegments by rememberUpdatedState(segments)
    val currentSleep by rememberUpdatedState(sleep)
    var notice by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(notice) {
        if (notice != null && notice != R.string.find_subtitles_loading) {
            delay(SKIPPED_NOTICE_MS)
            notice = null
        }
    }
    // What the server's subtitle providers can do (W12), asked once per title.
    var canFind by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf<FindSubtitles?>(null) }
    val playbackApi = remember { container.playback(profile) }
    LaunchedEffect(stream != null) {
        if (stream != null && !profileSettings.kids) canFind = guarded { playbackApi?.canFindSubtitles() } == true
    }
    var searching by remember { mutableStateOf<Job?>(null) }
    val interfaceLanguage = LocalConfiguration.current.locales[0].language
    // The season overview (W17).
    var seasons by remember { mutableStateOf(SeasonPanelState(playing = request.itemId)) }

    fun shortcut(key: MenuShortcut) {
        when (key) {
            MenuShortcut.SAY_AGAIN -> if (!session.sayAgain(listOf(Languages.normalize(interfaceLanguage), "eng"))) notice = R.string.say_again_none
            // Without chapters the keys mean what they say on the remote: next and previous title.
            MenuShortcut.NEXT_CHAPTER -> if (!session.nextChapter()) if (extras.next != null || (inGroup && group?.next != null)) advance(auto = false) else notice = R.string.chapter_none
            MenuShortcut.PREVIOUS_CHAPTER -> if (!session.previousChapter()) session.seekTo(0)
            else -> Unit
        }
    }

    // The control row: the next or previous episode of a series, chapter of a film.
    fun step(next: Boolean) {
        val before = extras.previous
        when {
            inGroup && (group?.items?.size ?: 0) > 1 -> if (next) together.next() else together.previous()
            extras.seriesId == null -> if (!next) session.previousChapter() else if (!session.nextChapter()) notice = R.string.chapter_last
            next -> advance(auto = false)
            before != null -> {
                app.idleEpisodes = 0
                app.playNext(profile.id, PlayRequest(before.itemId, before.name, 0), session.stop())
            }
        }
    }

    var sleepDim by remember { mutableStateOf(0f) }
    // Loaded here, and somebody else is not: said once it is more than a moment.
    var waitedMs by remember { mutableLongStateOf(0) }
    LaunchedEffect(session) {
        together.events.collect { event ->
            when (event) {
                WatchTogether.Event.Stopped -> {
                    val ending = session.player.duration.let { it > 0 && it - session.positionMs < ENDING_MS }
                    exit()
                    if (!ending) container.remote.notices.show(RemoteCommand.Message(null, resources.getString(R.string.together_stopped), null))
                }
                WatchTogether.Event.NotForEverybody -> if (startedInGroup) exit() else {
                    // It played here before there was a group, so it goes on here.
                    together.standAside()
                    session.resume()
                }
                else -> Unit
            }
        }
    }
    var ui by remember { mutableStateOf(snapshot(session, request.name, PlaybackExtras.NONE)) }
    var view by remember { mutableStateOf(PlayerRules.View(null, false, 0, null)) }
    LaunchedEffect(session) {
        while (true) {
            val playing = session.state.value is PlaybackSession.State.Playing
            inGroup = together.steers
            waitedMs = if (together.waitsForOthers && inGroup) waitedMs + TICK_MS else 0
            view = rules.tick(
                positionMs = session.positionMs,
                durationMs = if (playing) session.player.duration.coerceAtLeast(0) else 0,
                playing = playing && session.player.playWhenReady && !stillWatching,
                segments = if (playing) currentSegments else emptyList(),
                hasNext = currentExtras.next != null && currentSettings.nextUp != NextUpMode.OFF && currentSleep?.afterEpisode != true && request.main == null &&
                    !(currentExtras.next?.suggestion != null && app.suggestedAlone),
                elapsedMs = TICK_MS,
                suggestion = currentExtras.next?.suggestion != null,
            )
            when (val action = view.action) {
                is PlayerRules.Action.SeekTo -> {
                    session.seekTo(action.positionMs)
                    skipped = action.kind
                }
                PlayerRules.Action.PlayNext -> advance(auto = true)
                null -> Unit
            }
            // The sleep timer: quieter and darker during its last minute, then playback stops.
            val now = SystemClock.elapsedRealtime()
            val timer = currentSleep
            if (timer != null && timer.due(now)) {
                setSleep(null)
                leave()
                break
            }
            val level = timer?.level(now, session.positionMs, if (playing) session.player.duration.coerceAtLeast(0) else 0) ?: 1f
            if (session.player.volume != level) session.player.volume = level
            sleepDim = 1f - level
            // During the last minutes, or once the credits start, the next episode gets ready (W4).
            val next = currentExtras.next
            if (playing && next != null && request.main == null && currentSettings.nextUp != NextUpMode.OFF && currentSleep?.afterEpisode != true && app.preload?.itemId != next.itemId) {
                val duration = session.player.duration
                val credits = currentSegments.any { it.kind == SegmentKind.OUTRO && session.positionMs >= it.startMs }
                if (credits || (duration > 0 && duration - session.positionMs < PRELOAD_BEFORE_END_MS)) {
                    app.preload?.cancel()
                    app.preload = container.playback(profile)?.let { api -> NextPreload(next.itemId, resolver(api), runCatching { container.nextCache }.getOrNull(), container.httpClient, container.backgroundScope) }
                }
            }
            learner.learned(now)?.let { (start, end) ->
                val seriesId = currentExtras.seriesId
                if (seriesId != null) settings.updateProfile(profile.id) { it.copy(learnedIntros = it.learnedIntros + (seriesId to LearnedIntro(start, end))) }
            }
            container.nowPlaying.value = if (playing) {
                NowPlaying(request.name, session.player.playWhenReady, session.positionMs, session.player.duration.coerceAtLeast(0), session::seekTo)
            } else {
                null
            }
            ui = snapshot(session, request.name, currentExtras)
            delay(TICK_MS)
        }
    }
    val refresh = { ui = snapshot(session, request.name, extras) }

    val nextEpisode = extras.next
    val episodeLabel = nextEpisode?.let { next -> if (next.season != null && next.episode != null) stringResource(R.string.episode_number, next.season!!, next.episode!!) else null }
    val subtitle = if (extras.season != null && extras.episode != null) {
        listOfNotNull(stringResource(R.string.episode_number, extras.season!!, extras.episode!!), extras.seriesName).joinToString(" · ")
    } else {
        null
    }
    val shown = ui.copy(
        // Intros after the first are known only by id until the server named them.
        title = request.name.ifEmpty { extras.name.orEmpty() },
        subtitle = subtitle,
        skip = view.askSkip?.kind,
        skipped = skipped,
        next = if (view.nextVisible && nextEpisode != null) {
            NextCard(nextEpisode.name, episodeLabel, view.secondsLeft, nextEpisode.image?.takeIf { profileSettings.nextUp == NextUpMode.FULL }?.let { images.url(it, 256) }, episode = extras.seriesId != null, left = view.left, reason = nextEpisode.suggestion?.let { suggestionText(it, view.secondsLeft) }, logo = images.logo(nextEpisode.logo, LogoRoom.Card, density))
        } else {
            null
        },
        stillWatching = stillWatching,
        notice = notice?.let { stringResource(it) } ?: if (waitedMs >= WAITING_SHOWN_MS) stringResource(R.string.together_waiting) else null,
        together = group?.takeIf { inGroup }?.let { stringResource(R.string.together_mark, it.count) },
        // Whole again after the small differences that keep it in step.
        speed = if (inGroup) 1f else ui.speed,
        credits = if (view.credits && profileSettings.creditsCard && request.main == null) {
            CreditsInfo(extras.cast, extras.music, extras.directors, nextEpisode?.takeIf { !view.nextVisible && profileSettings.nextUp != NextUpMode.OFF }?.let { listOfNotNull(episodeLabel, it.name).joinToString(" · ") }, title = extras.seriesName ?: extras.name ?: request.name, logo = images.logo(extras.logo, LogoRoom.Card, density))
                .takeUnless { it.isEmpty }
        } else {
            null
        },
        clock = device.clock.inVideo(),
        sleep = sleep?.let { timer -> timer.minutesLeft(SystemClock.elapsedRealtime())?.let { stringResource(R.string.sleep_left, it) } ?: stringResource(R.string.sleep_left_episode) },
        sleepDim = sleepDim,
        skipIntros = request.main != null,
        steps = when {
            request.main != null -> null
            inGroup && (group?.items?.size ?: 0) > 1 -> Steps(Steps.Kind.EPISODE, previous = group?.previous != null, next = group?.next != null)
            extras.seriesId != null -> Steps(Steps.Kind.EPISODE, previous = extras.previous != null, next = extras.next != null)
            extras.chapters.size > 1 -> Steps(Steps.Kind.CHAPTER, previous = true, next = true)
            else -> null
        },
        episodes = extras.seriesId != null && request.main == null,
        pause = if (waitedMs > 0) null else PauseInfo(
            title = extras.seriesName ?: extras.name ?: request.name,
            episode = if (extras.season != null && extras.episode != null) {
                listOfNotNull(stringResource(R.string.episode_number, extras.season!!, extras.episode!!), extras.name?.takeIf { extras.seriesName != null }).joinToString(" · ")
            } else {
                null
            },
            overview = extras.overview,
            rating = listOfNotNull(extras.officialRating, extras.communityRating?.let { String.format(Locale.ROOT, "★ %.1f", it) }).joinToString(" · ").ifEmpty { null },
            logo = images.logo(extras.logo, LogoRoom.Calm, density),
        ),
    )

    val locale = LocalConfiguration.current.locales[0]
    val limit = session.maxBitrate
    val info = stream?.let { playing ->
        infoLines(playing.info, session.decodedVideo(), session.decodedAudio(), firstPicture) + listOfNotNull(
            InfoLine(stringResource(R.string.player_info_subtitles), stringResource(R.string.subtitles_burned_in)).takeIf { playing.burnedIn },
            InfoLine(
                stringResource(R.string.player_info_limit),
                stringResource(if (session.onHomeNetwork) R.string.limit_home else R.string.limit_away, bitrateName(limit, locale)),
            ),
        )
    }.orEmpty()

    fun chooseAudio(index: Int) {
        session.selectAudio(index)
        rememberTracks(index, session.chosenSubtitle)
    }
    fun chooseSubtitle(index: Int?) {
        session.selectSubtitle(index)
        rememberTracks(stream?.audioIndex, index)
    }
    fun answerStillWatching(keepWatching: Boolean) {
        stillWatching = false
        rules.resetCountdown()
        if (keepWatching) {
            app.idleEpisodes = 0
            keyPressed = true
            advance(auto = false)
        } else {
            leave()
        }
    }
    RemoteControlled(container.remote, object : RemoteTarget {
        /** Somebody is there, as with a key on the remote. */
        private fun here() {
            keyPressed = true
            app.idleEpisodes = 0
            app.suggestedAlone = false
        }

        override fun play() {
            here()
            if (stillWatching) answerStillWatching(true) else session.resume()
            refresh()
        }

        override fun pause() {
            here()
            session.pause()
            refresh()
        }

        override fun togglePause() = if (stillWatching || !session.player.playWhenReady) play() else pause()
        override fun stop() = leave()

        override fun next() {
            here()
            when {
                request.main != null -> afterIntro(skipAll = false)
                extras.next != null && extras.next?.suggestion == null -> advance(auto = false)
                else -> step(next = true)
            }
        }

        override fun previous() {
            here()
            if (request.main == null) step(next = false) else session.seekTo(0)
        }

        override fun seekTo(positionMs: Long) {
            here()
            session.seekTo(positionMs)
            refresh()
        }

        override fun seekBy(deltaMs: Long) = seekTo(session.positionMs + deltaMs)

        override fun audio(index: Int) {
            here()
            if (stream?.audioTracks.orEmpty().any { it.index == index }) chooseAudio(index)
        }

        override fun subtitle(index: Int?) {
            here()
            if (index == null || stream?.subtitleTracks.orEmpty().any { it.index == index }) chooseSubtitle(index)
        }

        override fun queue(itemIds: List<String>, next: Boolean): Boolean {
            if (together.steers) {
                together.queue(itemIds, next)
            } else if (request.main != null) {
                afterFilm = if (next) itemIds + afterFilm else afterFilm + itemIds
            } else {
                queue = if (next) itemIds + queue else queue + itemIds
                queue.firstOrNull()?.let { if (it != extras.next?.itemId) session.setNext(it) }
            }
            return true
        }
    })

    val trickplaySheets = remember { TrickplaySheets { url -> loadSheet(context, images.loader, url) } }
    var menuStart by remember { mutableStateOf(PlayerPanel.MORE) }
    var asksLeave by remember { mutableStateOf(false) }
    LaunchedEffect(inGroup) { if (!inGroup) asksLeave = false }
    PlayerScreen(
        ui = shown,
        info = info,
        onTogglePause = {
            session.togglePause()
            refresh()
        },
        onSeekTo = {
            // Jumps near the start of an episode teach where the intro is, unless the server knows.
            if (!inGroup && extras.seriesId != null && extras.segments.none { s -> s.kind == SegmentKind.INTRO }) learner.seeked(session.positionMs, it, SystemClock.elapsedRealtime())
            session.seekTo(it)
            refresh()
        },
        onBack = {
            when {
                !together.steers -> exit()
                (group?.count ?: 1) > 1 -> asksLeave = true
                else -> {
                    together.stopForAll()
                    exit()
                }
            }
        },
        covered = app.togetherMenu || asksLeave,
        onSkip = {
            if (request.main != null) return@PlayerScreen afterIntro(skipAll = true)
            val segment = view.askSkip ?: return@PlayerScreen
            // After a film the credits are skipped to their end, where a scene may follow, or to the suggestion.
            if (segment.kind == SegmentKind.OUTRO && ((extras.next != null && extras.next?.suggestion == null) || (inGroup && group?.next != null))) {
                advance(auto = false)
            } else {
                val suggests = extras.next?.suggestion != null && profileSettings.nextUp != NextUpMode.OFF && !rules.nextCancelled
                session.seekTo(rules.skipTo(segment, session.positionMs, session.player.duration.coerceAtLeast(0), suggests))
            }
            view = view.copy(askSkip = null)
        },
        onPlayNext = { advance(auto = false) },
        onCancelNext = {
            rules.nextCancelled = true
            rules.creditsHidden = true
            view = view.copy(nextVisible = false, credits = false)
        },
        onHideCredits = {
            rules.creditsHidden = true
            view = view.copy(credits = false)
        },
        onShortcut = ::shortcut,
        onStep = ::step,
        reduceMotion = device.reduceMotion,
        onStillWatching = ::answerStillWatching,
        onKey = {
            keyPressed = true
            app.idleEpisodes = 0
            app.suggestedAlone = false
        },
        preview = if (extras.trickplay.isNotEmpty()) { positionMs -> session.trickplay(positionMs)?.let { (url, frame) -> TrickplayPreview(url, frame, trickplaySheets) } } else null,
        shortcutKeys = buildMap {
            device.audioKey?.let { put(it, MenuShortcut.AUDIO) }
            device.subtitleKey?.let { put(it, MenuShortcut.SUBTITLES) }
            device.sayAgainKey?.let { put(it, MenuShortcut.SAY_AGAIN) }
            device.nextChapterKey?.let { put(it, MenuShortcut.NEXT_CHAPTER) }
            device.previousChapterKey?.let { put(it, MenuShortcut.PREVIOUS_CHAPTER) }
            if (extras.seriesId != null) device.episodesKey?.let { put(it, MenuShortcut.EPISODES) }
        },
        onMenuStart = { menuStart = it },
        menu = { close ->
            PlayerMenu(
                start = menuStart,
                state = PlayerMenuState(
                    stream = stream,
                    chapters = extras.chapters,
                    positionMs = session.positionMs,
                    speed = session.speed,
                    zoom = zoom,
                    maxBitrate = limit,
                    automaticBitrate = if (manualQuality) device.let { if (session.onHomeNetwork) it.homeBitrate else it.awayBitrate } else limit,
                    manualQuality = manualQuality,
                    style = profileSettings.subtitles,
                    delayMs = delayMs,
                    sleep = sleep,
                    episode = extras.seriesId != null,
                    nowMs = SystemClock.elapsedRealtime(),
                    soundFromServer = session.soundFromServer,
                    ownSpeed = !inGroup,
                    together = if (request.main == null && container.mayTogether(profile) != TogetherAccess.NONE) {
                        group?.takeIf { inGroup }?.let { stringResource(R.string.together_mark, it.count) } ?: stringResource(R.string.nav_together)
                    } else {
                        null
                    },
                    audioDelayMs = audioDelay.ms,
                    audioOutput = audioOutput,
                    find = if (canFind && request.main == null) {
                        find ?: FindSubtitles(findLanguages(interfaceLanguage, stream))
                    } else {
                        null
                    },
                ),
                episodes = extras.seriesId?.let { seriesId ->
                    { closePanel ->
                        LaunchedEffect(seriesId) {
                            if (seasons.seasons.isEmpty()) guarded { library?.seasons(seriesId) }?.let { found -> seasons = seasons.copy(seasons = found, playingSeason = extras.season) }
                        }
                        SeasonPanel(
                            state = seasons,
                            images = images,
                            onSeason = { season ->
                                scope.launch { guarded { library?.episodes(seriesId, season.id) }?.let { found -> seasons = seasons.copy(episodes = seasons.episodes + (season.id to found)) } }
                            },
                            onPlay = { episode ->
                                app.idleEpisodes = 0
                                app.playNext(profile.id, episode.playRequest(fromStart = episode.played).copy(seenSeries = null), session.stop())
                            },
                            onClose = closePanel,
                        )
                    }
                },
                actions = PlayerMenuActions(
                    audio = ::chooseAudio,
                    subtitle = ::chooseSubtitle,
                    style = { change -> settings.updateProfile(profile.id) { it.copy(subtitles = change(it.subtitles)) } },
                    delay = { ms ->
                        delayMs = ms
                        session.subtitleDelay.ms = ms
                    },
                    chapter = { session.seekTo(it) },
                    speed = { speed ->
                        session.setSpeed(speed)
                        extras.seriesId?.let { id -> settings.updateProfile(profile.id) { it.copy(seriesSpeed = it.seriesSpeed + (id to speed)) } }
                    },
                    zoom = { chosen -> settings.updateProfile(profile.id) { it.copy(zoom = chosen.key) } },
                    quality = { automatic, rate ->
                        manualQuality = !automatic
                        session.setMaxBitrate(rate, byHand = !automatic)
                    },
                    info = { infoRequested++ },
                    together = { app.togetherMenu = true },
                    sleep = ::setSleep,
                    soundFromServer = { on ->
                        app.soundFromServer = on
                        // The next episode fetched ahead was asked for with the other sound.
                        app.preload?.cancel()
                        app.preload = null
                        session.setSoundFromServer(on)
                    },
                    audioDelay = { ms -> settings.updateDevice { it.copy(audioDelays = if (ms == 0) it.audioDelays - audioOutput.name else it.audioDelays + (audioOutput.name to ms)) } },
                    sayAgain = { shortcut(MenuShortcut.SAY_AGAIN) },
                    find = { language ->
                        searching?.cancel()
                        val languages = findLanguages(interfaceLanguage, stream)
                        find = FindSubtitles(languages, language)
                        searching = scope.launch {
                            val found = guarded { playbackApi?.findSubtitles(request.itemId, language) }
                            find = FindSubtitles(languages, language, found, failed = found == null)
                        }
                    },
                    download = { subtitle ->
                        notice = R.string.find_subtitles_loading
                        scope.launch {
                            val shown = guarded { playbackApi?.downloadSubtitle(request.itemId, subtitle.id) } == true && session.showDownloadedSubtitle()
                            notice = if (shown) null else R.string.find_subtitles_missing
                        }
                    },
                ),
                onClose = close,
            )
        },
        imageLoader = images.loader,
        surface = { controlsVisible -> Surface(session, zoom, cues, profileSettings.subtitles, controlsVisible, ABOVE_CONTROLS) },
        infoRequests = infoRequested,
        seekStepMs = device.seekSeconds * 1000L,
        screensaver = { saver, close ->
            ScreensaverHost(saver, library, profileSettings.screensaverUnwatched, profileSettings.screensaverMaxAge, images, close)
        },
    )
    if (asksLeave) {
        LeaveQuestion(
            onLeave = leave,
            onStop = {
                together.stopForAll()
                exit()
            },
            onDismiss = { asksLeave = false },
        )
    }
}

/** While this is on screen, "Sign in once more" leads back to [destination]. */
@Composable
internal fun ResumePoint(app: AppViewModel, destination: () -> Destination) {
    val current by rememberUpdatedState(destination)
    DisposableEffect(app) {
        val point = { current() }
        app.resumePoint = point
        onDispose { if (app.resumePoint === point) app.resumePoint = null }
    }
}

/** While something plays, the TV neither starts its own screensaver nor switches itself off; paused it may. */
@Composable
internal fun KeepAwake(session: PlaybackSession) {
    var playing by remember(session) { mutableStateOf(session.player.isPlaying) }
    DisposableEffect(session) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }
        session.player.addListener(listener)
        onDispose { session.player.removeListener(listener) }
    }
    if (playing) Box(Modifier.keepScreenOn())
}

@OptIn(UnstableApi::class)
@Composable
internal fun Surface(session: PlaybackSession, zoom: Zoom, cues: List<Cue>, style: SubtitleStyle, raised: Boolean, above: Dp = 150.dp) {
    val state by session.state.collectAsStateWithLifecycle()
    if (state is PlaybackSession.State.Playing) {
        Box(Modifier.fillMaxSize()) {
            ContentFrame(player = session.player, modifier = Modifier.fillMaxSize(), contentScale = zoom.scale)
            Subtitles(cues, style, raised = raised, above = above)
        }
    }
    KeepAwake(session)
}

internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun snapshot(session: PlaybackSession, title: String, extras: PlaybackExtras): PlayerUi {
    val state = session.state.value
    val playing = state is PlaybackSession.State.Playing
    return PlayerUi(
        title = title,
        loading = state is PlaybackSession.State.Loading,
        failure = (state as? PlaybackSession.State.Failed)?.reason,
        playing = playing && session.player.playWhenReady,
        positionMs = session.positionMs,
        durationMs = if (playing) session.player.duration.coerceAtLeast(0) else 0,
        chapters = extras.chapters.map { it.startMs },
        endsAtMs = if (playing && session.player.duration > 0) {
            System.currentTimeMillis() + ((session.player.duration - session.positionMs).coerceAtLeast(0) / session.speed.coerceAtLeast(0.1f)).toLong()
        } else {
            null
        },
        speed = session.speed,
    )
}

/** The line above a suggestion after a film: why this one, and when it starts. */
@Composable
private fun suggestionText(why: Suggestion, seconds: Int): String = when (why.reason) {
    Suggestion.Reason.FILM_SERIES -> stringResource(R.string.suggest_film_series, why.name.orEmpty(), seconds)
    Suggestion.Reason.SIMILAR -> stringResource(R.string.suggest_similar, why.name.orEmpty(), seconds)
    Suggestion.Reason.WELL_RATED -> stringResource(R.string.suggest_rated, seconds)
}

/** Languages worth searching subtitles in: the app's, the one spoken, those of other tracks, English. */
internal fun findLanguages(interfaceLanguage: String, stream: PlaybackStream?): List<String> {
    val spoken = stream?.audioTracks?.firstOrNull { it.index == stream.audioIndex }?.language
    return (listOf(interfaceLanguage, spoken) + stream?.audioTracks.orEmpty().map { it.language } + "eng").filterNotNull().map(Languages::normalize).distinct()
}

/** An expired proxy session is noticed by the session itself; here it only means no answer. */
private suspend fun <T> guarded(block: suspend () -> T?): T? = try {
    block()
} catch (_: ProxyExpiredException) {
    null
}

/** What the sound comes out of now; follows a soundbar or headphones being connected while watching. */
@Composable
private fun rememberAudioOutput(): AudioOutput {
    val context = LocalContext.current
    var output by remember { mutableStateOf(AudioOutput.current(context)) }
    DisposableEffect(context) {
        val manager = context.getSystemService(AudioManager::class.java)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) { output = AudioOutput.current(context) }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) { output = AudioOutput.current(context) }
        }
        manager?.registerAudioDeviceCallback(callback, null)
        onDispose { manager?.unregisterAudioDeviceCallback(callback) }
    }
    return output
}

private const val TICK_MS = 250L
private const val WAITING_SHOWN_MS = 750L

/** A film stopped for everybody this close to its end was simply over. */
private const val ENDING_MS = 15_000L
private const val PRELOAD_BEFORE_END_MS = 3 * 60_000L
private const val INTROS_TIMEOUT_MS = 3_000L
private const val SKIPPED_NOTICE_MS = 3_000L

/** The info overlay: how the film arrives, codecs, size, bitrate, the transcode reason and the time to the first picture. */
@OptIn(UnstableApi::class)
@Composable
fun infoLines(info: StreamInfo, decodedVideo: Format?, decodedAudio: Format?, firstPictureMs: Long?): List<InfoLine> {
    val lines = mutableListOf<InfoLine>()
    val locale = LocalConfiguration.current.locales[0]
    val delivery = when (info.delivery) {
        Delivery.DIRECT_PLAY -> R.string.player_delivery_direct_play
        Delivery.DIRECT_STREAM -> R.string.player_delivery_direct_stream
        Delivery.TRANSCODE -> R.string.player_delivery_transcode
    }
    lines += InfoLine(stringResource(R.string.player_info_delivery), stringResource(delivery))

    val source = listOfNotNull(
        info.videoCodec?.let(::codecName),
        if (info.width != null && info.height != null) "${info.width}×${info.height}" else null,
        info.videoRange?.takeIf { it != "SDR" },
    ).joinToString(" ")
    val target = decodedVideo?.takeIf { info.delivery == Delivery.TRANSCODE }?.let { format ->
        listOfNotNull(mimeCodec(format.sampleMimeType), if (format.width > 0) "${format.width}×${format.height}" else null).joinToString(" ")
    } ?: info.targetVideoCodec?.let(::codecName)
    lines += InfoLine(stringResource(R.string.player_info_video), if (target != null) "$source → $target" else source)

    val audioSource = listOfNotNull(info.audioCodec?.let(::codecName), info.audioChannels?.let(::channels)).joinToString(" ")
    val audioTarget = info.targetAudioCodec?.let(::codecName)
        ?: decodedAudio?.takeIf { info.delivery == Delivery.TRANSCODE }?.let { mimeCodec(it.sampleMimeType) }?.takeIf { !audioSource.startsWith(it) }
    lines += InfoLine(stringResource(R.string.player_info_audio), if (audioTarget != null) "$audioSource → $audioTarget" else audioSource)

    val decodedBitrate = decodedVideo?.bitrate?.takeIf { it > 0 && info.delivery == Delivery.TRANSCODE }
    val bitrate = when {
        decodedBitrate != null -> stringResource(R.string.player_bitrate, mbit(decodedBitrate, locale))
        info.delivery == Delivery.TRANSCODE && info.maxBitrate != null -> stringResource(R.string.player_bitrate_max, mbit(info.maxBitrate!!, locale))
        info.bitrate != null -> stringResource(R.string.player_bitrate, mbit(info.bitrate!!, locale))
        else -> "–"
    }
    lines += InfoLine(stringResource(R.string.player_info_bitrate), bitrate)

    if (info.transcodeReasons.isNotEmpty()) {
        lines += InfoLine(stringResource(R.string.player_info_reason), info.transcodeReasons.map { reasonText(it) }.joinToString(", "))
    }
    firstPictureMs?.let {
        lines += InfoLine(stringResource(R.string.player_info_first_picture), stringResource(R.string.player_seconds, String.format(locale, "%.1f", it / 1000.0)))
    }
    return lines
}

@Composable
internal fun reasonText(reason: String): String = when (reason) {
    "ContainerNotSupported" -> stringResource(R.string.reason_container)
    "VideoCodecNotSupported" -> stringResource(R.string.reason_video_codec)
    "AudioCodecNotSupported" -> stringResource(R.string.reason_audio_codec)
    "SubtitleCodecNotSupported" -> stringResource(R.string.reason_subtitle)
    "VideoResolutionNotSupported" -> stringResource(R.string.reason_resolution)
    "VideoBitDepthNotSupported" -> stringResource(R.string.reason_bit_depth)
    "VideoRangeTypeNotSupported" -> stringResource(R.string.reason_hdr)
    "AudioChannelsNotSupported" -> stringResource(R.string.reason_channels)
    "ContainerBitrateExceedsLimit", "VideoBitrateNotSupported", "AudioBitrateNotSupported" -> stringResource(R.string.reason_bitrate)
    "VideoLevelNotSupported", "VideoProfileNotSupported" -> stringResource(R.string.reason_video_profile)
    // Rare reasons keep Jellyfin's name, split into words.
    else -> reason.replace(Regex("(?<=[a-z])(?=[A-Z])"), " ")
}

internal fun codecName(codec: String): String = when (codec.lowercase()) {
    "h264" -> "H.264"
    "hevc", "h265" -> "HEVC"
    "ac3" -> "AC-3"
    "eac3" -> "E-AC-3"
    "truehd" -> "TrueHD"
    "mpeg2video" -> "MPEG-2"
    else -> codec.uppercase()
}

private fun mimeCodec(mime: String?): String? = when (mime) {
    null -> null
    "video/avc" -> "H.264"
    "video/hevc" -> "HEVC"
    "video/av01" -> "AV1"
    "video/x-vnd.on2.vp9" -> "VP9"
    "audio/mp4a-latm" -> "AAC"
    "audio/ac3" -> "AC-3"
    "audio/eac3", "audio/eac3-joc" -> "E-AC-3"
    else -> mime.substringAfter('/').uppercase()
}

private fun channels(count: Int): String = when (count) {
    1 -> "1.0"
    2 -> "2.0"
    6 -> "5.1"
    8 -> "7.1"
    else -> "$count ch"
}

internal fun mbit(bitsPerSecond: Int, locale: Locale): String = String.format(locale, "%.1f", bitsPerSecond / 1_000_000.0)
