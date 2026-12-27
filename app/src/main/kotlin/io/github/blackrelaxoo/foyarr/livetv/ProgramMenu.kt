package io.github.blackrelaxoo.foyarr.livetv

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.core.data.livetv.Channel
import io.github.blackrelaxoo.foyarr.core.data.livetv.Program
import io.github.blackrelaxoo.foyarr.core.data.livetv.ProgramKind
import io.github.blackrelaxoo.foyarr.core.data.livetv.RecordingOptions
import io.github.blackrelaxoo.foyarr.core.data.livetv.SeriesRecording
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import kotlinx.coroutines.delay

@Composable
fun clockTime(ms: Long): String = DateFormat.getTimeFormat(LocalContext.current).format(Date(ms))

/** "20:15 – 21:45", with the day in front when it is not today. */
@Composable
fun timeRange(startMs: Long, endMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val range = stringResource(R.string.live_time_range, clockTime(startMs), clockTime(endMs))
    val day = dayOf(startMs)
    return if (day == dayOf(nowMs) || startMs <= nowMs) range else "${dayName(day)}, $range"
}

internal fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
internal fun dayName(day: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEdM"), locale).format(day)
}

/** "S1 E4 · Folge 4", or what else is known about a programme. */
@Composable
fun programDetail(program: Program): String? = listOfNotNull(
    if (program.season != null && program.episode != null) stringResource(R.string.episode_number, program.season!!, program.episode!!) else null,
    program.episodeTitle?.takeIf { it.isNotBlank() },
    program.year?.takeIf { ProgramKind.FILM in program.kinds }?.toString(),
    if (program.live) stringResource(R.string.live_live) else null,
    if (program.premiere) stringResource(R.string.live_premiere) else null,
    if (program.repeat) stringResource(R.string.live_repeat) else null,
).joinToString(" · ").ifBlank { null }

private enum class Page { MAIN, ONCE, SERIES }

/** The menu of a programme: watch its channel, record it or the series, with the options Jellyfin offers. */
@Composable
fun ProgramMenu(program: Program, channel: Channel?, state: LiveTvState, model: LiveTvViewModel, onWatch: ((String) -> Unit)?, onDismiss: () -> Unit) {
    var page by remember { mutableStateOf(Page.MAIN) }
    var from by remember { mutableStateOf<String?>(null) }
    fun back(line: String) {
        from = line
        page = Page.MAIN
    }
    val now = System.currentTimeMillis()
    val text = listOfNotNull(
        listOfNotNull(program.channelName ?: channel?.name, timeRange(program.startMs, program.endMs, now)).joinToString(" · "),
        programDetail(program),
        program.overview?.take(OVERVIEW),
    ).joinToString("\n")
    val series = state.series.orEmpty().firstOrNull { it.id == program.seriesTimerId }
    var options by remember { mutableStateOf<RecordingOptions?>(series?.options) }
    LaunchedEffect(page) { if (page != Page.MAIN && options == null) options = model.defaults(program) }
    when (page) {
        Page.MAIN -> ItemMenu(
            title = program.title,
            text = text,
            wide = true,
            actions = buildList {
                if (onWatch != null) add(MenuAction(stringResource(if (program.airing(now)) R.string.live_watch else R.string.live_watch_channel), "program-watch") { onWatch(program.channelId) })
                if (state.mayRecord && program.endMs > now) {
                    val timer = program.timerId
                    if (timer == null) {
                        add(MenuAction(stringResource(R.string.live_record), "program-record") { model.record(program) })
                        add(MenuAction(stringResource(R.string.live_record_options), "program-options", keepOpen = true) { page = Page.ONCE })
                    } else {
                        add(MenuAction(stringResource(if (program.airing(now)) R.string.live_record_stop else R.string.live_record_cancel), "program-cancel") { model.cancel(timer) })
                    }
                    if (series != null) {
                        add(MenuAction(stringResource(R.string.live_series_options), "program-series-options", keepOpen = true) { page = Page.SERIES })
                        add(MenuAction(stringResource(R.string.live_series_cancel), "program-series-cancel") { model.cancelSeries(series.id) })
                    } else if (ProgramKind.SERIES in program.kinds) {
                        add(MenuAction(stringResource(R.string.live_series_record), "program-series", keepOpen = true) { page = Page.SERIES })
                    }
                }
                channel?.let { add(favouriteAction(it, model)) }
            },
            focus = from,
            onDismiss = onDismiss,
        )
        Page.ONCE -> RecordingOptionsMenu(program.title, options, seriesRecording = false, stringResource(R.string.live_record), { options = it }, { model.record(program, it) }, onBack = { back("program-options") }, onDismiss)
        Page.SERIES -> RecordingOptionsMenu(
            program.title, options, seriesRecording = true, stringResource(if (series != null) R.string.live_options_save else R.string.live_series_record), { options = it },
            { if (series != null && it != null) model.changeSeries(series.id, it) else model.recordSeries(program, it) },
            onBack = { back(if (series != null) "program-series-options" else "program-series") }, onDismiss,
        )
    }
}

