package io.github.blackrelaxoo.foyarr.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.saveable
import io.github.blackrelaxoo.foyarr.core.data.home.HomeFeed
import io.github.blackrelaxoo.foyarr.core.data.home.HomeState
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Where the focus is on the home screen. Every row remembers its column and how far it is
 * scrolled, by row, so coming back (from details or the player) finds everything as it was.
 */
class HomeNavigation {
    var row by mutableIntStateOf(0)

    /** The buttons at the top of the page ("All genres", "Films A to Z", "Surprise me"). */
    var inButtons by mutableStateOf(false)
    var buttonIndex by mutableIntStateOf(0)
    val columns = mutableStateMapOf<String, Int>()
    val firsts = mutableStateMapOf<String, Int>()

    fun column(key: String) = columns[key] ?: 0
    fun first(key: String) = firsts[key] ?: 0

    /** Puts the focus on [itemId] if a row has it (after playback: the title that just played). */
    fun focus(rows: List<io.github.blackrelaxoo.foyarr.core.data.home.HomeRow>, itemId: String, visibleSlots: (RowSpec) -> Int) {
        val index = rows.indexOfFirst { row -> row.items.any { it.id == itemId } }.takeIf { it >= 0 } ?: return
        val row = rows[index]
        val column = row.items.indexOfFirst { it.id == itemId }
        this.row = index
        inButtons = false
        columns[row.spec.key] = column
        val first = first(row.spec.key)
        val slots = visibleSlots(row.spec)
        firsts[row.spec.key] = when {
            column < first -> column
            column > first + slots - 1 -> column - slots + 1
            else -> first
        }
    }

    internal companion object {
        /** For when Android closes the app in the background. */
        val Saver = Saver<HomeNavigation, Any>(
            save = { arrayListOf(it.row, it.inButtons, it.buttonIndex, HashMap(it.columns.toMap()), HashMap(it.firsts.toMap())) },
            restore = { saved ->
                val (row, inButtons, buttonIndex, columns, firsts) = saved as List<*>
                fun Any?.places() = (this as Map<*, *>).entries.associate { (key, value) -> key as String to value as Int }
                HomeNavigation().also {
                    it.row = row as Int
                    it.inButtons = inButtons as Boolean
                    it.buttonIndex = buttonIndex as Int
                    it.columns += columns.places()
                    it.firsts += firsts.places()
                }
            },
        )

        fun kept(saved: SavedStateHandle): HomeNavigation = saved.saveable(key = "navigation", saver = Saver) { HomeNavigation() }
    }
}

/** One profile's home screen: the rows from [feed] and the actions of the long-OK menu. */
class HomeViewModel(
    createFeed: (kotlinx.coroutines.CoroutineScope) -> HomeFeed?,
    private val library: LibraryRepository?,
    saved: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    private val feed: HomeFeed? = createFeed(viewModelScope)
    val state: StateFlow<HomeState> = feed?.state ?: MutableStateFlow(HomeState(emptyList(), placeholder = false))
    val proxyExpired: StateFlow<Boolean> = feed?.proxyExpired ?: MutableStateFlow(false)
    val navigation = HomeNavigation.kept(saved)

    /** The home screen is shown (again). */
    fun visit() = feed?.start()

    fun focusRow(index: Int) = feed?.focusRow(index)

    /** "Try again" after nothing could be loaded. */
    fun retry() = feed?.retry()

    /** Only the row "Your requests" again (S1). */
    fun refreshRequests() = feed?.refreshRequests()

    fun setPlayed(item: MediaItem, played: Boolean) = act(item.copy(played = played, positionTicks = if (played) 0 else item.positionTicks)) {
        it.setPlayed(item.id, played)
    }

    fun setFavorite(item: MediaItem, favorite: Boolean) = act(item.copy(favorite = favorite)) { it.setFavorite(item.id, favorite) }

    /** Thumbs down also takes the title out of the curated rows at once (not out of Continue). */
    fun setLikes(item: MediaItem, likes: Boolean?) {
        act(item.copy(likes = likes)) { it.setLikes(item.id, likes) }
        if (likes == false) feed?.dislike(item.id)
    }

    /** Surprise me: a title of [scope] that fits into [minutes] (0: any length). */
    suspend fun surprise(minutes: Int, scope: PageScope): MediaItem? = try {
        library?.surprise(minutes.takeIf { it > 0 }, scope)
    } catch (_: ProxyExpiredException) {
        null
    }

    fun removeFromContinue(spec: RowSpec, item: MediaItem) {
        feed?.remove(spec, item.id)
        viewModelScope.launch { runCatching { library?.hideFromResume(item.id) } }
    }

    /** Shows the change at once; if the server refuses, the old state comes back. */
    private fun act(changed: MediaItem, call: suspend (LibraryRepository) -> Boolean) {
        val library = library ?: return
        val before = state.value.rows.flatMap { it.items }.firstOrNull { it.id == changed.id } ?: return
        feed?.update(changed)
        viewModelScope.launch {
            val ok = try {
                call(library)
            } catch (_: ProxyExpiredException) {
                false
            }
            if (!ok) feed?.update(before)
        }
    }
}
