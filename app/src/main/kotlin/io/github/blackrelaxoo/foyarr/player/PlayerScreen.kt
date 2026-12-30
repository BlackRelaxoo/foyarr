package io.github.blackrelaxoo.foyarr.player

import io.github.blackrelaxoo.foyarr.common.LogoRoom
import io.github.blackrelaxoo.foyarr.common.PauseInfo
import io.github.blackrelaxoo.foyarr.common.PauseScreen
import io.github.blackrelaxoo.foyarr.common.TitleArt
import io.github.blackrelaxoo.foyarr.common.ScreensaverState
import io.github.blackrelaxoo.foyarr.common.screensaverKey
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrMotion
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberAnimationsEnabled
import io.github.blackrelaxoo.foyarr.core.player.PlaybackSession
import java.util.Locale
import java.util.Date
import kotlinx.coroutines.delay

/** A snapshot of the player for the screen, polled four times a second. */
data class PlayerUi(
    val title: String,
    val loading: Boolean,
    val failure: PlaybackSession.Failure?,
    val playing: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    /** Below the title: "S1 E2 · Series". */
    val subtitle: String? = null,
    /** A segment the person may skip now (setting "Ask"). */
    val skip: SegmentKind? = null,
    /** A segment that was just skipped automatically, shown for a moment. */
    val skipped: SegmentKind? = null,
    val next: NextCard? = null,
    val stillWatching: Boolean = false,
    val chapters: List<Long> = emptyList(),
    /** When playback ends at the current position and speed (wall clock), null while unknown. */
    val endsAtMs: Long? = null,
    val speed: Float = 1f,
    /** What the pause screen shows (W1); null: no pause screen. */
    val pause: PauseInfo? = null,
    /** The sleep timer's line ("Sleep in 23 min"), null while off. */
    val sleep: String? = null,
    /** How dark the picture gets in the sleep timer's last minute: 0 none, 1 black. */
    val sleepDim: Float = 0f,
    /** Cinema mode: an intro or trailer plays, and OK goes on to the film. */
    val skipIntros: Boolean = false,
    /** The time of day at the top right while the controls or the pause screen show (setting "Clock"). */
    val clock: Boolean = false,
    /** The card during the credits (W20), null when they do not run or it was hidden. */
    val credits: CreditsInfo? = null,
    /** A short message at the top left, such as "No subtitles for this part". */
    val notice: String? = null,
    /** Previous and next in the control row; null where there is neither (a film without chapters). */
    val steps: Steps? = null,
    /** The control row offers the season overview. */
    val episodes: Boolean = false,
    /** Watching together: "Together · 3", beside the clock while the controls show; null when alone. */
    val together: String? = null,
)

/** The card during the credits: what comes next and the seconds until it starts. */
data class NextCard(val title: String, val label: String?, val secondsLeft: Int, val image: String?, val episode: Boolean, /** Of the whole countdown, for the ring. */ val left: Float = 1f, /** After a film: the line above the title, with the seconds. */ val reason: String? = null, /** The address of the title's logo, not for an episode. */ val logo: String? = null)

data class InfoLine(val label: String, val value: String)

/**
 * The player: video, a quiet control bar while keys are pressed or playback is paused, and
 * overlays. On the timeline OK plays and pauses (or skips, or plays the next episode while that is
 * offered); Left and Right pick a new position with preview pictures, faster the longer they are
 * held; OK jumps there, Back returns, and a short pause jumps too.
 *
 * With the controls hidden, Up and Down only show them. With them visible, Down goes from the
 * timeline to the row of icons and Up back; Left and Right choose there, OK acts or opens a panel
 * from the right. Back closes a panel first, then hides the controls, then leaves. The Menu key
 * opens "More" and Info the playback info, on remotes that have them.
 */
