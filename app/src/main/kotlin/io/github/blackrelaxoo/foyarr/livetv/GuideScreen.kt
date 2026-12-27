package io.github.blackrelaxoo.foyarr.livetv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.common.Tiles
import io.github.blackrelaxoo.foyarr.core.data.livetv.Channel
import io.github.blackrelaxoo.foyarr.core.data.livetv.Program
import io.github.blackrelaxoo.foyarr.core.data.livetv.ProgramKind
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable
import io.github.blackrelaxoo.foyarr.details.rememberImages
import io.github.blackrelaxoo.foyarr.rail.railRow
import java.time.ZoneId

private enum class Choosing { KIND, CHANNELS, DAY }

@Composable
fun GuideRoute(container: AppContainer, app: AppViewModel, profile: Profile) {
    val model = liveTvModel(container, profile)
    val state by model.state.collectAsStateWithLifecycle()
    val guide by model.guide.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    val settings by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf<ProgramKind?>(null) }
    var menu by remember { mutableStateOf<Pair<Program?, Channel>?>(null) }
    val now = rememberNow()
    LaunchedEffect(Unit) { model.refresh() }
    BackHandler { app.back(profile.id) }
    fun watch(channelId: String) = app.open(Destination.LivePlayer(profile.id, channelId))
    val channels = state.channels.orEmpty().filter { !settings.guideFavourites || it.favorite }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
        GuideScreen(
            channels = state.channels?.let { channels },
            failed = state.failed,
            guide = guide,
            now = now,
            startChannel = settings.lastChannel,
            images = rememberImages(container, profile),
            kind = kind,
            onKind = { kind = it },
            favouritesOnly = settings.guideFavourites,
            onFavouritesOnly = { only -> container.settings.updateProfile(profile.id) { it.copy(guideFavourites = only) } },
            need = model::need,
            onOk = { program, channel -> if (program == null || program.airing(System.currentTimeMillis())) watch(channel.id) else menu = program to channel },
            onMenu = { program, channel -> menu = program to channel },
        )
        RecordingNotice(notice, model::noticeShown)
    }
    menu?.let { (program, channel) ->
        if (program != null) {
            // The newest state of it, so a recording just planned can be cancelled.
            ProgramMenu(guide[channel.id]?.firstOrNull { it.id == program.id } ?: program, channel, state, model, ::watch) { menu = null }
        } else {
            ItemMenu(
                title = channel.name,
                actions = listOf(MenuAction(stringResource(R.string.live_watch_channel), "channel-watch") { watch(channel.id) }, favouriteAction(channel, model)),
                onDismiss = { menu = null },
            )
        }
    }
}

/**
 * The TV guide: time from left to right, a line for each channel, the present marked. The grid
 * keeps its own focus ([GuideGrid]) and takes the arrows itself; at its left edge the rail opens.
 */
