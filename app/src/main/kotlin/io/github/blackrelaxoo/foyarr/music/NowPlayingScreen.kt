package io.github.blackrelaxoo.foyarr.music

import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.core.data.music.LyricLine
import io.github.blackrelaxoo.foyarr.core.data.music.Song
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.player.music.MusicPlayer
import io.github.blackrelaxoo.foyarr.core.player.music.MusicState
import io.github.blackrelaxoo.foyarr.core.player.music.QueueEntry
import io.github.blackrelaxoo.foyarr.core.player.music.RepeatMode
import io.github.blackrelaxoo.foyarr.details.rememberImages
import io.github.blackrelaxoo.foyarr.player.formatTime
import io.github.blackrelaxoo.foyarr.rail.railRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What "Now playing" can do; the player behind it lives on when the screen closes. */
class NowPlayingActions(
    val toggle: () -> Unit,
    val previous: () -> Unit,
    val next: () -> Unit,
    val seekTo: (Long) -> Unit,
    val shuffle: () -> Unit,
    val repeat: () -> Unit,
    val favorite: () -> Unit,
    val lyrics: () -> Unit,
    val more: () -> Unit,
    val jumpTo: (Int) -> Unit,
    val entryMenu: (QueueEntry) -> Unit,
)

@Composable
fun NowPlayingRoute(container: AppContainer, app: AppViewModel, profile: Profile) {
    val model = musicModel(container, profile)
    val music = container.music
    val state by music.state.collectAsStateWithLifecycle()
    val settings by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    val targets = musicTargets(app, profile)
    var entry by remember { mutableStateOf<QueueEntry?>(null) }
    var more by remember { mutableStateOf(false) }
    BackHandler { app.back(profile.id) }
    // The queue was emptied: nothing to show here any more.
    LaunchedEffect(state.active) { if (!state.active) app.back(profile.id) }
    val song = state.current ?: return
    LaunchedEffect(song.id) { model.loadLyrics(song) }
    val position = rememberPosition(music, state)
    val lyrics = model.lyrics[song.id]
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
        NowPlayingScreen(
            state = state,
            positionMs = position,
            durationMs = music.durationMs,
            favorite = model.favorite(song),
            lyrics = lyrics?.takeIf { it.isNotEmpty() },
            showLyrics = settings.showLyrics,
            images = rememberImages(container, profile),
            actions = NowPlayingActions(
                toggle = music::toggle,
                previous = music::previous,
                next = music::next,
                seekTo = music::seekTo,
                shuffle = { music.setShuffle(!state.shuffle) },
                repeat = { music.setRepeat(RepeatMode.entries[(state.repeat.ordinal + 1) % RepeatMode.entries.size]) },
                favorite = { model.setFavorite(song.id, !model.favorite(song)) },
                lyrics = { container.settings.updateProfile(profile.id) { it.copy(showLyrics = !it.showLyrics) } },
                more = { more = true },
                jumpTo = music::jumpTo,
                entryMenu = { entry = it },
            ),
        )
        MusicNoticeBar(model)
    }
    if (more) {
        ItemMenu(
            title = song.name,
            text = listOfNotNull(song.artist, song.album?.name, technical(song)).joinToString("\n"),
            actions = songActions(song, model, targets, queued = listOf(MenuAction(stringResource(R.string.music_stop), "music-stop") { music.stop() })),
            onDismiss = { more = false },
        )
    }
    entry?.let { chosen ->
        val at = state.queue.indexOfFirst { it.uid == chosen.uid }
        ItemMenu(
            title = chosen.song.name,
            text = chosen.song.artist,
            actions = songActions(
                chosen.song, model, targets,
                queued = listOfNotNull(
                    MenuAction(stringResource(R.string.music_queue_up), "queue-up", keepOpen = true) { music.move(chosen.uid, -1) }.takeIf { at > 0 },
                    MenuAction(stringResource(R.string.music_queue_down), "queue-down", keepOpen = true) { music.move(chosen.uid, 1) }.takeIf { at < state.queue.size - 1 },
                    MenuAction(stringResource(R.string.music_queue_remove), "queue-remove") { music.remove(chosen.uid) },
                ),
            ),
            onDismiss = { entry = null },
        )
    }
}

/** "FLAC · 44.1 kHz · 16 bit · 912 kbit/s". */
private fun technical(song: Song): String? = listOfNotNull(
    song.codec?.uppercase(),
    song.sampleRate?.let { rate -> "${if (rate % 1000 == 0) (rate / 1000).toString() else (rate / 1000f).toString()} kHz" },
    song.bitDepth?.takeIf { it > 0 }?.let { "$it bit" },
    song.bitrate?.let { "${it / 1000} kbit/s" },
).joinToString(" · ").ifEmpty { null }