@Composable
fun PlayerScreen(
    ui: PlayerUi,
    info: List<InfoLine>,
    onTogglePause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onBack: () -> Unit,
    /** The picture and subtitles; told whether the controls cover the bottom, so subtitles can move up. */
    surface: @Composable (controlsVisible: Boolean) -> Unit,
    onSkip: () -> Unit = {},
    onPlayNext: () -> Unit = {},
    onCancelNext: () -> Unit = {},
    onHideCredits: () -> Unit = {},
    /** A remote key that acts at once instead of opening the options. */
    onShortcut: (MenuShortcut) -> Unit = {},
    onStillWatching: (Boolean) -> Unit = {},
    onKey: () -> Unit = {},
    preview: (@Composable (Long) -> Unit)? = null,
    menu: (@Composable (close: () -> Unit) -> Unit)? = null,
    imageLoader: ImageLoader? = null,
    /** Counts up when the options ask to show the playback info. */
    infoRequests: Int = 0,
    /** One press of Left or Right; holding gets faster from there. */
    seekStepMs: Long = 10_000,
    /** The screensaver after the pause screen; it gets the state it shows and how to close. */
    screensaver: (@Composable (ScreensaverState, close: () -> Unit) -> Unit)? = null,
    pauseScreenMs: Long = PAUSE_SCREEN_MS,
    pauseSaverMs: Long = PAUSE_SAVER_MS,
    /** Android key codes that open the audio or subtitle choice at once. */
    shortcutKeys: Map<Int, MenuShortcut> = emptyMap(),
    /** Called before a panel opens: which one. */
    onMenuStart: (PlayerPanel) -> Unit = {},
    /** The control row's next (true) or previous (false) episode or chapter. */
    onStep: (next: Boolean) -> Unit = {},
    /** Setting "Reduce motion": panels fade instead of sliding. */
    reduceMotion: Boolean = false,
    /** A menu or question lies over the player and has the keys; afterwards they come back here. */
    covered: Boolean = false,
) {
    Loading(ui.loading && ui.failure == null)
    val focus = remember { FocusRequester() }
    var infoShown by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var keyPresses by remember { mutableIntStateOf(0) }
    var controlsShown by remember { mutableStateOf(true) }
    val panelWidth = remember { mutableStateOf(0.dp) }
    val requesters = remember { PlayerControl.entries.associateWith { FocusRequester() } }
    // The focused icon of the control row; null while the timeline has the keys.
    var icon by remember { mutableStateOf<PlayerControl?>(null) }
    // Where Down leads: the icon used last, as long as the controls stay.
    var lastIcon by remember { mutableStateOf(PlayerControl.PLAY) }
    // The icon a panel was opened with; the focus returns to it.
    var openedWith by remember { mutableStateOf<PlayerControl?>(null) }
    var seekTarget by remember { mutableStateOf<Long?>(null) }
    var seekKeys by remember { mutableIntStateOf(0) }
    val current by rememberUpdatedState(ui)
    val seekTo by rememberUpdatedState(onSeekTo)
    val nowCovered by rememberUpdatedState(covered)
    var pauseShown by remember { mutableStateOf(false) }
    var saverShown by remember { mutableStateOf(false) }
    val saver = remember { ScreensaverState() }

    // Paused and untouched: after 30 s the pause screen, after 5 more minutes the screensaver (W1).
    val pausedQuietly = !ui.playing && !ui.loading && ui.failure == null && !menuOpen && !ui.stillWatching && ui.next == null && ui.pause != null
    LaunchedEffect(pausedQuietly, keyPresses) {
        pauseShown = false
        saverShown = false
        if (!pausedQuietly) return@LaunchedEffect
        delay(pauseScreenMs)
        pauseShown = true
        if (screensaver == null) return@LaunchedEffect
        delay(pauseSaverMs)
        saverShown = true
    }

    // Shown on every key; hidden after 4 seconds while playing (8 while choosing an icon); paused they stay until Back.
    LaunchedEffect(keyPresses, ui.playing, menuOpen) {
        controlsShown = true
        if (ui.playing && !menuOpen) {
            delay(if (icon != null || openedWith != null) CHOOSING_MS else CONTROLS_MS)
            controlsShown = false
        }
    }
    // A chosen position is taken after a short pause, so a single press works like a skip.
    LaunchedEffect(seekKeys) {
        val target = seekTarget ?: return@LaunchedEffect
        delay(SEEK_COMMIT_MS)
        seekTo(target)
        seekTarget = null
    }
    LaunchedEffect(infoRequests) { if (infoRequests > 0) infoShown = true }

    fun commitSeek() {
        seekTarget?.let(onSeekTo)
        seekTarget = null
    }

    fun moveSeek(direction: Int, repeat: Int) {
        val duration = current.durationMs.takeIf { it > 0 } ?: return
        val from = seekTarget ?: current.positionMs
        seekTarget = (from + direction * seekStep(repeat, seekStepMs)).coerceIn(0, duration)
        seekKeys++
    }

    // A panel has the screen for itself: subtitles go back down, and nothing lies under it.
    val controlsVisible = !menuOpen && ((controlsShown && !pauseShown) || ui.loading || seekTarget != null)
    LaunchedEffect(controlsVisible, menuOpen) {
        if (menuOpen) {
            icon = null
        } else if (!controlsVisible) {
            icon = null
            lastIcon = PlayerControl.PLAY
            if (!nowCovered) runCatching { focus.requestFocus() }
        }
    }
    LaunchedEffect(menuOpen) {
        if (menuOpen || nowCovered) return@LaunchedEffect
        val target = openedWith?.let(requesters::get)
        if (target != null) {
            // The row comes back with the next layout.
            repeat(FOCUS_TRIES) {
                if (runCatching { target.requestFocus() }.getOrDefault(false)) {
                    openedWith = null
                    return@LaunchedEffect
                }
                withFrameNanos {}
            }
            openedWith = null
        }
        runCatching { focus.requestFocus() }
    }

    fun openPanel(panel: PlayerPanel, with: PlayerControl? = null) {
        commitSeek()
        openedWith = with
        onMenuStart(panel)
        menuOpen = true
    }

    fun act(control: PlayerControl) {
        when (control) {
            PlayerControl.PLAY -> onTogglePause()
            PlayerControl.PREVIOUS -> onStep(false)
            PlayerControl.NEXT -> onStep(true)
            PlayerControl.TRACKS -> openPanel(PlayerPanel.TRACKS, control)
            PlayerControl.EPISODES -> openPanel(PlayerPanel.EPISODES, control)
            PlayerControl.MORE -> openPanel(PlayerPanel.MORE, control)
        }
    }
    LaunchedEffect(covered) { if (!covered) runCatching { focus.requestFocus() } }
    BackHandler(enabled = !menuOpen && !covered) {
        onKey()
        when {
            pauseShown -> keyPresses++
            ui.failure != null -> onBack()
            seekTarget != null -> seekTarget = null
            ui.stillWatching -> onStillWatching(false)
            ui.next != null -> onCancelNext()
            ui.credits != null -> onHideCredits()
            infoShown -> infoShown = false
            // While it loads they stay up: a server that takes its time must not hold anybody here.
            controlsVisible && !ui.loading -> controlsShown = false
            else -> onBack()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(FoyarrColors.Background)
            .focusRequester(focus)
            .focusable()
            .testTag("player")
            .onPreviewKeyEvent { event ->
                if (menuOpen) return@onPreviewKeyEvent false
                // The screensaver takes every key; any of them closes it, back to the pause screen.
                if (saverShown) return@onPreviewKeyEvent screensaverKey(event, saver, onOpen = { saverShown = false }, onClose = { saverShown = false })
                val shortcut = shortcutKeys[event.nativeKeyEvent.keyCode]
                if (shortcut != null && menu != null && !ui.stillWatching) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        onKey()
                        keyPresses++
                        commitSeek()
                        val panel = shortcut.panel
                        if (panel != null) openPanel(panel) else onShortcut(shortcut)
                    }
                    return@onPreviewKeyEvent true
                }
                // On the icons, Left, Right and OK belong to them.
                if (icon != null && !ui.stillWatching && event.key in ICON_KEYS) {
                    val up = event.key == Key.DirectionUp
                    if (event.type == KeyEventType.KeyDown) {
                        onKey()
                        keyPresses++
                        if (up) runCatching { focus.requestFocus() }
                    }
                    return@onPreviewKeyEvent up || event.key == Key.DirectionDown
                }
                val handled = event.key in HANDLED_KEYS
                // Back and every other key the player does not use stay with the BackHandler and the
                // system: counting Back's key-down as a press showed the controls, which the
                // BackHandler then hid again, so Back never left the player (device test).
                if (!handled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent handled
                val repeat = event.nativeKeyEvent.repeatCount
                val first = repeat == 0
                onKey()
                if (ui.stillWatching) {
                    if (first && event.key in OK_KEYS) onStillWatching(true)
                    return@onPreviewKeyEvent handled
                }
                val visible = controlsVisible
                keyPresses++
                when (event.key) {
                    Key.DirectionLeft, Key.MediaRewind -> moveSeek(-1, repeat)
                    Key.DirectionRight, Key.MediaFastForward -> moveSeek(1, repeat)
                    in OK_KEYS -> if (first) {
                        when {
                            seekTarget != null -> commitSeek()
                            ui.next != null -> onPlayNext()
                            ui.skip != null || ui.skipIntros -> onSkip()
                            else -> onTogglePause()
                        }
                    }
                    Key.MediaPlayPause -> if (first) onTogglePause()
                    Key.MediaPlay -> if (first && !ui.playing) onTogglePause()
                    Key.MediaPause -> if (first && ui.playing) onTogglePause()
                    // Hidden controls: any arrow up or down only shows them.
                    Key.DirectionDown -> if (first && visible) {
                        commitSeek()
                        if (!runCatching { requesters.getValue(lastIcon).requestFocus() }.getOrDefault(false)) runCatching { requesters.getValue(PlayerControl.PLAY).requestFocus() }
                    }
                    Key.Info -> if (first) infoShown = !infoShown
                    Key.Menu -> if (first && menu != null) openPanel(PlayerPanel.MORE)
                }
                handled
            },
    ) {
        CompositionLocalProvider(LocalPanelWidth provides panelWidth) { surface(controlsVisible && ui.failure == null) }
        if (ui.sleepDim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = ui.sleepDim.coerceIn(0f, 1f))).testTag("sleep-dim"))
        if (ui.failure != null) {
            Failure(ui.failure)
        } else {
            Fade(controlsVisible, Modifier.align(Alignment.BottomStart)) {
                Controls(ui, seekTarget, preview) {
                    ControlRow(
                        playing = ui.playing && !ui.loading,
                        steps = ui.steps,
                        episodes = ui.episodes,
                        panels = menu != null,
                        requesters = requesters,
                        onFocus = {
                            icon = it
                            if (it != null) lastIcon = it
                        },
                        onClick = ::act,
                    )
                }
            }
            val skip = ui.skip?.let { skipLabel(it) } ?: if (ui.skipIntros) stringResource(R.string.skip_intros) else null
            Fade(skip != null && ui.next == null && seekTarget == null, Modifier.align(Alignment.BottomEnd)) {
                skip?.let { SkipButton(it, raised = controlsVisible, okSkips = icon == null) }
            }
            Fade(ui.skipped != null, Modifier.align(Alignment.TopStart)) { ui.skipped?.let { Notice(stringResource(R.string.segment_skipped, segmentName(it)), "skipped") } }
            Fade(ui.notice != null && ui.skipped == null, Modifier.align(Alignment.TopStart)) { ui.notice?.let { Notice(it, "player-notice") } }
            Fade(ui.credits != null && !ui.stillWatching && !pauseShown, Modifier.align(Alignment.BottomStart)) { ui.credits?.let { CreditsCard(it, raised = controlsVisible, imageLoader) } }
            Fade(ui.next != null && !ui.stillWatching, Modifier.align(Alignment.BottomEnd)) { ui.next?.let { NextEpisodeCard(it, imageLoader, raised = controlsVisible, okPlays = icon == null) } }
        }
        Fade(infoShown, Modifier.align(Alignment.TopEnd)) { InfoPanel(info) }
        if (pauseShown && ui.pause != null) {
            val endsAt = ui.endsAtMs?.let { DateFormat.getTimeFormat(LocalContext.current).format(Date(it)) }
            PauseScreen(ui.pause, endsAt, imageLoader)
        }
        if ((ui.clock || ui.together != null) && ui.failure == null) {
            Fade((controlsVisible || pauseShown) && !infoShown && !saverShown, Modifier.align(Alignment.TopEnd)) {
                Row(Modifier.padding(top = 30.dp, end = FoyarrDimens.SideMargin), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    ui.together?.let { Text(it, style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.testTag("player-together")) }
                    if (ui.clock) io.github.blackrelaxoo.foyarr.common.Clock()
                }
            }
        }
        if (saverShown && screensaver != null) screensaver(saver) { saverShown = false }
        if (ui.stillWatching) StillWatching(ui.next?.title)
        if (menu != null) {
            CompositionLocalProvider(LocalPanelWidth provides panelWidth) { PanelHost(menuOpen, reduceMotion) { menu { menuOpen = false } } }
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** Seek step for a held key: [base] (10 seconds by default), then 30, 60 and 2 minutes the longer it is held. */
fun seekStep(repeatCount: Int, base: Long = 10_000): Long = when {
    repeatCount < 10 -> base
    repeatCount < 25 -> 30_000
    repeatCount < 45 -> 60_000
    else -> 120_000
}

@Composable
private fun Fade(visible: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    val animate = rememberAnimationsEnabled()
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(if (animate) tween(FoyarrMotion.FADE_MS, easing = FoyarrMotion.Standard) else snap()),
        exit = fadeOut(if (animate) tween(FoyarrMotion.FADE_MS, easing = FoyarrMotion.Standard) else snap()),
    ) { content() }
}

