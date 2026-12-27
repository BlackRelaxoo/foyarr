package io.github.blackrelaxoo.foyarr.core.designsystem

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember

/**
 * The scroll position of a page that shows its title before the rest is loaded. When Android closed
 * the app in the background the page loads anew, and a list that holds only the title for a moment
 * forgets how far down it was; then the item the focus belongs to is not on the screen either. This
 * goes there again as soon as the page is [complete]. Has to come before [InitialFocus].
 */
@Composable
fun rememberReturningListState(complete: Boolean, memory: FocusMemory? = LocalFocusMemory.current): LazyListState {
    val state = rememberLazyListState()
    KeptPlace(complete, memory, remember { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }, state::scrollToItem)
    return state
}

/** [rememberReturningListState] for a grid. */
@Composable
fun rememberReturningGridState(complete: Boolean, memory: FocusMemory? = LocalFocusMemory.current): LazyGridState {
    val state = rememberLazyGridState()
    KeptPlace(complete, memory, remember { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }, state::scrollToItem)
    return state
}

@Composable
private fun KeptPlace(complete: Boolean, memory: FocusMemory?, place: Pair<Int, Int>, scrollTo: suspend (Int, Int) -> Unit) {
    val lost = remember { !complete && place != 0 to 0 }
    LaunchedEffect(complete) {
        // Only while the focus still waits for its item: after that the person is somewhere else.
        if (complete && lost && memory?.returning == true) scrollTo(place.first, place.second)
    }
}
