package io.github.blackrelaxoo.foyarr.livetv

import io.github.blackrelaxoo.foyarr.player.ResumePoint
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.inVideo
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.common.Progress
import io.github.blackrelaxoo.foyarr.core.data.livetv.Channel
import io.github.blackrelaxoo.foyarr.core.data.livetv.Program
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.player.AudioDelay
import io.github.blackrelaxoo.foyarr.core.player.FoyarrPlayer
import io.github.blackrelaxoo.foyarr.core.player.PlayOptions
import io.github.blackrelaxoo.foyarr.core.player.PlaybackSession
import io.github.blackrelaxoo.foyarr.core.player.SubtitleDelay
import io.github.blackrelaxoo.foyarr.core.player.SubtitleSupport
import io.github.blackrelaxoo.foyarr.details.rememberImages
import io.github.blackrelaxoo.foyarr.player.PanelHost
import io.github.blackrelaxoo.foyarr.player.PlayerMenu
import io.github.blackrelaxoo.foyarr.player.PlayerMenuActions
import io.github.blackrelaxoo.foyarr.player.PlayerMenuState
import io.github.blackrelaxoo.foyarr.player.RefreshRate
import io.github.blackrelaxoo.foyarr.player.Surface
import io.github.blackrelaxoo.foyarr.player.Zoom
import io.github.blackrelaxoo.foyarr.player.InfoPanel
import io.github.blackrelaxoo.foyarr.player.findActivity
import io.github.blackrelaxoo.foyarr.player.infoLines
import io.github.blackrelaxoo.foyarr.remote.NowPlaying
import io.github.blackrelaxoo.foyarr.remote.RemoteControlled
import io.github.blackrelaxoo.foyarr.remote.RemoteTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** One channel after the other: the tuner of the last is given back before the next is asked for. */
private class LiveTuner(private val context: Context, private val container: AppContainer, private val profile: Profile, private val scope: CoroutineScope) {
    private var last: PlaybackSession? = null

    /** Null when the profile was signed out meanwhile. */
    fun tune(channelId: String, direct: Boolean, maxBitrate: Int?, soundFromServer: Boolean): PlaybackSession? {
        val before = last?.stop()
        last = null
        val api = container.playback(profile) ?: return null
        val settings = container.settings
        val delay = SubtitleDelay()
        return PlaybackSession(
            player = FoyarrPlayer.create(context, container.httpClient, delay, null, settings.device.value.advanced, AudioDelay()),
            api = api,
            capabilities = { container.capabilities.tuned(settings.device.value.advanced) },
            scope = scope,
            reportScope = container.backgroundScope,
            bitrateLimits = { container.bitrateLimits() },
            subtitleSupport = { settings.device.value.let { SubtitleSupport(pgs = it.pgsDirect, ass = it.assDirect) } },
            subtitleDelay = delay,
            soundFromServer = soundFromServer,
        ).also {
            last = it
            it.start(channelId, 0, PlayOptions(direct = direct, maxBitrate = maxBitrate), live = true, after = before)
        }
    }

    fun stop(): Job? = last?.stop()
}

/**
 * Watching a channel. Up and Down (and the channel keys) change it, the number keys choose one,
 * Left lists them, OK shows what is on and then the options. The card changes at once; the
 * picture follows when the person stops flipping, so every channel in between costs no tuner.
 */