@Composable
private fun Controls(ui: PlayerUi, seekTarget: Long?, preview: (@Composable (Long) -> Unit)?, row: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
            .padding(start = FoyarrDimens.SideMargin, end = FoyarrDimens.SideMargin, top = 60.dp, bottom = 26.dp)
            .testTag("controls"),
    ) {
        Text(ui.title, style = FoyarrType.Step, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        ui.subtitle?.let {
            Spacer(Modifier.height(2.dp))
            Text(it, style = FoyarrType.Small, color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(14.dp))
        val accent = LocalAccent.current
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxWidth
            fun fraction(ms: Long) = if (ui.durationMs > 0) (ms.toFloat() / ui.durationMs).coerceIn(0f, 1f) else 0f
            if (seekTarget != null && preview != null) {
                val x = (width * fraction(seekTarget) - PREVIEW_WIDTH / 2).coerceIn(0.dp, width - PREVIEW_WIDTH)
                // Above the bar without taking space: the bar and the times stay where they are.
                Box(
                    Modifier
                        .layout { measurable, _ ->
                            val placeable = measurable.measure(Constraints(maxWidth = PREVIEW_WIDTH.roundToPx(), maxHeight = PREVIEW_HEIGHT.roundToPx()))
                            layout(0, 0) { placeable.place(x.roundToPx(), -placeable.height - 14.dp.roundToPx()) }
                        }
                        .testTag("seek-preview"),
                ) { preview(seekTarget) }
            }
            Box(Modifier.fillMaxWidth().height(4.dp).background(FoyarrColors.SecondaryButton, RoundedCornerShape(2.dp))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction(ui.positionMs)).background(accent, RoundedCornerShape(2.dp)).testTag("player-progress"))
            }
            // Chapter marks: small gaps in the bar.
            ui.chapters.filter { it > 0 }.forEach { mark ->
                Box(Modifier.offset(x = width * fraction(mark)).width(2.dp).height(4.dp).background(Color.Black.copy(alpha = 0.7f)))
            }
            if (seekTarget != null) {
                Box(
                    Modifier
                        .offset(x = width * fraction(seekTarget) - 6.dp, y = (-4).dp)
                        .size(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(accent)
                        .testTag("seek-thumb"),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val shown = seekTarget ?: ui.positionMs
            Text(
                if (ui.loading) "" else formatTime(shown),
                style = FoyarrType.Small,
                color = if (seekTarget != null) FoyarrColors.Text else FoyarrColors.TextSecondary,
                modifier = Modifier.testTag("player-position"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                // "Ends at 21:43", as in the official app; while seeking, for the chosen position.
                val endsAt = ui.endsAtMs?.takeIf { !ui.loading }?.let { end ->
                    val skipped = (seekTarget ?: ui.positionMs) - ui.positionMs
                    end - (skipped / ui.speed.coerceAtLeast(0.1f)).toLong()
                }
                ui.sleep?.let { Text(it, style = FoyarrType.Small, color = FoyarrColors.TextMuted, modifier = Modifier.testTag("player-sleep")) }
                if (endsAt != null) {
                    val time = DateFormat.getTimeFormat(LocalContext.current).format(Date(endsAt))
                    Text(stringResource(R.string.player_ends_at, time), style = FoyarrType.Small, color = FoyarrColors.TextMuted, modifier = Modifier.testTag("player-ends-at"))
                }
                Text(if (ui.durationMs > 0) formatTime(ui.durationMs) else "", style = FoyarrType.Small, color = FoyarrColors.TextMuted)
            }
        }
        Spacer(Modifier.height(10.dp))
        // The first icon stands under the start of the timeline, not its pill.
        Box(Modifier.offset(x = (-12).dp)) { row() }
    }
}

@Composable
fun skipLabel(kind: SegmentKind): String = stringResource(
    when (kind) {
        SegmentKind.INTRO -> R.string.skip_intro
        SegmentKind.RECAP -> R.string.skip_recap
        SegmentKind.PREVIEW -> R.string.skip_preview
        SegmentKind.OUTRO -> R.string.skip_outro
        SegmentKind.COMMERCIAL -> R.string.skip_commercial
    },
)

@Composable
fun segmentName(kind: SegmentKind): String = stringResource(
    when (kind) {
        SegmentKind.INTRO -> R.string.segment_intro
        SegmentKind.RECAP -> R.string.segment_recap
        SegmentKind.PREVIEW -> R.string.segment_preview
        SegmentKind.OUTRO -> R.string.segment_outro
        SegmentKind.COMMERCIAL -> R.string.segment_commercial
    },
)

/** The white pill while a segment lasts; OK skips it. Sits above the control bar when that shows. */
@Composable
private fun SkipButton(label: String, raised: Boolean, okSkips: Boolean) {
    Row(
        Modifier
            .padding(end = FoyarrDimens.SideMargin, bottom = if (raised) ABOVE_CONTROLS else 48.dp)
            .background(FoyarrColors.PrimaryButton, RoundedCornerShape(FoyarrDimens.ButtonRadius))
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .testTag("skip"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = FoyarrType.Button, color = FoyarrColors.OnPrimaryButton)
        // While an icon of the control row has the focus, OK belongs to that.
        if (okSkips) {
            Spacer(Modifier.width(10.dp))
            KeyHint(stringResource(R.string.key_ok), dark = true)
        }
    }
}

@Composable
private fun Notice(text: String, tag: String) {
    Text(
        text,
        style = FoyarrType.Small,
        color = FoyarrColors.Text,
        modifier = Modifier
            .padding(start = FoyarrDimens.SideMargin, top = 36.dp)
            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(FoyarrDimens.ButtonRadius))
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag(tag),
    )
}

/** Up next with a countdown; OK plays now, Back cancels and the credits run on. */
@Composable
private fun NextEpisodeCard(card: NextCard, imageLoader: ImageLoader?, raised: Boolean, okPlays: Boolean) {
    Row(
        Modifier
            .padding(end = FoyarrDimens.SideMargin, bottom = if (raised) ABOVE_CONTROLS else 48.dp)
            .width(if (card.image != null) 420.dp else 360.dp)
            .background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(FoyarrDimens.TileRadius * 2))
            .padding(14.dp)
            .testTag("next-card"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // "Small" in the settings: no picture.
        if (card.image != null) {
            Box(Modifier.size(128.dp, 72.dp).clip(RoundedCornerShape(FoyarrDimens.TileRadius)).background(FoyarrColors.PinKey)) {
                if (imageLoader != null) {
                    AsyncImage(card.image, contentDescription = null, imageLoader = imageLoader, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                card.reason ?: stringResource(if (card.episode) R.string.next_episode_in else R.string.next_up_in, card.secondsLeft),
                style = FoyarrType.Small,
                color = FoyarrColors.TextMuted,
                modifier = Modifier.testTag("next-countdown"),
            )
            TitleArt(card.title, card.logo, imageLoader, LogoRoom.Card, Modifier.padding(vertical = 4.dp), tag = "next-logo") {
                Text(card.title, style = FoyarrType.Body, color = FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            card.label?.let { Text(it, style = FoyarrType.Small, color = FoyarrColors.TextSecondary) }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (okPlays) {
                    KeyHint(stringResource(R.string.key_ok))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.next_play_now), style = FoyarrType.Small, color = FoyarrColors.Text)
                    Spacer(Modifier.width(16.dp))
                }
                KeyHint(stringResource(R.string.key_back))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.next_cancel), style = FoyarrType.Small, color = FoyarrColors.Text)
            }
        }
        Spacer(Modifier.width(14.dp))
        CountdownRing(card.left, Modifier.size(30.dp).testTag("next-ring"))
    }
}

