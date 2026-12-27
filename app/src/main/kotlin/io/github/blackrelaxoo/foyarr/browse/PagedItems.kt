package io.github.blackrelaxoo.foyarr.browse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.blackrelaxoo.foyarr.core.data.library.BrowsePage
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A grid of any length, loaded in pages of [PAGE] around what is on screen. The total comes with
 * the first page, so the grid has its full height (and the letter jump its target) at once.
 */
class PagedItems(private val scope: CoroutineScope, private val load: suspend (start: Int, limit: Int) -> BrowsePage?) {
    var total by mutableStateOf<Int?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    private val pages = mutableStateMapOf<Int, List<MediaItem>>()
    private val loading = mutableMapOf<Int, Job>()

    /** The item at [index], or null while its page loads (which this starts). */
    operator fun get(index: Int): MediaItem? {
        val page = index / PAGE
        val items = pages[page]
        if (items == null) request(page)
        return items?.getOrNull(index - page * PAGE)
    }

    fun start() {
        if (total == null) request(0)
    }

    /** Changes one item where it is shown (watched, on My list). */
    fun update(item: MediaItem) {
        pages.entries.firstOrNull { (_, items) -> items.any { it.id == item.id } }?.let { (page, items) ->
            pages[page] = items.map { if (it.id == item.id) item else it }
        }
    }

    private fun request(page: Int) {
        if (loading[page]?.isActive == true) return
        loading[page] = scope.launch {
            val result = try {
                load(page * PAGE, PAGE)
            } catch (_: ProxyExpiredException) {
                null // The app asks to sign in once more.
            }
            if (result == null) {
                if (total == null) failed = true
                return@launch
            }
            failed = false
            total = result.total
            pages[page] = result.items
        }
    }

    companion object {
        const val PAGE = 100
    }
}