@Composable
fun GuideScreen(
    channels: List<Channel>?,
    failed: Boolean,
    guide: Map<String, List<Program>>,
    now: Long,
    startChannel: String?,
    images: Images,
    kind: ProgramKind?,
    onKind: (ProgramKind?) -> Unit,
    favouritesOnly: Boolean,
    onFavouritesOnly: (Boolean) -> Unit,
    need: (List<String>, Long, Long) -> Unit,
    onOk: (Program?, Channel) -> Unit,
    onMenu: (Program?, Channel) -> Unit,
) {
    Loading(channels == null && !failed)
    val rows = channels.orEmpty()
    var grid by remember { mutableStateOf(GuideGrid.at(now)) }
    var choosing by remember { mutableStateOf<Choosing?>(null) }
    var focused by remember { mutableStateOf(false) }
    var placed by remember { mutableStateOf(false) }
    /** Counts up when a choice above changed what the grid shows: the focus goes there. */
    var toGrid by remember { mutableStateOf(0) }
    val focus = remember { FocusRequester() }
    val top = remember { FocusRequester() }
    val list = rememberLazyListState()
    val index = grid.channel.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
    val channel = rows.getOrNull(index)
    val programs = channel?.let { guide[it.id] }
    val program = grid.focused(programs)

    LaunchedEffect(now) { grid = grid.tick(now) }
    // On the channel watched last, once the channels are there.
    LaunchedEffect(rows.isNotEmpty()) {
        if (rows.isEmpty()) return@LaunchedEffect
        if (!placed) {
            placed = true
            grid = grid.copy(channel = rows.indexOfFirst { it.id == startChannel }.coerceAtLeast(0))
        }
        withFrameNanos {}
        runCatching { focus.requestFocus() }
    }
    LaunchedEffect(toGrid) {
        if (toGrid == 0) return@LaunchedEffect
        withFrameNanos {}
        runCatching { (if (rows.isEmpty()) top else focus).requestFocus() }
    }
    LaunchedEffect(index, rows.size) { if (rows.isNotEmpty()) list.scrollToItem((index - ROWS_ABOVE).coerceAtLeast(0)) }
    LaunchedEffect(index, grid.windowMs, rows, guide.isEmpty()) {
        val near = rows.subList((index - ROWS_AROUND).coerceAtLeast(0), (index + ROWS_AROUND).coerceAtMost(rows.size)).map { it.id }
        // One window ahead, so going right does not wait.
        if (near.isNotEmpty()) need(near, grid.windowMs, grid.endMs + GuideGrid.LENGTH_MS)
    }

    Column(Modifier.fillMaxSize().padding(top = 28.dp)) {
        Row(Modifier.padding(start = Tiles.Margin).railRow(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            FoyarrButton(kind?.let { stringResource(kindName(it)) } ?: stringResource(R.string.live_filter_all), { choosing = Choosing.KIND }, Modifier.focusRequester(top).testTag("guide-kind"), primary = false)
            FoyarrButton(stringResource(if (favouritesOnly) R.string.live_favourites else R.string.live_all_channels), { choosing = Choosing.CHANNELS }, Modifier.testTag("guide-channels"), primary = false)
            FoyarrButton(dayLabel(grid.windowMs, now), { choosing = Choosing.DAY }, Modifier.testTag("guide-day"), primary = false)
        }
        Column(Modifier.padding(start = Tiles.Margin, end = Tiles.Margin, top = 12.dp).height(84.dp).testTag("guide-info"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val message = when {
                failed -> R.string.live_failed
                channels == null -> R.string.watching_loading
                rows.isEmpty() -> if (favouritesOnly) R.string.live_no_favourites else R.string.live_no_channels
                else -> null
            }
            if (message != null) Text(stringResource(message), style = FoyarrType.Body, color = FoyarrColors.TextSecondary)
            if (channel != null) {
                Text(program?.title ?: channel.name, style = FoyarrType.RowTitle, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                program?.let {
                    Text(
                        listOfNotNull(channel.name, timeRange(it.startMs, it.endMs, now), programDetail(it), if (it.recorded) stringResource(R.string.live_will_record) else null).joinToString(" · "),
                        style = FoyarrType.Small, color = FoyarrColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    it.overview?.let { text -> Text(text, style = FoyarrType.Small, color = FoyarrColors.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
        if (channel != null) {
            TimeAxis(grid, now)
            val spoken = listOfNotNull(channel.name, program?.title, program?.let { timeRange(it.startMs, it.endMs, now) }).joinToString(", ")
            Box(
                Modifier
                    .fillMaxSize()
                    .focusRequester(focus)
                    .onFocusChanged { focused = it.isFocused }
                    .onKeyEvent { event ->
                        val next = when (event.key) {
                            Key.DirectionRight -> grid.right(programs)
                            Key.DirectionLeft -> grid.left(programs)
                            Key.DirectionDown -> grid.down(rows.size)
                            Key.DirectionUp -> grid.up()
                            Key.ChannelDown, Key.PageDown -> grid.page(PAGE, rows.size)
                            Key.ChannelUp, Key.PageUp -> grid.page(-PAGE, rows.size)
                            Key.MediaFastForward -> grid.jump(grid.windowMs + GuideGrid.LENGTH_MS)
                            Key.MediaRewind -> grid.jump(grid.windowMs - GuideGrid.LENGTH_MS)
                            else -> return@onKeyEvent false
                        }
                        when {
                            next != null -> {
                                if (event.type == KeyEventType.KeyDown) grid = next
                                true
                            }
                            event.key == Key.DirectionUp -> {
                                if (event.type == KeyEventType.KeyDown) top.requestFocus()
                                true
                            }
                            // The left edge: the rail opens.
                            else -> false
                        }
                    }
                    .remoteClickable(onLongClick = { onMenu(program, channel) }) { onOk(program, channel) }
                    .semantics {
                        contentDescription = spoken
                        liveRegion = LiveRegionMode.Polite
                    }
                    .testTag("guide-grid"),
            ) {
                LazyColumn(Modifier.fillMaxSize(), state = list, userScrollEnabled = false) {
                    itemsIndexed(rows, key = { _, it -> it.id }) { at, row ->
                        GuideRow(row, guide[row.id], grid, now, kind, images, focusedId = if (focused && at == index) program?.id ?: "" else null)
                    }
                }
                // Now: a line through all channels.
                if (now in grid.windowMs until grid.endMs) {
                    Box(Modifier.offset(x = CHANNELS + (now - grid.windowMs).dp()).width(2.dp).fillMaxHeight().background(LocalAccent.current).testTag("guide-now"))
                }
            }
        }
    }

    when (choosing) {
        Choosing.KIND -> ItemMenu(
            title = stringResource(R.string.live_filter),
            actions = (listOf(null) + ProgramKind.entries).map { one ->
                MenuAction(one?.let { stringResource(kindName(it)) } ?: stringResource(R.string.live_filter_all), "kind-${one?.name?.lowercase() ?: "all"}", selected = one == kind) { onKind(one); toGrid++ }
            },
            onDismiss = { choosing = null },
        )
        Choosing.CHANNELS -> ItemMenu(
            title = stringResource(R.string.live_channels),
            actions = listOf(
                MenuAction(stringResource(R.string.live_all_channels), "channels-all", selected = !favouritesOnly) { onFavouritesOnly(false); grid = grid.copy(channel = 0); toGrid++ },
                MenuAction(stringResource(R.string.live_favourites), "channels-favourites", selected = favouritesOnly) { onFavouritesOnly(true); grid = grid.copy(channel = 0); toGrid++ },
            ),
            onDismiss = { choosing = null },
        )
        Choosing.DAY -> ItemMenu(
            title = stringResource(R.string.live_go_to),
            actions = buildList {
                val today = dayOf(now)
                val zone = ZoneId.systemDefault()
                add(MenuAction(stringResource(R.string.live_now), "day-now") { grid = grid.jump(now); toGrid++ })
                for (days in 0L..DAYS) {
                    val evening = today.plusDays(days).atTime(EVENING_HOUR, EVENING_MINUTE).atZone(zone).toInstant().toEpochMilli()
                    if (evening <= now) continue
                    val name = when (days) { 0L -> stringResource(R.string.live_tonight); 1L -> stringResource(R.string.live_tomorrow_evening); else -> stringResource(R.string.live_evening, dayName(today.plusDays(days))) }
                    add(MenuAction(name, "day-$days") { grid = grid.jump(evening); toGrid++ })
                }
            },
            onDismiss = { choosing = null },
        )
        null -> Unit
    }
}

@Composable
private fun dayLabel(ms: Long, now: Long): String = when (val day = dayOf(ms)) {
    dayOf(now) -> stringResource(R.string.live_today)
    dayOf(now).plusDays(1) -> stringResource(R.string.live_tomorrow)
    else -> dayName(day)
}

@Composable
private fun TimeAxis(grid: GuideGrid, now: Long) {
    Box(Modifier.fillMaxWidth().height(20.dp).clipToBounds().testTag("guide-axis")) {
        for (step in 0 until (GuideGrid.LENGTH_MS / GuideGrid.STEP_MS)) {
            val at = grid.windowMs + step * GuideGrid.STEP_MS
            val running = now in at until at + GuideGrid.STEP_MS
            Text(clockTime(at), style = FoyarrType.Small, color = if (running) FoyarrColors.Text else FoyarrColors.TextMuted, modifier = Modifier.offset(x = CHANNELS + (at - grid.windowMs).dp()))
        }
    }
}

@Composable
private fun GuideRow(channel: Channel, programs: List<Program>?, grid: GuideGrid, now: Long, kind: ProgramKind?, images: Images, focusedId: String?) {
    Row(Modifier.fillMaxWidth().height(ROW).testTag("guide-row-${channel.name}")) {
        Row(Modifier.width(CHANNELS).fillMaxHeight().padding(start = Tiles.Margin, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(channel.number.orEmpty(), style = FoyarrType.Small, color = FoyarrColors.TextMuted, maxLines = 1, modifier = Modifier.width(24.dp))
            ChannelLogo(channel, images, 58.dp, 30.dp)
            if (channel.favorite) Text("★", style = FoyarrType.Small, color = FoyarrColors.TextMuted)
        }
        Box(Modifier.fillMaxSize().clipToBounds()) {
            val shown = programs.orEmpty().filter { it.endMs > grid.windowMs && it.startMs < grid.endMs + GuideGrid.STEP_MS }
            if (shown.isEmpty()) {
                Cell(stringResource(if (programs == null) R.string.live_loading_short else R.string.live_no_information), 0f, GuideGrid.LENGTH_MS + GuideGrid.STEP_MS, focused = focusedId != null, airing = false, dimmed = true, recorded = false)
            }
            shown.forEach { program ->
                val from = (program.startMs - grid.windowMs).coerceAtLeast(0)
                Cell(
                    // Began before the window: an arrow says so.
                    (if (program.startMs < grid.windowMs) "‹ " else "") + program.title,
                    from.toFloat(), program.endMs - grid.windowMs - from,
                    focused = program.id == focusedId, airing = program.airing(now), dimmed = kind != null && kind !in program.kinds, recorded = program.recorded,
                )
            }
        }
    }
}

@Composable
private fun Cell(title: String, fromMs: Float, lengthMs: Long, focused: Boolean, airing: Boolean, dimmed: Boolean, recorded: Boolean) {
    val background = when { focused -> FoyarrColors.PrimaryButton; airing -> FoyarrColors.SecondaryButton; else -> CELL }
    Row(
        Modifier.offset(x = fromMs.toLong().dp()).width((lengthMs.dp() - 2.dp).coerceAtLeast(2.dp)).fillMaxHeight().padding(vertical = 1.dp)
            .alpha(if (dimmed && !focused) 0.4f else 1f)
            .background(background, RoundedCornerShape(5.dp))
            .then(if (focused) Modifier.testTag("guide-focused") else Modifier)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (recorded) Text("● ", style = FoyarrType.Small, color = RECORD)
        Text(title, style = FoyarrType.Small, color = if (focused) FoyarrColors.OnPrimaryButton else FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal fun kindName(kind: ProgramKind): Int = when (kind) {
    ProgramKind.FILM -> R.string.live_kind_films
    ProgramKind.SERIES -> R.string.live_kind_series
    ProgramKind.SPORT -> R.string.live_kind_sport
    ProgramKind.NEWS -> R.string.live_kind_news
    ProgramKind.KIDS -> R.string.live_kind_kids
}

/** Time to width. */
private fun Long.dp() = (this / 60_000f * MINUTE).dp

private const val MINUTE = 6.4f
private val CHANNELS = 160.dp
private val ROW = 44.dp
private val CELL = Color(0xFF1C1C1C)
private val RECORD = Color(0xFFFF5A5A)
private const val ROWS_ABOVE = 3
private const val ROWS_AROUND = 12
private const val PAGE = 7
private const val DAYS = 7L
private const val EVENING_HOUR = 20
private const val EVENING_MINUTE = 0