/** What is left of the countdown, emptying clockwise from the top. The seconds stand in the text. */
@Composable
private fun CountdownRing(left: Float, modifier: Modifier) {
    val accent = LocalAccent.current
    Canvas(modifier) {
        val stroke = 3.dp.toPx()
        val square = Size(size.width - stroke, size.height - stroke)
        val corner = Offset(stroke / 2, stroke / 2)
        drawArc(FoyarrColors.SecondaryButton, 0f, 360f, useCenter = false, topLeft = corner, size = square, style = Stroke(stroke))
        drawArc(accent, -90f, -360f * left, useCenter = false, topLeft = corner, size = square, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

@Composable
private fun KeyHint(text: String, dark: Boolean = false) {
    Text(
        text,
        style = FoyarrType.Small,
        color = if (dark) FoyarrColors.Text else FoyarrColors.OnPrimaryButton,
        modifier = Modifier
            .background(if (dark) FoyarrColors.OnPrimaryButton else FoyarrColors.PrimaryButton, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun StillWatching(next: String?) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)).testTag("still-watching"), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.still_watching), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.still_watching_text), style = FoyarrType.Body, color = FoyarrColors.TextMuted)
            next?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = FoyarrType.Body, color = FoyarrColors.TextSecondary)
            }
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.background(FoyarrColors.PrimaryButton, RoundedCornerShape(FoyarrDimens.ButtonRadius)).padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.still_continue), style = FoyarrType.Button, color = FoyarrColors.OnPrimaryButton)
                    Spacer(Modifier.width(8.dp))
                    KeyHint(stringResource(R.string.key_ok), dark = true)
                }
                Spacer(Modifier.width(16.dp))
                Row(
                    Modifier.background(FoyarrColors.SecondaryButton, RoundedCornerShape(FoyarrDimens.ButtonRadius)).padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.still_stop), style = FoyarrType.Button, color = FoyarrColors.Text)
                    Spacer(Modifier.width(8.dp))
                    KeyHint(stringResource(R.string.key_back))
                }
            }
        }
    }
}