/** The position, renewed while it plays; the lyrics follow it. */
@Composable
private fun rememberPosition(music: MusicPlayer, state: MusicState): Long {
    var position by remember { mutableLongStateOf(music.positionMs) }
    LaunchedEffect(state.playing, state.index, state.loading) {
        position = music.positionMs
        while (true) {
            delay(250)
            position = music.positionMs
        }
    }
    return position
}

@Composable
fun NowPlayingScreen(state: MusicState, positionMs: Long, durationMs: Long, favorite: Boolean, lyrics: List<LyricLine>?, showLyrics: Boolean, images: Images, actions: NowPlayingActions) {
    val song = state.current ?: return
    val play = remember { FocusRequester() }
    Box(
        Modifier.fillMaxSize().testTag("now-playing").onPreviewKeyEvent { event ->
            // The remote's own keys work wherever the focus is; the media session does the same outside the app.
            val action = when (event.key) {
                Key.MediaPlayPause -> actions.toggle
                Key.MediaPlay -> actions.toggle.takeIf { !state.playing }
                Key.MediaPause -> actions.toggle.takeIf { state.playing }
                Key.MediaNext -> actions.next
                Key.MediaPrevious -> actions.previous
                Key.MediaFastForward -> ({ actions.seekTo(positionMs + SEEK_MS) })
                Key.MediaRewind -> ({ actions.seekTo(positionMs - SEEK_MS) })
                else -> return@onPreviewKeyEvent false
            }
            if (event.type == KeyEventType.KeyDown) action?.invoke()
            true
        },
    ) {
        // The cover, tiny and stretched, gives a soft background in its own colours at no cost.
        song.cover?.let { images.url(it, 24, 24) }?.let { url ->
            AsyncImage(url, contentDescription = null, imageLoader = images.loader, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().alpha(0.28f))
        }
        Row(Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 40.dp).height(330.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
            Column(Modifier.width(248.dp)) {
                Cover(song.cover, images, 248.dp, song.album?.name ?: song.name)
                Text(song.name, style = FoyarrType.Step.copy(fontWeight = FontWeight.SemiBold), color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp).testTag("playing-title"))
                Text(listOfNotNull(song.artist, song.album?.name).joinToString(" · "), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (lyrics != null && showLyrics) Lyrics(lyrics, positionMs, song.id) else Queue(state, images, actions)
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 48.dp, end = 48.dp, bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val problem = when (state.problem) {
                MusicState.Problem.NETWORK -> R.string.music_problem_network
                MusicState.Problem.UNPLAYABLE -> R.string.music_problem_unplayable
                MusicState.Problem.EXPIRED -> R.string.music_problem_expired
                null -> null
            }
            problem?.let { Text(stringResource(it), style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.testTag("music-problem")) }
            SeekBar(positionMs, durationMs, actions.seekTo)
            Row(Modifier.fillMaxWidth().railRow(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(MusicIcon.PREVIOUS, stringResource(R.string.music_previous), "music-previous", onClick = actions.previous)
                IconButton(if (state.playing) MusicIcon.PAUSE else MusicIcon.PLAY, stringResource(if (state.playing) R.string.music_pause else R.string.action_play), "music-toggle", Modifier.focusRequester(play), large = true, onClick = actions.toggle)
                IconButton(MusicIcon.NEXT, stringResource(R.string.music_next), "music-next", onClick = actions.next)
                Box(Modifier.weight(1f))
                IconButton(MusicIcon.SHUFFLE, stringResource(R.string.music_shuffle), "music-shuffle", on = state.shuffle, onClick = actions.shuffle)
                IconButton(
                    if (state.repeat == RepeatMode.ONE) MusicIcon.REPEAT_ONE else MusicIcon.REPEAT,
                    stringResource(
                        when (state.repeat) {
                            RepeatMode.OFF -> R.string.music_repeat_off
                            RepeatMode.ALL -> R.string.music_repeat_all
                            RepeatMode.ONE -> R.string.music_repeat_one
                        },
                    ),
                    "music-repeat", on = state.repeat != RepeatMode.OFF, onClick = actions.repeat,
                )
                IconButton(if (favorite) MusicIcon.HEART_FULL else MusicIcon.HEART, stringResource(if (favorite) R.string.music_unfavourite else R.string.music_favourite), "music-heart", onClick = actions.favorite)
                if (lyrics != null) {
                    // Shows what it leads to: the lyrics, or back to the queue.
                    IconButton(if (showLyrics) MusicIcon.QUEUE else MusicIcon.LYRICS, stringResource(if (showLyrics) R.string.music_queue else R.string.music_lyrics), "music-lyrics", onClick = actions.lyrics)
                }
                IconButton(MusicIcon.MORE, stringResource(R.string.music_more), "music-more", onClick = actions.more)
            }
        }
    }
    InitialFocus(play)
}

/** Left and Right move ten seconds; held down, further each time. */
@Composable
private fun SeekBar(positionMs: Long, durationMs: Long, seekTo: (Long) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val label = stringResource(R.string.music_position, formatTime(positionMs), formatTime(durationMs))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(formatTime(positionMs), style = FoyarrType.Small, color = FoyarrColors.TextSecondary, modifier = Modifier.width(40.dp).testTag("music-position"))
        Box(
            Modifier.weight(1f).testTag("music-seek").onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label }
                .onKeyEvent { event ->
                    val step = when (event.key) {
                        Key.DirectionLeft -> -SEEK_MS
                        Key.DirectionRight -> SEEK_MS
                        else -> return@onKeyEvent false
                    }
                    val repeats = event.nativeKeyEvent.repeatCount
                    if (event.type == KeyEventType.KeyDown) seekTo(positionMs + step * (1 + repeats / 10))
                    true
                }
                .focusable().height(18.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val shape = RoundedCornerShape(4.dp)
            Box(Modifier.fillMaxWidth().height(if (focused) 8.dp else 4.dp).clip(shape).background(FoyarrColors.SecondaryButton)) {
                val part = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
                Box(Modifier.fillMaxHeight().fillMaxWidth(part).clip(shape).background(LocalAccent.current))
            }
        }
        Text(formatTime(durationMs), style = FoyarrType.Small, color = FoyarrColors.TextSecondary, modifier = Modifier.width(40.dp))
    }
}

/** What plays and what comes, in the order it plays. */
@Composable
private fun Queue(state: MusicState, images: Images, actions: NowPlayingActions) {
    val list = rememberLazyListState((state.index - 1).coerceAtLeast(0))
    val current = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    // Follows the music, but not while someone looks through the list.
    LaunchedEffect(state.index) { if (!inside) list.animateScrollToItem((state.index - 1).coerceAtLeast(0)) }
    Column {
        Text(stringResource(R.string.music_queue_title, state.index + 1, state.queue.size), style = FoyarrType.RowTitle, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(start = 10.dp, bottom = 8.dp))
        LazyColumn(
            Modifier.fillMaxSize().testTag("music-queue").onFocusChanged { inside = it.hasFocus }.focusRestorer(current),
            state = list, contentPadding = PaddingValues(vertical = 4.dp, horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(state.queue, key = { _, entry -> entry.uid }) { index, entry ->
                SongLine(
                    entry.song, number = null, playing = index == state.index, favorite = false, images = images, tag = "queue-$index",
                    modifier = if (index == state.index) Modifier.focusRequester(current) else Modifier, onLongClick = { actions.entryMenu(entry) },
                ) { actions.jumpTo(index) }
            }
        }
    }
}

/** With times the lines follow the song; without, Up and Down scroll. */
@Composable
private fun Lyrics(lines: List<LyricLine>, positionMs: Long, songId: String) {
    val timed = lines.any { it.startMs != null }
    val current = if (timed) lines.indexOfLast { (it.startMs ?: Long.MAX_VALUE) <= positionMs + LEAD_MS } else -1
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(songId) { list.scrollToItem(0) }
    LaunchedEffect(current) {
        if (current < 0) return@LaunchedEffect
        val middle = list.layoutInfo.viewportSize.height / 3
        list.animateScrollToItem(current, -middle)
    }
    LazyColumn(
        Modifier.fillMaxSize().testTag("lyrics")
            .then(
                if (timed) Modifier else Modifier.focusFrame(FoyarrDimens.TileRadius).onKeyEvent { event ->
                    val down = event.key == Key.DirectionDown
                    if (!down && event.key != Key.DirectionUp) return@onKeyEvent false
                    // At its end the key leaves the lyrics again.
                    if (if (down) !list.canScrollForward else !list.canScrollBackward) return@onKeyEvent false
                    if (event.type == KeyEventType.KeyDown) scope.launch { list.animateScrollBy(if (down) SCROLL_PX else -SCROLL_PX) }
                    true
                }.focusable(),
            ),
        state = list, userScrollEnabled = !timed, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(lines) { index, line ->
            Text(
                line.text.ifEmpty { "♪" },
                style = FoyarrType.Step.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = if (index == current) FontWeight.SemiBold else FontWeight.Normal),
                color = if (index == current || !timed) FoyarrColors.Text else FoyarrColors.TextMuted,
                modifier = if (index == current) Modifier.testTag("lyrics-current") else Modifier,
            )
        }
    }
}

private const val SEEK_MS = 10_000L

/** A line lights up a moment before it is sung. */
private const val LEAD_MS = 200L
private const val SCROLL_PX = 260f
