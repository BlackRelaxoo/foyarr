package io.github.blackrelaxoo.foyarr.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What a simple page shows: nothing yet, the value, or that loading failed. */
data class Loaded<T>(val value: T? = null, val failed: Boolean = false) {
    val loading: Boolean get() = value == null && !failed
}

/**
 * Loads one value for a page and keeps it, so going back shows it at once. [refresh] loads again
 * in the background; the old value stays until the new one arrives.
 */
class LoadViewModel<T>(private val loader: (suspend () -> T?)?) : ViewModel() {
    private val mutableState = MutableStateFlow(Loaded<T>())
    val state: StateFlow<Loaded<T>> = mutableState.asStateFlow()
    private var job: Job? = null

    fun refresh() {
        val loader = loader ?: return run { mutableState.value = Loaded(failed = true) }
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            val value = try {
                loader()
            } catch (_: ProxyExpiredException) {
                null // The app asks to sign in once more.
            }
            mutableState.value = when {
                value != null -> Loaded(value)
                else -> mutableState.value.copy(failed = mutableState.value.value == null)
            }
        }
    }

    /** Changes the shown value at once (a title removed from My list). */
    fun patch(change: (T) -> T) {
        mutableState.value.value?.let { mutableState.value = Loaded(change(it)) }
    }
}
