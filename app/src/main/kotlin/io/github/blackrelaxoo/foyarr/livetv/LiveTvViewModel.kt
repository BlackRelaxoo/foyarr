package io.github.blackrelaxoo.foyarr.livetv

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.livetv.Channel
import io.github.blackrelaxoo.foyarr.core.data.livetv.LiveTv
import io.github.blackrelaxoo.foyarr.core.data.livetv.PlannedRecording
import io.github.blackrelaxoo.foyarr.core.data.livetv.Program
import io.github.blackrelaxoo.foyarr.core.data.livetv.ProgramKind
import io.github.blackrelaxoo.foyarr.core.data.livetv.RecordingOptions
import io.github.blackrelaxoo.foyarr.core.data.livetv.SeriesRecording
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the Live TV screens show; null lists were not loaded yet. */
data class LiveTvState(
    val channels: List<Channel>? = null,
    val onNow: List<Program> = emptyList(),
    /** Under null everything that starts next, under a kind only films, sport … */
    val coming: Map<ProgramKind?, List<Program>> = emptyMap(),
    val recordings: List<MediaItem>? = null,
    val planned: List<PlannedRecording>? = null,
    val series: List<SeriesRecording>? = null,
    val mayRecord: Boolean = false,
    val failed: Boolean = false,
    /** The rows and the recordings are there too, not only the channels. */
    val loaded: Boolean = false,
)

/** What a recording request ended with, for the short notice. */
enum class RecordResult { PLANNED, SERIES_PLANNED, SAVED, CANCELLED, FAILED }

/**
 * Live TV of one profile: the channels, the rows, the recordings and the guide. One for the page,
 * the guide, the recordings and the channel player, so changing between them loads nothing twice.
 */
class LiveTvViewModel(private val live: LiveTv?, private val clock: () -> Long = System::currentTimeMillis) : ViewModel() {
    private val mutableState = MutableStateFlow(LiveTvState())
    val state: StateFlow<LiveTvState> = mutableState.asStateFlow()

    /** Programmes by channel, by start. */
    private val mutableGuide = MutableStateFlow<Map<String, List<Program>>>(emptyMap())
    val guide: StateFlow<Map<String, List<Program>>> = mutableGuide.asStateFlow()

    private val mutableNotice = MutableStateFlow<RecordResult?>(null)
    val notice: StateFlow<RecordResult?> = mutableNotice.asStateFlow()

    private var refreshing: Job? = null

    /** Parts of the guide that were asked for: first channel of the group and the block of hours. */
    private val asked = mutableSetOf<Pair<String, Long>>()

    fun refresh() {
        val live = live ?: return mutableState.update { it.copy(failed = true) }
        if (refreshing?.isActive == true) return
        refreshing = viewModelScope.launch { quietly { load(live) } }
    }

    private suspend fun load(live: LiveTv) = coroutineScope {
        val channels = async { live.channels() }
        val now = async { live.onNow() }
        val coming = (listOf(null) + ROWS).map { kind -> async { kind to live.comingUp(kind) } }
        val may = async { live.mayRecord() }
        val planned = async { live.planned() }
        val series = async { live.series() }
        val recordings = async { live.recordings() }
        val list = channels.await()
        mutableState.update { it.copy(channels = list ?: it.channels, failed = list == null && it.channels == null) }
        mutableState.update { old ->
            old.copy(
                onNow = now.await() ?: old.onNow,
                coming = coming.associate { row -> row.await().let { (kind, items) -> kind to (items ?: old.coming[kind].orEmpty()) } },
                mayRecord = may.await(),
                planned = planned.await() ?: old.planned,
                series = series.await() ?: old.series,
                recordings = recordings.await() ?: old.recordings,
                loaded = true,
            )
        }
    }

