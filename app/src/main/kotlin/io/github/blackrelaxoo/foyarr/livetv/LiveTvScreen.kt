package io.github.blackrelaxoo.foyarr.livetv

import io.github.blackrelaxoo.foyarr.core.designsystem.rememberReturningListState
import io.github.blackrelaxoo.foyarr.core.designsystem.pageTop
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.common.TileRow
import io.github.blackrelaxoo.foyarr.common.Tiles
import io.github.blackrelaxoo.foyarr.common.WideTile
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.livetv.Channel
import io.github.blackrelaxoo.foyarr.core.data.livetv.PlannedRecording
import io.github.blackrelaxoo.foyarr.core.data.livetv.Program
import io.github.blackrelaxoo.foyarr.core.data.livetv.ProgramKind
import io.github.blackrelaxoo.foyarr.core.data.livetv.SeriesRecording
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable
import io.github.blackrelaxoo.foyarr.details.openItem
import io.github.blackrelaxoo.foyarr.details.rememberImages
import io.github.blackrelaxoo.foyarr.rail.railRow
import kotlinx.coroutines.delay

/** The time, renewed twice a minute, for what is on now and how far it is. */
@Composable
internal fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(TICK_MS)
            now = System.currentTimeMillis()
        }
    }
    return now
}

private const val TICK_MS = 30_000L

/** Live TV: what is on now, what comes, by kind, and the channels, as curated rows; the guide and the recordings from the top. */
@Composable
fun LiveTvRoute(container: AppContainer, app: AppViewModel, profile: Profile) {
    val model = liveTvModel(container, profile)
    val state by model.state.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    val settings by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    var chosen by remember { mutableStateOf<Program?>(null) }
    var channelMenu by remember { mutableStateOf<Channel?>(null) }
    val now = rememberNow()
    LaunchedEffect(Unit) { model.refresh() }
    // A programme that ended makes room for the next one.
    LaunchedEffect(now) { if (state.onNow.any { it.endMs <= now }) model.refresh() }
    BackHandler { app.back(profile.id) }
    fun watch(channelId: String) = app.open(Destination.LivePlayer(profile.id, channelId))
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
        LiveTvScreen(
            state = state,
            lastChannel = settings.lastChannel,
            now = now,
            images = rememberImages(container, profile),
            onWatch = ::watch,
            onProgram = { chosen = it },
            onChannelMenu = { channelMenu = it },
            onGuide = { app.open(Destination.Guide(profile.id)) },
            onRecordings = { app.open(Destination.Recordings(profile.id)) },
            onRetry = model::refresh,
        )
        RecordingNotice(notice, model::noticeShown)
    }
    chosen?.let { program ->
        ProgramMenu(program, state.channels?.firstOrNull { it.id == program.channelId }, state, model, onWatch = ::watch) { chosen = null }
    }
    channelMenu?.let { channel ->
        ItemMenu(
            title = channel.name,
            actions = listOf(MenuAction(stringResource(R.string.live_watch_channel), "channel-watch") { watch(channel.id) }, favouriteAction(channel, model)),
            onDismiss = { channelMenu = null },
        )
    }
}

