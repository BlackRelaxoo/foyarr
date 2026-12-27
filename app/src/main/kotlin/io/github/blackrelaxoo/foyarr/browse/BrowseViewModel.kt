package io.github.blackrelaxoo.foyarr.browse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import io.github.blackrelaxoo.foyarr.core.data.library.BrowseQuery
import io.github.blackrelaxoo.foyarr.core.data.library.BrowseSort
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import kotlinx.coroutines.launch

/**
 * The complete grid ("Films A to Z"): every sort order of the official app, filters for genre,
 * decade, unseen, favourites, 4K and HDR, and a quick jump to a letter. The choice is kept per
 * profile through [save]; the place in the grid is kept while the app runs, and through [saved] also
 * when Android closes it in the background.
 */
@OptIn(SavedStateHandleSaveableApi::class)
class BrowseViewModel(
    private val library: LibraryRepository?,
    initial: BrowseQuery,
    private val saved: SavedStateHandle = SavedStateHandle(),
    private val save: (BrowseQuery) -> Unit,
) : ViewModel() {
    var query by mutableStateOf(BrowseQuery.decode(saved[QUERY]) ?: initial)
        private set
    var items by mutableStateOf(pager(query))
        private set
    var genres by mutableStateOf<List<String>>(emptyList())
        private set

    /** The focused tile, so Back from details lands on it again. */
    var focused by saved.saveable { mutableIntStateOf(0) }

    /** Set by the letter jump; the screen scrolls there and clears it. */
    var jump by mutableStateOf<Int?>(null)

    fun start() {
        items.start()
        if (genres.isEmpty() && library != null) {
            viewModelScope.launch { genres = guard { library.genres(query.films, query.libraryId) }.orEmpty() }
        }
    }

    fun change(next: BrowseQuery) {
        if (next == query) return
        query = next
        saved[QUERY] = next.encode()
        save(next)
        items = pager(next)
        focused = 0
        jump = 0
        items.start()
    }

    fun sort(sort: BrowseSort) = change(query.copy(sort = sort, descending = sort.descendingByDefault))
    fun reverse() = change(query.copy(descending = !query.descending))
    fun clearFilters() = change(query.copy(genre = null, decade = null, unseen = false, favourites = false, uhd = false, hdr = false))

    /** Moves to the first title starting with [letter] ('#' for digits and signs). */
    fun jumpTo(letter: Char) {
        val library = library ?: return
        viewModelScope.launch {
            val index = guard { library.letterIndex(query, letter) } ?: return@launch
            val last = (items.total ?: 0) - 1
            if (last < 0) return@launch
            focused = index.coerceIn(0, last)
            jump = focused
        }
    }

    fun setPlayed(item: MediaItem, played: Boolean) = act(item.copy(played = played, positionTicks = if (played) 0 else item.positionTicks), item) { it.setPlayed(item.id, played) }
    fun setFavorite(item: MediaItem, favorite: Boolean) = act(item.copy(favorite = favorite), item) { it.setFavorite(item.id, favorite) }

    fun setLikes(item: MediaItem, likes: Boolean?) = act(item.copy(likes = likes), item) { it.setLikes(item.id, likes) }

    private fun act(changed: MediaItem, before: MediaItem, call: suspend (LibraryRepository) -> Boolean) {
        val library = library ?: return
        items.update(changed)
        viewModelScope.launch { if (guard { call(library) } != true) items.update(before) }
    }

    private fun pager(query: BrowseQuery) = PagedItems(viewModelScope) { start, limit -> library?.browse(query, start, limit) }

    private suspend fun <T> guard(block: suspend () -> T?): T? = try {
        block()
    } catch (_: ProxyExpiredException) {
        null
    }

    private companion object {
        const val QUERY = "query"
    }
}

/** Newest, best rated and longest come first; names and parental ratings from A. */
val BrowseSort.descendingByDefault: Boolean
    get() = when (this) {
        BrowseSort.NAME, BrowseSort.PARENTAL_RATING, BrowseSort.RANDOM -> false
        else -> true
    }