@Composable
fun LivePlayerRoute(container: AppContainer, app: AppViewModel, profile: Profile, start: Destination.LivePlayer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { Dispatchers.Main.immediate }
    val model = liveTvModel(container, profile)
    val state by model.state.collectAsStateWithLifecycle()
    val guide by model.guide.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    val device by container.settings.device.collectAsStateWithLifecycle()
    val settings by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    val images = rememberImages(container, profile)
    val now = rememberNow()

    /** What the card shows, and what the picture is or will be. */
    var wanted by remember { mutableStateOf(start.channelId) }
    var tuned by remember { mutableStateOf(start.channelId) }
    var attempt by remember { mutableIntStateOf(0) }
    var failures by remember { mutableIntStateOf(0) }
    /** This channel's direct stream did not play here: the server converts it. */
    var convert by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf<Int?>(null) }
    var qualityByHand by remember { mutableStateOf(false) }
    var soundFromServer by remember { mutableStateOf(false) }
    var session by remember { mutableStateOf<PlaybackSession?>(null) }
    val tuner = remember { LiveTuner(context, container, profile, scope) }

    LaunchedEffect(Unit) { model.refresh() }
    LaunchedEffect(wanted) {
        if (wanted == tuned) return@LaunchedEffect
        delay(ZAP_MS)
        convert = false
        failures = 0
        tuned = wanted
    }
    LaunchedEffect(tuned, attempt, convert, device.liveDirect) {
        session = tuner.tune(tuned, direct = device.liveDirect && !convert, maxBitrate = quality, soundFromServer = soundFromServer)
        if (session == null) app.backToProfiles(profile.id)
        container.settings.updateProfile(profile.id) { it.copy(lastChannel = tuned) }
    }
    LaunchedEffect(wanted, now, state.channels != null) { if (state.channels != null) model.need(listOf(wanted), now, now + GuideGrid.HOUR_MS * 3) }
    DisposableEffect(tuner) {
        onDispose {
            container.nowPlaying.value = null
            tuner.stop()
        }
    }
    LaunchedEffect(tuner) {
        // The signal comes from a network thread, the player lives on the main thread.
        withContext(Dispatchers.Main.immediate) { container.proxyMonitor.challenges.collect { session?.proxyExpired() } }
    }
    val leave = {
        tuner.stop()
        app.back(profile.id)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        // Away from the app nobody watches, and others may need the tuner.
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) leave() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val current = session
    val playback = current?.state?.collectAsStateWithLifecycle()?.value ?: PlaybackSession.State.Loading
    val firstPicture = current?.firstPictureMs?.collectAsStateWithLifecycle()?.value
    ResumePoint(app) { Destination.LivePlayer(profile.id, wanted) }
    LaunchedEffect(playback) {
        when (playback) {
            is PlaybackSession.State.Expired -> app.go(Destination.SignInAgain(Destination.LivePlayer(profile.id, wanted)))
            is PlaybackSession.State.Failed -> if (failures < RETRIES.size && playback.reason != PlaybackSession.Failure.UNAVAILABLE) {
                delay(RETRIES[failures])
                failures++
                // A stream this TV cannot decode does not get better by asking again.
                if (playback.reason == PlaybackSession.Failure.PLAYER && !convert) convert = true else attempt++
            }
            else -> Unit
        }
    }
    LaunchedEffect(firstPicture) {
        // Playing well for a while: a later break may be tried as often again.
        if (firstPicture == null) return@LaunchedEffect
        delay(SETTLED_MS)
        failures = 0
    }
    val activity = remember(context) { context.findActivity() }
    LaunchedEffect(firstPicture, device.matchRefreshRate) {
        val rate = current?.decodedVideo()?.frameRate?.takeIf { it > 0 }
        if (device.matchRefreshRate && firstPicture != null && rate != null && activity != null) RefreshRate.apply(activity, rate, null)
    }
    DisposableEffect(activity) { onDispose { activity?.let(RefreshRate::reset) } }

    val channels = state.channels.orEmpty()
    val channel = channels.firstOrNull { it.id == wanted }
    val (onNow, next) = remember(guide, state.channels, wanted, now) { model.nowAndNext(wanted) }
    val paused = remember(current) { mutableStateOf(false) }
    LaunchedEffect(current, channel?.name) {
        while (current != null) {
            val playing = playback is PlaybackSession.State.Playing
            container.nowPlaying.value = NowPlaying(channel?.name.orEmpty(), !paused.value, 0, 0) {}.takeIf { playing || channel != null }
            delay(REMOTE_TICK_MS)
        }
    }

    fun pauseOrGoOn() {
        current?.togglePause()
        paused.value = current?.player?.playWhenReady == false
    }
    fun zap(by: Int) {
        LiveZapper.next(channels, wanted, by)?.let { wanted = it.id }
    }
    RemoteControlled(container.remote, object : RemoteTarget {
        override fun play() = if (paused.value) pauseOrGoOn() else Unit
        override fun pause() = if (paused.value) Unit else pauseOrGoOn()
        override fun togglePause() = pauseOrGoOn()
        override fun stop() = leave()
        override fun next() = zap(1)
        override fun previous() = zap(-1)

        // A channel has no beginning to go back to.
        override fun seekTo(positionMs: Long) = Unit
        override fun seekBy(deltaMs: Long) = Unit
        override fun audio(index: Int) {
            current?.selectAudio(index)
        }

        override fun subtitle(index: Int?) {
            current?.selectSubtitle(index)
        }
    })

    var recording by remember { mutableStateOf<Program?>(null) }
    val ui = LiveUi(
        channel = channel, name = channel?.name.orEmpty(), now = onNow, next = next, nowMs = now,
        loading = wanted != tuned || (playback !is PlaybackSession.State.Playing && playback !is PlaybackSession.State.Failed) || (firstPicture == null && channel?.radio != true && playback !is PlaybackSession.State.Failed),
        failure = (playback as? PlaybackSession.State.Failed)?.reason?.takeIf { wanted == tuned },
        retrying = failures < RETRIES.size && (playback as? PlaybackSession.State.Failed)?.reason != PlaybackSession.Failure.UNAVAILABLE,
        paused = paused.value,
        clock = device.clock.inVideo(),
    )
    LivePlayerScreen(
        ui = ui,
        channels = channels,
        images = images,
        onChannel = { wanted = it.id },
        onPause = ::pauseOrGoOn,
        onRetry = {
            failures = 0
            attempt++
        },
        onBack = leave,
        reduceMotion = device.reduceMotion,
        surface = { raised ->
            if (current != null) {
                val cues by current.cues.collectAsStateWithLifecycle()
                Surface(current, Zoom.of(settings.zoom), cues, settings.subtitles, raised)
            }
        },
        info = {
            val stream = (playback as? PlaybackSession.State.Playing)?.stream
            if (stream != null) InfoPanel(infoLines(stream.info, current?.decodedVideo(), current?.decodedAudio(), firstPicture))
        },
        menu = { showInfo, close ->
            val stream = (playback as? PlaybackSession.State.Playing)?.stream
            PlayerMenu(
                state = PlayerMenuState(
                    stream = stream, chapters = emptyList(), positionMs = 0, speed = 1f, zoom = Zoom.of(settings.zoom),
                    maxBitrate = if (qualityByHand) quality else current?.maxBitrate, automaticBitrate = if (qualityByHand) null else current?.maxBitrate, manualQuality = qualityByHand,
                    style = settings.subtitles, delayMs = current?.subtitleDelay?.ms ?: 0, soundFromServer = soundFromServer,
                    live = buildList {
                        if (paused.value) {
                            add(MenuAction(stringResource(R.string.live_back_to_live), "live-now", keepOpen = true) {
                                current?.toLive()
                                paused.value = false
                                close()
                            })
                        }
                        if (onNow != null && state.mayRecord) {
                            val timer = onNow.timerId
                            if (timer == null) add(MenuAction(stringResource(R.string.live_record), "live-record", keepOpen = true) { model.record(onNow); close() })
                            else add(MenuAction(stringResource(R.string.live_record_stop), "live-record-stop", keepOpen = true) { model.cancel(timer); close() })
                        }
                        if (onNow != null) add(MenuAction(stringResource(R.string.live_about), "live-about", keepOpen = true) { recording = onNow; close() })
                        add(MenuAction(stringResource(R.string.live_guide), "live-guide", keepOpen = true) { tuner.stop(); app.liveGuide(profile.id) })
                        if (channel != null) add(favouriteAction(channel, model))
                        add(MenuAction(stringResource(R.string.live_direct), "live-direct", ticked = device.liveDirect, keepOpen = true) {
                            convert = false
                            container.settings.updateDevice { it.copy(liveDirect = !it.liveDirect) }
                            close()
                        })
                    },
                ),
                actions = PlayerMenuActions(
                    audio = { current?.selectAudio(it) },
                    subtitle = { current?.selectSubtitle(it) },
                    style = { change -> container.settings.updateProfile(profile.id) { it.copy(subtitles = change(it.subtitles)) } },
                    delay = { ms -> current?.subtitleDelay?.ms = ms },
                    zoom = { zoom -> container.settings.updateProfile(profile.id) { it.copy(zoom = zoom.key) } },
                    quality = { automatic, rate ->
                        qualityByHand = !automatic
                        quality = rate.takeIf { !automatic }
                        if (automatic) attempt++ else current?.setMaxBitrate(rate)
                    },
                    info = showInfo,
                    soundFromServer = { on ->
                        soundFromServer = on
                        current?.setSoundFromServer(on)
                    },
                ),
                onClose = close,
            )
        },
        covered = recording != null,
        overlay = {
            RecordingNotice(notice, model::noticeShown)
            recording?.let { program -> ProgramMenu(guide[program.channelId]?.firstOrNull { it.id == program.id } ?: program, channel, state, model, onWatch = null) { recording = null } }
        },
    )
}