@Composable
fun LiveTvScreen(
    state: LiveTvState,
    lastChannel: String?,
    now: Long,
    images: Images,
    onWatch: (String) -> Unit,
    onProgram: (Program) -> Unit,
    onChannelMenu: (Channel) -> Unit,
    onGuide: () -> Unit,
    onRecordings: () -> Unit,
    onRetry: () -> Unit,
) {
    Loading(state.channels == null && !state.failed)
    val first = remember { FocusRequester() }
    val channels = state.channels.orEmpty()
    val tv = channels.filterNot { it.radio }
    val byId = channels.associateBy { it.id }
    val complete = state.loaded || state.failed
    val list = rememberReturningListState(complete)
    LazyColumn(
        Modifier.fillMaxSize().testTag("live-tv"),
        state = list,
        contentPadding = PaddingValues(top = 36.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Column(Modifier.pageTop(list).padding(start = Tiles.Margin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.live_title), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
                Row(Modifier.railRow(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FoyarrButton(stringResource(R.string.live_guide), onGuide, Modifier.focusRequester(first).testTag("button-guide"))
                    channels.firstOrNull { it.id == lastChannel }?.let { last ->
                        FoyarrButton(stringResource(R.string.live_last_channel, last.name), { onWatch(last.id) }, Modifier.testTag("button-last-channel"), primary = false)
                    }
                    FoyarrButton(stringResource(R.string.live_recordings), onRecordings, Modifier.testTag("button-recordings"), primary = false)
                    if (state.failed) FoyarrButton(stringResource(R.string.problem_try_again), onRetry, Modifier.testTag("button-retry"), primary = false)
                }
                val message = when {
                    state.failed -> R.string.live_failed
                    state.channels == null -> R.string.watching_loading
                    channels.isEmpty() -> R.string.live_no_channels
                    else -> null
                }
                message?.let { Text(stringResource(it), style = FoyarrType.Body, color = FoyarrColors.TextSecondary) }
            }
        }
        val order = channels.withIndex().associate { (index, channel) -> channel.id to if (channel.favorite) index - channels.size else index }
        // Favourites first, then as the channels are numbered.
        val onNow = state.onNow.filter { it.airing(now) }.sortedBy { order[it.channelId] ?: Int.MAX_VALUE }
        programs(R.string.live_on_now, "row-on-now", onNow, byId, now, images, onClick = { onWatch(it.channelId) }, onMenu = onProgram)
        channelRow(R.string.live_favourites, "row-favourites", channels.filter { it.favorite }, now, images, onWatch, onChannelMenu)
        programs(R.string.live_coming_up, "row-coming-up", state.coming[null].orEmpty().filter { it.startMs > now }, byId, now, images, onProgram, onProgram)
        for (kind in LiveTvViewModel.ROWS) {
            programs(kindRow(kind), "row-${kind.name.lowercase()}", state.coming[kind].orEmpty().filter { it.startMs > now }, byId, now, images, onProgram, onProgram)
        }
        channelRow(R.string.live_channels, "row-channels", tv, now, images, onWatch, onChannelMenu)
        channelRow(R.string.live_radio, "row-radio", channels.filter { it.radio }, now, images, onWatch, onChannelMenu)
    }
    InitialFocus(first, complete = complete)
}

private fun kindRow(kind: ProgramKind): Int = when (kind) {
    ProgramKind.FILM -> R.string.live_row_films
    ProgramKind.SPORT -> R.string.live_row_sport
    ProgramKind.KIDS -> R.string.live_row_kids
    ProgramKind.NEWS -> R.string.live_row_news
    ProgramKind.SERIES -> R.string.live_row_series
}

private fun LazyListScope.programs(
    title: Int, tag: String, programs: List<Program>, channels: Map<String, Channel>, now: Long, images: Images, onClick: (Program) -> Unit, onMenu: (Program) -> Unit,
) {
    if (programs.isEmpty()) return
    item(key = tag) {
        TileRow(stringResource(title), tag) {
            items(programs, key = { it.id }) { program ->
                val channel = channels[program.channelId]
                WideTile(
                    item = program.asItem(now),
                    images = images,
                    title = (if (program.recorded) "● " else "") + program.title,
                    subtitle = listOfNotNull(program.channelName ?: channel?.name, timeRange(program.startMs, program.endMs, now)).joinToString(" · "),
                    onClick = { onClick(program) },
                    onLongClick = { onMenu(program) },
                    image = program.image,
                    // Many guides come without pictures: the channel's logo then.
                    placeholder = channel?.let { { ChannelLogo(it, images, 96.dp, 54.dp) } },
                )
            }
        }
    }
}

/** For the tile: how much of it is over shows as the bar. */
private fun Program.asItem(now: Long) = MediaItem(
    id = id, name = title, kind = ItemKind.OTHER,
    runTimeTicks = endMs - startMs,
    positionTicks = if (airing(now)) (now - startMs).coerceAtLeast(1) else 0,
)

private fun LazyListScope.channelRow(title: Int, tag: String, channels: List<Channel>, now: Long, images: Images, onWatch: (String) -> Unit, onMenu: (Channel) -> Unit) {
    if (channels.isEmpty()) return
    item(key = tag) {
        TileRow(stringResource(title), tag) {
            items(channels, key = { it.id }) { channel ->
                Column(Modifier.width(CHANNEL_WIDTH).testTag("$tag-${channel.name}")) {
                    Box(
                        Modifier.focusFrame(FoyarrDimens.TileRadius).remoteClickable(onLongClick = { onMenu(channel) }) { onWatch(channel.id) }.semantics { contentDescription = channel.name }
                            .size(CHANNEL_WIDTH, CHANNEL_WIDTH * 9f / 16f).clip(RoundedCornerShape(FoyarrDimens.TileRadius)).background(FoyarrColors.PinKey),
                        contentAlignment = Alignment.Center,
                    ) { ChannelLogo(channel, images, 80.dp, 40.dp) }
                    Text(channelName(channel), style = FoyarrType.Small, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    channel.now?.takeIf { it.airing(now) }?.let {
                        Text(it.title, style = FoyarrType.Small, color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private val CHANNEL_WIDTH = 118.dp

/** "12  Kanal Eins". */
internal fun channelName(channel: Channel): String = listOfNotNull(channel.number, channel.name).joinToString("  ")

/** The channel's logo, whole and not cropped; without one its name. */
@Composable
internal fun ChannelLogo(channel: Channel, images: Images, width: Dp, height: Dp) {
    val density = LocalDensity.current
    val url = channel.logo?.let { images.url(it, with(density) { width.roundToPx() * 2 }) }
    var missing by remember(url) { mutableStateOf(false) }
    if (url != null && !missing) {
        AsyncImage(url, contentDescription = null, imageLoader = images.loader, onError = { missing = true }, contentScale = ContentScale.Fit, modifier = Modifier.size(width, height))
    } else {
        Text(channel.name, style = FoyarrType.Small, color = FoyarrColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(width))
    }
}

/** Finished recordings, planned ones and the series that are recorded. */
@Composable
fun RecordingsRoute(container: AppContainer, app: AppViewModel, profile: Profile) {
    val model = liveTvModel(container, profile)
    val state by model.state.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    var timer by remember { mutableStateOf<PlannedRecording?>(null) }
    var series by remember { mutableStateOf<SeriesRecording?>(null) }
    LaunchedEffect(Unit) { model.refresh() }
    BackHandler { app.back(profile.id) }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
        RecordingsScreen(state, rememberNow(), rememberImages(container, profile), onOpen = { app.openItem(profile.id, it) }, onTimer = { timer = it }, onSeries = { series = it })
        RecordingNotice(notice, model::noticeShown)
    }
    timer?.let { planned ->
        ItemMenu(
            title = planned.title,
            text = listOfNotNull(planned.channelName, timeRange(planned.startMs, planned.endMs)).joinToString(" · "),
            actions = if (state.mayRecord) {
                listOf(MenuAction(stringResource(if (planned.running) R.string.live_record_stop else R.string.live_record_cancel), "timer-cancel") { model.cancel(planned.id) })
            } else {
                emptyList()
            },
            onDismiss = { timer = null },
        )
    }
    series?.let { SeriesMenu(it, model) { series = null } }
}

@Composable
fun RecordingsScreen(state: LiveTvState, now: Long, images: Images, onOpen: (MediaItem) -> Unit, onTimer: (PlannedRecording) -> Unit, onSeries: (SeriesRecording) -> Unit) {
    val first = remember { FocusRequester() }
    val recorded = state.recordings.orEmpty()
    val planned = state.planned.orEmpty()
    val series = state.series.orEmpty()
    val complete = state.loaded || state.failed
    val list = rememberReturningListState(complete)
    val top = Modifier.pageTop(list)
    LazyColumn(
        Modifier.fillMaxSize().testTag("recordings"),
        state = list,
        contentPadding = PaddingValues(top = 36.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Column(Modifier.padding(start = Tiles.Margin), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.live_recordings), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
                if (state.recordings != null && recorded.isEmpty() && planned.isEmpty() && series.isEmpty()) {
                    Text(stringResource(R.string.live_recordings_empty), style = FoyarrType.Body, color = FoyarrColors.TextSecondary)
                }
            }
        }
        if (recorded.isNotEmpty()) {
            item(key = "recorded") {
                TileRow(stringResource(R.string.live_recorded), "row-recorded", top) {
                    items(recorded, key = { it.id }) { item ->
                        WideTile(item, images, item.seriesName ?: item.name, if (item.seriesName != null) item.name else null, { onOpen(item) }, modifier = if (item === recorded.first()) Modifier.focusRequester(first) else Modifier, image = item.wide ?: item.backdrop ?: item.poster)
                    }
                }
            }
        }
        if (planned.isNotEmpty()) {
            item(key = "planned") {
                TileRow(stringResource(R.string.live_planned), "row-planned", if (recorded.isEmpty()) top else Modifier) {
                    items(planned, key = { it.id }) { timer ->
                        val subtitle = listOfNotNull(
                            when { timer.running -> stringResource(R.string.live_running); timer.conflict -> stringResource(R.string.live_conflict); else -> null },
                            timer.channelName, timeRange(timer.startMs, timer.endMs, now),
                        ).joinToString(" · ")
                        TextTile(timer.title, subtitle, "timer-${timer.title}", if (recorded.isEmpty() && timer === planned.first()) Modifier.focusRequester(first) else Modifier) { onTimer(timer) }
                    }
                }
            }
        }
        if (series.isNotEmpty()) {
            item(key = "series") {
                TileRow(stringResource(R.string.live_series), "row-series-recordings", if (recorded.isEmpty() && planned.isEmpty()) top else Modifier) {
                    items(series, key = { it.id }) { one ->
                        val subtitle = if (one.options.anyChannel) stringResource(R.string.live_option_any) else one.channelName
                        TextTile(one.title, subtitle.orEmpty(), "series-${one.title}", if (recorded.isEmpty() && planned.isEmpty() && one === series.first()) Modifier.focusRequester(first) else Modifier) { onSeries(one) }
                    }
                }
            }
        }
    }
    InitialFocus(first, recorded.isNotEmpty(), planned.isNotEmpty(), series.isNotEmpty(), complete = complete)
}

@Composable
private fun TextTile(title: String, subtitle: String, tag: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.focusFrame(FoyarrDimens.TileRadius).remoteClickable(onClick = onClick)
            .width(230.dp).background(FoyarrColors.PinKey, RoundedCornerShape(FoyarrDimens.TileRadius)).padding(14.dp).testTag(tag),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = FoyarrType.RowTitle, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = FoyarrType.Small, color = FoyarrColors.TextSecondary, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