    /** Makes sure the guide of [channelIds] is there between two times; what is there already is not asked again. */
    fun need(channelIds: List<String>, fromMs: Long, toMs: Long) {
        val live = live ?: return
        val all = state.value.channels.orEmpty().map { it.id }
        val groups = all.chunked(GROUP).filter { group -> group.any { it in channelIds } }
        for (group in groups) {
            val blocks = (fromMs.floorDiv(BLOCK_MS)..(toMs - 1).floorDiv(BLOCK_MS)).filter { asked.add(group.first() to it) }
            if (blocks.isEmpty()) continue
            viewModelScope.launch {
                // Asked together, shown in their order: with only the later part there, a line would
                // look complete while what is on screen is still missing.
                blocks.map { block -> block to async { quietly { live.guide(group, block * BLOCK_MS, (block + 1) * BLOCK_MS) } } }.forEach { (block, answer) ->
                    val found = answer.await()
                    if (found == null) asked -= group.first() to block else add(group, found)
                }
            }
        }
    }

    private fun add(channels: List<String>, found: List<Program>) = mutableGuide.update { old ->
        val new = found.groupBy { it.channelId }
        old + channels.associateWith { id ->
            val fresh = new[id].orEmpty()
            val ids = fresh.mapTo(HashSet()) { it.id }
            (old[id].orEmpty().filter { it.id !in ids } + fresh).sortedBy { it.startMs }
        }
    }

    fun record(program: Program, options: RecordingOptions? = null) = act(RecordResult.PLANNED) { it.record(program.id, options) }
    fun recordSeries(program: Program, options: RecordingOptions? = null) = act(RecordResult.SERIES_PLANNED) { it.recordSeries(program.id, options) }
    fun changeSeries(id: String, options: RecordingOptions) = act(RecordResult.SAVED) { it.changeSeries(id, options) }
    fun cancel(timerId: String) = act(RecordResult.CANCELLED) { it.cancel(timerId) }
    fun cancelSeries(id: String) = act(RecordResult.CANCELLED) { it.cancelSeries(id) }

    suspend fun defaults(program: Program): RecordingOptions = quietly { live?.defaults(program.id) } ?: RecordingOptions()

    private fun act(done: RecordResult, block: suspend (LiveTv) -> Boolean) {
        val live = live ?: return
        viewModelScope.launch {
            val worked = quietly { block(live) } == true
            mutableNotice.value = if (worked) done else RecordResult.FAILED
            if (!worked) return@launch
            // The guide marks what is recorded; it stays on screen until the new answers are there.
            val parts = asked.toList()
            asked.clear()
            refreshing?.join()
            refresh()
            parts.forEach { (first, block) -> need(listOf(first), block * BLOCK_MS, (block + 1) * BLOCK_MS) }
        }
    }

    fun noticeShown() {
        mutableNotice.value = null
    }

    fun setFavorite(channel: Channel, favorite: Boolean) {
        fun mark(on: Boolean) = mutableState.update { s -> s.copy(channels = s.channels?.map { if (it.id == channel.id) it.copy(favorite = on) else it }) }
        mark(favorite)
        viewModelScope.launch { if (quietly { live?.setFavorite(channel.id, favorite) } != true) mark(!favorite) }
    }

    /** What is on [channelId] now and next, as far as it is known. */
    fun nowAndNext(channelId: String): Pair<Program?, Program?> = nowAndNext(guide.value[channelId], state.value.channels?.firstOrNull { it.id == channelId }?.now, clock())

    /** The app asks to sign in once more by itself. */
    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (_: ProxyExpiredException) {
        null
    }

    companion object {
        /** The rows of the page that look for one kind of programme. */
        val ROWS = listOf(ProgramKind.FILM, ProgramKind.SPORT, ProgramKind.KIDS, ProgramKind.NEWS)
        const val GROUP = 20
        const val BLOCK_MS = 3 * 3_600_000L

        fun nowAndNext(guide: List<Program>?, known: Program?, nowMs: Long): Pair<Program?, Program?> {
            val now = guide?.firstOrNull { it.airing(nowMs) } ?: known?.takeIf { it.airing(nowMs) }
            return now to guide?.firstOrNull { it.startMs >= (now?.endMs ?: nowMs) }
        }
    }
}

@Composable
fun liveTvModel(container: AppContainer, profile: Profile): LiveTvViewModel = viewModel(
    key = "live-tv-${profile.id}",
    factory = viewModelFactory { initializer { LiveTvViewModel(container.liveTv(profile)) } },
)
