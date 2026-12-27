package io.github.blackrelaxoo.foyarr.search

import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrTitle
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrStatus
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrRequest
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrClient
import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import io.github.blackrelaxoo.foyarr.core.data.music.MusicLibrary
import io.github.blackrelaxoo.foyarr.core.data.music.MusicResults
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import androidx.lifecycle.viewModelScope
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.library.SearchResults
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchState(
    val text: String = "",
    /** The results of [searched]; kept while the next search runs, so nothing flickers. */
    val results: SearchResults? = null,
    val searched: String = "",
    /** Songs, albums and artists; empty for a profile without music. */
    val music: MusicResults = MusicResults(),
    val searching: Boolean = false,
    val failed: Boolean = false,
    /** Jellyseerr is set up: titles that are missing can be asked for (IDEAS C5). */
    val canRequest: Boolean = false,
    /** What Jellyseerr found for [searched]; null before it was asked. */
    val requestable: List<SeerrTitle>? = null,
    /** Jellyseerr is being asked, or did not answer. */
    val requestSearching: Boolean = false,
    val requestFailed: Boolean = false,
    /** What came of the last request. */
    val requestAnswer: SeerrRequest? = null,
) {
    /** What is on screen belongs to [text], and nothing more is on its way. */
    val settled: Boolean get() = !searching && !requestSearching && (failed || text.trim().let { it == searched || it.length < SearchViewModel.MIN_LENGTH })
}

/** Results while typing: a short pause after the last letter, then films, series, episodes and people. */
class SearchViewModel(
    private val library: LibraryRepository?,
    private val pauseMs: Long = PAUSE_MS,
    private val seerr: SeerrClient? = null,
    private val onRequested: (SeerrTitle) -> Unit = {},
    private val music: MusicLibrary? = null,
    saved: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    private val mutableState = MutableStateFlow(SearchState(canRequest = seerr != null))
    val state: StateFlow<SearchState> = mutableState.asStateFlow()
    private var job: Job? = null

    init {
        // Closed by Android in the background: the same search again.
        saved.get<Bundle>(TEXT)?.getString(TEXT)?.let(::type)
        saved.setSavedStateProvider(TEXT) { Bundle().apply { putString(TEXT, state.value.text) } }
    }

    fun type(text: String) {
        if (text == state.value.text) return
        mutableState.update { it.copy(text = text) }
        job?.cancel()
        val term = text.trim()
        if (term.length < MIN_LENGTH) {
            mutableState.update { it.copy(results = null, music = MusicResults(), searched = "", searching = false, failed = false, requestable = null, requestSearching = false, requestFailed = false, requestAnswer = null) }
            return
        }
        job = viewModelScope.launch {
            delay(pauseMs)
            search(term)
        }
    }

    /** OK on the keyboard or the phone's Search: at once, without the pause. */
    fun searchNow() {
        val term = state.value.text.trim()
        if (term.length < MIN_LENGTH || term == state.value.searched) return
        job?.cancel()
        job = viewModelScope.launch { search(term) }
    }

    private suspend fun search(term: String) {
        val library = library ?: return
        mutableState.update { it.copy(searching = true) }
        val (results, songs) = coroutineScope {
            val songs = async { quietly { music?.search(term) } ?: MusicResults() }
            quietly { library.search(term) } to songs.await()
        }
        mutableState.update {
            if (results == null) it.copy(searching = false, failed = true) else it.copy(results = results, music = songs, searched = term, searching = false, failed = false, requestable = null, requestSearching = false, requestFailed = false, requestAnswer = null)
        }
        // Nothing in the library: what could be asked for shows without another key press.
        if (results?.isEmpty == true && songs.isEmpty) findRequestable(term)
    }

    /** The app asks to sign in once more by itself. */
    private suspend fun <T> quietly(block: suspend () -> T?): T? = try {
        block()
    } catch (_: ProxyExpiredException) {
        null
    }

    /** "Not here? Request it" under the results. */
    fun showRequestable() {
        val term = state.value.searched
        if (term.isEmpty()) return
        job?.cancel()
        job = viewModelScope.launch { findRequestable(term) }
    }

    private suspend fun findRequestable(term: String) {
        val seerr = seerr ?: return
        mutableState.update { it.copy(requestSearching = true, requestFailed = false) }
        val found = seerr.search(term)
        mutableState.update { it.copy(requestSearching = false, requestable = found, requestFailed = found == null) }
    }

    fun request(title: SeerrTitle) {
        val seerr = seerr ?: return
        viewModelScope.launch {
            val answer = seerr.request(title)
            if (answer == SeerrRequest.SENT || answer == SeerrRequest.ALREADY) onRequested(title)
            mutableState.update { state ->
                val asked = answer == SeerrRequest.SENT || answer == SeerrRequest.ALREADY
                state.copy(requestAnswer = answer, requestable = state.requestable?.map { if (it.key == title.key && asked && it.status == SeerrStatus.NONE) it.copy(status = SeerrStatus.REQUESTED) else it })
            }
        }
    }

    fun answerSeen() = mutableState.update { it.copy(requestAnswer = null) }

    /** Watched or on My list, changed from a result's menu. */
    fun update(item: MediaItem) = mutableState.update { state ->
        val results = state.results ?: return@update state
        fun List<MediaItem>.patch() = map { if (it.id == item.id) item else it }
        state.copy(results = results.copy(films = results.films.patch(), series = results.series.patch(), episodes = results.episodes.patch(), other = results.other.patch()))
    }

    fun setPlayed(item: MediaItem, played: Boolean) = act(item.copy(played = played, positionTicks = if (played) 0 else item.positionTicks), item) { it.setPlayed(item.id, played) }
    fun setFavorite(item: MediaItem, favorite: Boolean) = act(item.copy(favorite = favorite), item) { it.setFavorite(item.id, favorite) }

    fun setLikes(item: MediaItem, likes: Boolean?) = act(item.copy(likes = likes), item) { it.setLikes(item.id, likes) }

    private fun act(changed: MediaItem, before: MediaItem, call: suspend (LibraryRepository) -> Boolean) {
        val library = library ?: return
        update(changed)
        viewModelScope.launch {
            val ok = try {
                call(library)
            } catch (_: ProxyExpiredException) {
                false
            }
            if (!ok) update(before)
        }
    }

    companion object {
        private const val TEXT = "text"
        const val PAUSE_MS = 300L
        const val MIN_LENGTH = 2
    }
}