/** Everything the channel player shows around the picture. */
data class LiveUi(
    val channel: Channel?,
    val name: String,
    val now: Program? = null,
    val next: Program? = null,
    val nowMs: Long = 0,
    val loading: Boolean = false,
    val failure: PlaybackSession.Failure? = null,
    val retrying: Boolean = false,
    val paused: Boolean = false,
    val clock: Boolean = false,
)

private enum class LivePanel { CHANNELS, OPTIONS }

@Composable
fun LivePlayerScreen(
    ui: LiveUi,
    channels: List<Channel>,
    images: Images,
    onChannel: (Channel) -> Unit,
    onPause: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    surface: @Composable (raised: Boolean) -> Unit,
    info: @Composable () -> Unit = {},
    menu: @Composable (showInfo: () -> Unit, close: () -> Unit) -> Unit = { _, _ -> },
    /** A menu of the caller is open: the keys belong to it. */
    covered: Boolean = false,
    /** Setting "Reduce motion": the options fade instead of sliding. */
    reduceMotion: Boolean = false,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    Loading(ui.loading && ui.failure == null)
    val focus = remember { FocusRequester() }
    var panel by remember { mutableStateOf<LivePanel?>(null) }
    var card by remember { mutableStateOf(true) }
    var keys by remember { mutableIntStateOf(0) }
    var infoShown by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    val open = panel != null || covered

    LaunchedEffect(keys, ui.channel?.id, ui.loading, ui.paused) {
        if (ui.loading || ui.paused || keys > 0) card = true
        if (ui.loading || ui.paused) return@LaunchedEffect
        delay(CARD_MS)
        card = false
    }
    LaunchedEffect(typed) {
        if (typed.isEmpty()) return@LaunchedEffect
        delay(NUMBER_MS)
        LiveZapper.numbered(channels, typed)?.let(onChannel)
        typed = ""
    }
    LaunchedEffect(open) { if (!open) runCatching { focus.requestFocus() } }

    fun zap(by: Int) {
        LiveZapper.next(channels, ui.channel?.id.orEmpty(), by)?.let(onChannel)
    }

    BackHandler(enabled = !open) {
        when {
            typed.isNotEmpty() -> typed = ""
            infoShown -> infoShown = false
            card && ui.failure == null && !ui.loading && !ui.paused -> card = false
            else -> onBack()
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(FoyarrColors.Background)
            .focusRequester(focus)
            .focusable()
            .testTag("live-player")
            .onPreviewKeyEvent { event ->
                if (open) return@onPreviewKeyEvent false
                val digit = DIGITS[event.key]
                if (digit == null && event.key !in LIVE_KEYS) return@onPreviewKeyEvent false
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                val first = event.nativeKeyEvent.repeatCount == 0
                val cardShown = card
                if (digit != null) {
                    if (first && typed.length < NUMBER_LENGTH) typed += digit
                    return@onPreviewKeyEvent true
                }
                when (event.key) {
                    // Holding keeps flipping; only the card follows until the key is let go.
                    Key.DirectionUp, Key.ChannelUp, Key.PageUp -> { zap(1); keys++ }
                    Key.DirectionDown, Key.ChannelDown, Key.PageDown -> { zap(-1); keys++ }
                    Key.DirectionLeft -> if (first) panel = LivePanel.CHANNELS
                    Key.DirectionRight, Key.Menu -> if (first) panel = LivePanel.OPTIONS
                    Key.Info -> if (first) infoShown = !infoShown
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> if (first) {
                        val wants = when (event.key) { Key.MediaPlay -> ui.paused; Key.MediaPause -> !ui.paused; else -> true }
                        if (wants) onPause()
                        keys++
                    }
                    else -> if (first) {
                        when {
                            typed.isNotEmpty() -> {
                                LiveZapper.numbered(channels, typed)?.let(onChannel)
                                typed = ""
                            }
                            ui.failure != null -> onRetry()
                            ui.paused -> onPause()
                            cardShown && !ui.loading -> panel = LivePanel.OPTIONS
                            else -> keys++
                        }
                    }
                }
                true
            },
    ) {
        surface(card && ui.failure == null)
        ui.failure?.let { LiveFailure(it, ui) }
        if (ui.channel?.radio == true && ui.failure == null) {
            Box(Modifier.align(Alignment.Center)) { ChannelLogo(ui.channel, images, 220.dp, 124.dp) }
        }
        if ((card || ui.loading) && ui.failure == null) ChannelCard(ui, images, Modifier.align(Alignment.BottomStart))
        if (typed.isNotEmpty()) {
            val found = LiveZapper.numbered(channels, typed)
            Text(
                listOfNotNull(typed, found?.name).joinToString("   "), style = FoyarrType.Step, color = FoyarrColors.Text,
                modifier = Modifier.align(Alignment.TopStart).padding(FoyarrDimens.SideMargin).background(SHADE, RoundedCornerShape(8.dp)).padding(horizontal = 18.dp, vertical = 10.dp).testTag("live-number"),
            )
        }
        if (infoShown) Box(Modifier.align(Alignment.TopEnd)) { info() }
        if (ui.clock && card && !infoShown) io.github.blackrelaxoo.foyarr.common.Clock(Modifier.align(Alignment.TopEnd).padding(top = 30.dp, end = FoyarrDimens.SideMargin))
        when (panel) {
            LivePanel.CHANNELS -> ItemMenu(
                title = stringResource(R.string.live_channels),
                wide = true,
                actions = channels.map { one ->
                    val on = one.now?.takeIf { it.airing(ui.nowMs) }?.title
                    MenuAction(listOfNotNull(channelName(one) + if (one.favorite) " ★" else "", on).joinToString("  ·  "), "live-channel-${one.name}", selected = one.id == ui.channel?.id) { onChannel(one) }
                },
                onDismiss = { panel = null },
            )
            LivePanel.OPTIONS, null -> Unit
        }
        PanelHost(panel == LivePanel.OPTIONS, reduceMotion) { menu({ infoShown = true }) { panel = null } }
        overlay()
    }
}

/** The channel, what is on, how far it is, and what comes next. */
@Composable
private fun ChannelCard(ui: LiveUi, images: Images, modifier: Modifier) {
    Box(modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))).padding(start = FoyarrDimens.SideMargin, end = FoyarrDimens.SideMargin, top = 60.dp, bottom = 30.dp).testTag("live-card")) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            if (ui.channel?.logo != null) ChannelLogo(ui.channel, images, 110.dp, 62.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val state = when { ui.loading -> stringResource(R.string.live_tuning); ui.paused -> stringResource(R.string.live_paused); else -> null }
                Text(
                    listOfNotNull(ui.channel?.let { channelName(it) } ?: ui.name, state).joinToString("  ·  "),
                    style = FoyarrType.Body, color = FoyarrColors.TextSecondary, maxLines = 1, modifier = Modifier.testTag("live-card-channel"),
                )
                Text(ui.now?.title ?: stringResource(R.string.live_no_information), style = FoyarrType.Step, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ui.now?.let { now ->
                    Text(
                        listOfNotNull(timeRange(now.startMs, now.endMs, ui.nowMs), programDetail(now), if (now.recorded) "● " + stringResource(R.string.live_running) else null).joinToString("  ·  "),
                        style = FoyarrType.Small, color = FoyarrColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Progress(now.progress(ui.nowMs), Modifier.width(420.dp).padding(vertical = 4.dp))
                }
                ui.next?.let { Text(stringResource(R.string.live_next, clockTime(it.startMs), it.title), style = FoyarrType.Small, color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
private fun LiveFailure(failure: PlaybackSession.Failure, ui: LiveUi) {
    Column(Modifier.fillMaxHeight().padding(horizontal = FoyarrDimens.SideMargin), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        ui.channel?.let { Text(channelName(it), style = FoyarrType.Body, color = FoyarrColors.TextSecondary) }
        val text = if (failure == PlaybackSession.Failure.UNAVAILABLE) R.string.live_failed_tuner else R.string.live_failed_stream
        Text(stringResource(text), style = FoyarrType.Step, color = FoyarrColors.Text, modifier = Modifier.testTag("live-failed"))
        Text(stringResource(if (ui.retrying) R.string.live_failed_retrying else R.string.live_failed_hint), style = FoyarrType.Body, color = FoyarrColors.TextMuted)
    }
}

private val SHADE = Color.Black.copy(alpha = 0.7f)
private val DIGITS = mapOf(
    Key.Zero to '0', Key.One to '1', Key.Two to '2', Key.Three to '3', Key.Four to '4', Key.Five to '5', Key.Six to '6', Key.Seven to '7', Key.Eight to '8', Key.Nine to '9',
    Key.NumPad0 to '0', Key.NumPad1 to '1', Key.NumPad2 to '2', Key.NumPad3 to '3', Key.NumPad4 to '4', Key.NumPad5 to '5', Key.NumPad6 to '6', Key.NumPad7 to '7', Key.NumPad8 to '8', Key.NumPad9 to '9',
)
private val LIVE_KEYS = setOf(
    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.ChannelUp, Key.ChannelDown, Key.PageUp, Key.PageDown, Key.Menu, Key.Info,
    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause, Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar,
)
private const val ZAP_MS = 600L
private const val CARD_MS = 4_000L
private const val NUMBER_MS = 1_500L
private const val NUMBER_LENGTH = 5
private const val SETTLED_MS = 60_000L
private const val REMOTE_TICK_MS = 1_000L
private val RETRIES = listOf(1_000L, 4_000L, 10_000L)