@Composable
fun favouriteAction(channel: Channel, model: LiveTvViewModel) =
    MenuAction(stringResource(if (channel.favorite) R.string.live_favourite_remove else R.string.live_favourite_add, channel.name), "channel-favourite") { model.setFavorite(channel, !channel.favorite) }

/** The options of a series recording that exists already. */
@Composable
fun SeriesMenu(series: SeriesRecording, model: LiveTvViewModel, onDismiss: () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(series.options) }
    if (editing) {
        RecordingOptionsMenu(series.title, options, seriesRecording = true, stringResource(R.string.live_options_save), { options = it }, { model.changeSeries(series.id, it ?: series.options) }, onBack = { editing = false }, onDismiss)
    } else {
        ItemMenu(
            title = series.title,
            actions = listOf(
                MenuAction(stringResource(R.string.live_series_options), "series-options", keepOpen = true) { editing = true },
                MenuAction(stringResource(R.string.live_series_cancel), "series-cancel") { model.cancelSeries(series.id) },
            ),
            onDismiss = onDismiss,
        )
    }
}

/** What Jellyfin lets one choose; each press goes to the next value, the first line records or saves. */
@Composable
private fun RecordingOptionsMenu(
    title: String,
    options: RecordingOptions?,
    seriesRecording: Boolean,
    confirm: String,
    change: (RecordingOptions) -> Unit,
    onConfirm: (RecordingOptions?) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val current = options ?: RecordingOptions()
    @Composable fun minutes(value: Int) = if (value == 0) stringResource(R.string.live_on_time) else stringResource(R.string.live_minutes, value)
    @Composable fun line(label: Int, value: String, tag: String, next: RecordingOptions) = MenuAction(stringResource(R.string.menu_value, stringResource(label), value), tag, keepOpen = true) { change(next) }
    ItemMenu(
        title = title,
        wide = true,
        actions = buildList {
            add(MenuAction(confirm, "options-confirm") { onConfirm(options) })
            // The server's own defaults are on their way; changing something before would lose them.
            if (options == null) return@buildList
            if (seriesRecording) {
                add(line(R.string.live_option_episodes, stringResource(if (current.newOnly) R.string.live_option_new else R.string.live_option_all), "option-new", current.copy(newOnly = !current.newOnly)))
                add(line(R.string.live_option_channel, stringResource(if (current.anyChannel) R.string.live_option_any else R.string.live_option_this), "option-channel", current.copy(anyChannel = !current.anyChannel)))
                add(line(R.string.live_option_time, stringResource(if (current.anyTime) R.string.live_option_any_time else R.string.live_option_same_time), "option-time", current.copy(anyTime = !current.anyTime)))
                add(line(R.string.live_option_library, stringResource(if (current.skipInLibrary) R.string.live_option_skip else R.string.live_option_again), "option-library", current.copy(skipInLibrary = !current.skipInLibrary)))
                add(line(R.string.live_option_keep, if (current.keepUpTo == 0) stringResource(R.string.live_option_keep_all) else current.keepUpTo.toString(), "option-keep", current.copy(keepUpTo = KEEP.after(current.keepUpTo))))
            }
            add(line(R.string.live_option_early, minutes(current.startEarlyMinutes), "option-early", current.copy(startEarlyMinutes = PADDING.after(current.startEarlyMinutes))))
            add(line(R.string.live_option_late, minutes(current.stopLateMinutes), "option-late", current.copy(stopLateMinutes = PADDING.after(current.stopLateMinutes))))
        },
        onDismiss = onDismiss,
    )
}

private val PADDING = listOf(0, 1, 2, 5, 10, 15, 30, 60)
private val KEEP = listOf(0, 1, 2, 3, 5, 10, 20, 50)
private const val OVERVIEW = 260

/** The next larger value, or the first after the last. */
internal fun List<Int>.after(value: Int): Int = firstOrNull { it > value } ?: first()

/** "Will be recorded" and the like, for a few seconds at the top. */
@Composable
fun BoxScope.RecordingNotice(result: RecordResult?, onShown: () -> Unit) {
    result ?: return
    LaunchedEffect(result) {
        delay(NOTICE_MS)
        onShown()
    }
    val text = when (result) {
        RecordResult.PLANNED -> R.string.live_notice_planned
        RecordResult.SERIES_PLANNED -> R.string.live_notice_series
        RecordResult.SAVED -> R.string.live_notice_saved
        RecordResult.CANCELLED -> R.string.live_notice_cancelled
        RecordResult.FAILED -> R.string.live_notice_failed
    }
    Text(
        stringResource(text), style = FoyarrType.Body, color = FoyarrColors.OnPrimaryButton,
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp).background(FoyarrColors.PrimaryButton, RoundedCornerShape(8.dp)).padding(horizontal = 16.dp, vertical = 8.dp).testTag("recording-notice"),
    )
}

private const val NOTICE_MS = 4_000L