@Composable
internal fun InfoPanel(lines: List<InfoLine>) {
    Column(
        Modifier
            .padding(top = 36.dp, end = FoyarrDimens.SideMargin)
            .width(400.dp)
            .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(FoyarrDimens.TileRadius * 2))
            .padding(18.dp)
            .testTag("info"),
    ) {
        Text(stringResource(R.string.player_info_title), style = FoyarrType.RowTitle, color = FoyarrColors.Text)
        Spacer(Modifier.height(10.dp))
        lines.forEach { line ->
            Row(Modifier.padding(vertical = 2.dp)) {
                Text(line.label, style = FoyarrType.Small, color = FoyarrColors.TextMuted, modifier = Modifier.width(110.dp))
                Text(line.value, style = FoyarrType.Small, color = FoyarrColors.Text, modifier = Modifier.testTag("info-${line.label}"))
            }
        }
    }
}

@Composable
private fun Failure(failure: PlaybackSession.Failure) {
    Column(Modifier.fillMaxSize().padding(start = FoyarrDimens.SideMargin, end = FoyarrDimens.SideMargin), verticalArrangement = Arrangement.Center) {
        val text = when (failure) {
            PlaybackSession.Failure.UNAVAILABLE -> R.string.player_failed_unavailable
            PlaybackSession.Failure.NETWORK -> R.string.player_failed_network
            PlaybackSession.Failure.PLAYER -> R.string.player_failed_player
        }
        Text(stringResource(text), style = FoyarrType.Step, color = FoyarrColors.Text, modifier = Modifier.testTag("player-failed"))
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.player_failed_hint), style = FoyarrType.Body, color = FoyarrColors.TextMuted)
    }
}

private const val CONTROLS_MS = 4_000L
private const val CHOOSING_MS = 8_000L
private const val FOCUS_TRIES = 20
private val PREVIEW_WIDTH = 200.dp
private val PREVIEW_HEIGHT = 113.dp
private const val SEEK_COMMIT_MS = 2_000L

private val OK_KEYS = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar)

/** What the control row does with keys while one of its icons has the focus. */
private val ICON_KEYS = OK_KEYS + setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)

private val HANDLED_KEYS = setOf(
    Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown, Key.DirectionCenter, Key.Enter, Key.NumPadEnter,
    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause, Key.MediaRewind, Key.MediaFastForward, Key.Spacebar, Key.Info, Key.Menu,
)

/** `1:02:03` or `12:34`. */
fun formatTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}

private const val PAUSE_SCREEN_MS = 30_000L
private const val PAUSE_SAVER_MS = 300_000L
