package io.github.blackrelaxoo.foyarr.details

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.blackrelaxoo.foyarr.PlayRequest
import io.github.blackrelaxoo.foyarr.core.data.library.ItemDetails
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.library.Version
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrAbility
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrSource
import io.github.blackrelaxoo.foyarr.playRequest
import io.github.blackrelaxoo.foyarr.requests.OutsideState
import io.github.blackrelaxoo.foyarr.requests.ask
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** No subtitles, as a choice (null means Jellyfin's default). */
const val SUBTITLES_OFF = -1

data class DetailsState(
    /** What is known: the tile's item at first, then the full item. */
    val item: MediaItem?,
    val details: ItemDetails? = null,
    val failed: Boolean = false,
    val version: Int = 0,
    /** Chosen audio stream index, null for the version's default. */
    val audio: Int? = null,
    /** Chosen subtitle stream index, [SUBTITLES_OFF], or null for the default. */
    val subtitle: Int? = null,
    val season: Int = 0,
    /** Episodes by season id; every season is loaded, so changing tabs never waits. */
    val episodes: Map<String, List<MediaItem>> = emptyMap(),
    /** Seasons whose episodes are still on their way. */
    val coming: Set<String> = emptySet(),
) {
    val chosenVersion: Version? get() = details?.versions?.getOrNull(version)
    val seasonId: String? get() = details?.seasons?.getOrNull(season)?.id

    /** The audio track that will play. */
    val audioTrack get() = chosenVersion?.let { v -> v.audio.firstOrNull { it.index == (audio ?: v.defaultAudio) } ?: v.audio.firstOrNull() }

    /** The subtitle track that will show, or null for none. */
    val subtitleTrack get() = chosenVersion?.let { v ->
        when (val index = subtitle ?: v.defaultSubtitle) {
            null, SUBTITLES_OFF -> null
            else -> v.subtitles.firstOrNull { it.index == index }
        }
    }
}

/** The details page of one film, episode, series or collection. */
class DetailsViewModel(
    private val library: LibraryRepository?,
    itemId: String,
    preview: MediaItem?,
    saved: SavedStateHandle = SavedStateHandle(),
    /** The way to Seerr now, for the seasons that are not here (S4). */
    private val seerr: () -> SeerrSource? = { null },
) : ViewModel() {
    /** What was chosen before Android closed the app in the background; the season counts once the details are here. */
    private val before = saved.get<Bundle>(CHOICE)
    private val mutableState = MutableStateFlow(DetailsState(preview, version = before?.int(VERSION) ?: 0, audio = before?.int(AUDIO), subtitle = before?.int(SUBTITLE)))
    val state: StateFlow<DetailsState> = mutableState.asStateFlow()
    private val id = itemId

    init {
        saved.setSavedStateProvider(CHOICE) {
            val now = state.value
            Bundle().apply {
                putInt(VERSION, now.version)
                now.audio?.let { putInt(AUDIO, it) }
                now.subtitle?.let { putInt(SUBTITLE, it) }
                (if (now.details != null) now.season else before?.int(SEASON))?.let { putInt(SEASON, it) }
            }
        }
    }

    private fun Bundle.int(name: String): Int? = if (containsKey(name)) getInt(name) else null

    /** Loads (again, after playback) without moving the focus or the chosen tracks. */
    fun load() {
        val library = library ?: return mutableState.update { it.copy(failed = true) }
        viewModelScope.launch {
            val details = guard { library.details(id) }
            if (details == null) {
                mutableState.update { it.copy(failed = it.details == null) }
                return@launch
            }
            mutableState.update { old ->
                val season = if (old.details != null) old.season else before?.int(SEASON) ?: details.seasons.indexOfFirst { it.id == details.nextUp?.seasonId }.coerceAtLeast(0)
                old.copy(item = details.item, details = details, failed = false, season = season.coerceAtMost((details.seasons.size - 1).coerceAtLeast(0)), version = old.version.takeIf { it in details.versions.indices } ?: 0)
            }
            if (details.item.kind == ItemKind.SERIES) {
                launch { loadOutside(details.tmdbId) }
                loadSeasons(library, details)
            }
        }
    }

    private val mutableOutside = MutableStateFlow<OutsideState?>(null)

    /** What Seerr knows about the series: which seasons are missing or on their way. Null without Seerr or an answer. */
    val outside: StateFlow<OutsideState?> = mutableOutside.asStateFlow()
    private var tmdbId: Int? = null

    private suspend fun loadOutside(id: Int?) = coroutineScope {
        tmdbId = id ?: return@coroutineScope
        val source = seerr()?.takeIf { SeerrAbility.TITLES in it.can } ?: return@coroutineScope mutableOutside.update { null }
        val me = async { if (SeerrAbility.REQUESTS in source.can) source.me().orNull else null }
        val answer = source.title(SeerrKind.SERIES, id).orNull ?: return@coroutineScope
        mutableOutside.update { old -> (old ?: OutsideState(SeerrKind.SERIES)).copy(details = answer, me = me.await() ?: old?.me) }
    }

    /** Every minute while a season downloads, and as soon as the plugin was found. */
    fun refreshOutside() {
        viewModelScope.launch { loadOutside(tmdbId) }
    }

    /** "Request seasons": [seasons], or all that is missing. */
    fun requestSeasons(seasons: List<Int>?) {
        val source = seerr() ?: return
        val id = tmdbId ?: return
        if (outside.value?.sending != false) return
        mutableOutside.update { it?.copy(sending = true, outcome = null) }
        viewModelScope.launch {
            val outcome = source.ask(SeerrKind.SERIES, id, seasons)
            mutableOutside.update { it?.copy(outcome = outcome) }
            loadOutside(id)
            mutableOutside.update { it?.copy(sending = false) }
        }
    }

    fun outcomeSeen() = mutableOutside.update { it?.copy(outcome = null) }

    private suspend fun loadSeasons(library: LibraryRepository, details: ItemDetails) {
        // The season in sight first, then the others in the background; a series can have dozens.
        val left = details.seasons.toMutableList()
        while (left.isNotEmpty()) {
            mutableState.update { state -> state.copy(coming = left.map { it.id }.filterTo(mutableSetOf()) { it !in state.episodes }) }
            val season = left.firstOrNull { it.id == state.value.seasonId } ?: left.first()
            left -= season
            val episodes = guard { library.episodes(details.item.id, season.id) }
            mutableState.update { it.copy(episodes = if (episodes == null) it.episodes else it.episodes + (season.id to episodes), coming = it.coming - season.id) }
        }
    }

    fun selectSeason(index: Int) = mutableState.update { it.copy(season = index) }
    fun chooseVersion(index: Int) = mutableState.update { it.copy(version = index, audio = null, subtitle = null) }
    fun chooseAudio(index: Int) = mutableState.update { it.copy(audio = index) }
    fun chooseSubtitle(index: Int) = mutableState.update { it.copy(subtitle = index) }

    /** Film, episode or video: plays it with the chosen version and tracks. */
    fun request(fromStart: Boolean, startMs: Long? = null): PlayRequest? {
        val current = state.value
        val item = current.item ?: return null
        val start = startMs ?: if (fromStart || !item.resumable) 0 else item.positionTicks / TICKS_PER_MS
        return PlayRequest(
            itemId = item.id,
            name = item.name,
            startMs = start,
            mediaSourceId = current.chosenVersion?.id?.takeIf { (current.details?.versions?.size ?: 0) > 1 },
            audioIndex = current.audio,
            subtitleIndex = current.subtitle,
            seenSeries = item.playRequest().seenSeries.takeIf { startMs == null },
        )
    }

    /** Series: the episode to continue with, then the rest of the series in order. */
    fun seriesRequest(fromBeginning: Boolean = false): PlayRequest? {
        val all = allEpisodes().filterNot { it.missing }
        val next = if (fromBeginning) all.firstOrNull() else state.value.details?.nextUp ?: all.firstOrNull { !it.played } ?: all.firstOrNull()
        next ?: return null
        val after = all.dropWhile { it.id != next.id }.drop(1).map { it.id }
        val start = if (!fromBeginning && next.resumable) next.positionTicks / TICKS_PER_MS else 0
        return PlayRequest(next.id, next.name, start, queue = after)
    }

    /** Collection: the first unwatched title, then the others. */
    fun collectionRequest(): PlayRequest? {
        val members = state.value.details?.members.orEmpty().filter { it.playable }
        // A playlist plays in its own order from the top; a collection from the first title not seen.
        val playlist = state.value.item?.kind == ItemKind.PLAYLIST
        val first = (if (playlist) null else members.firstOrNull { !it.played }) ?: members.firstOrNull() ?: return null
        return PlayRequest(first.id, first.name, if (first.resumable) first.positionTicks / TICKS_PER_MS else 0, queue = members.filter { it.id != first.id }.map { it.id })
    }

    /** Every episode or member in a random order. */
    fun shuffleRequest(): PlayRequest? {
        val pool = (allEpisodes().filterNot { it.missing } + state.value.details?.members.orEmpty().filter { it.playable }).shuffled()
        val first = pool.firstOrNull() ?: return null
        return PlayRequest(first.id, first.name, 0, queue = pool.drop(1).map { it.id })
    }

    /** An episode of the row: plays it, then the rest of the series. */
    fun episodeRequest(episode: MediaItem, fromStart: Boolean): PlayRequest {
        val after = allEpisodes().filterNot { it.missing }.dropWhile { it.id != episode.id }.drop(1).map { it.id }
        return episode.playRequest(fromStart, after)
    }

    private fun allEpisodes(): List<MediaItem> {
        val current = state.value
        return current.details?.seasons.orEmpty().flatMap { current.episodes[it.id].orEmpty() }
    }

    fun setFavorite(favorite: Boolean) = change({ it.copy(favorite = favorite) }) { it.setFavorite(id, favorite) }

    fun setLikes(likes: Boolean?) = change({ it.copy(likes = likes) }) { it.setLikes(id, likes) }

    fun setPlayed(played: Boolean) = change({ it.copy(played = played, positionTicks = if (played) 0 else it.positionTicks) }) {
        it.setPlayed(id, played).also { ok -> if (ok && state.value.item?.kind == ItemKind.SERIES) load() }
    }

    /** Deletes the title from the server; false when it may not or the call failed. */
    suspend fun delete(): Boolean = try {
        library?.delete(id) == true
    } catch (_: ProxyExpiredException) {
        false
    }

    /** An episode marked watched or not from its menu. */
    fun setEpisodePlayed(episode: MediaItem, played: Boolean) {
        val library = library ?: return
        val seasonId = episode.seasonId ?: state.value.seasonId ?: return
        fun patch(value: Boolean) = mutableState.update { s ->
            s.copy(episodes = s.episodes + (seasonId to s.episodes[seasonId].orEmpty().map { if (it.id == episode.id) it.copy(played = value, positionTicks = if (value) 0 else it.positionTicks) else it }))
        }
        patch(played)
        viewModelScope.launch { if (guard { library.setPlayed(episode.id, played) } != true) patch(!played) else load() }
    }

    /** Shows the change at once; if the server refuses, the old state comes back. */
    private fun change(apply: (MediaItem) -> MediaItem, call: suspend (LibraryRepository) -> Boolean) {
        val library = library ?: return
        val before = state.value.item ?: return
        mutableState.update { it.copy(item = apply(before), details = it.details?.copy(item = apply(it.details.item))) }
        viewModelScope.launch {
            if (guard { call(library) } != true) mutableState.update { it.copy(item = before, details = it.details?.copy(item = before)) }
        }
    }

    /** An expired proxy session is handled by the app (it asks to sign in once more). */
    private suspend fun <T> guard(block: suspend () -> T?): T? = try {
        block()
    } catch (_: ProxyExpiredException) {
        null
    }

    private companion object {
        const val TICKS_PER_MS = 10_000L
        const val CHOICE = "choice"
        const val VERSION = "version"
        const val AUDIO = "audio"
        const val SUBTITLE = "subtitle"
        const val SEASON = "season"
    }
}
