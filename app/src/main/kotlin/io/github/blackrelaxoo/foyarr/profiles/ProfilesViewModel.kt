package io.github.blackrelaxoo.foyarr.profiles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.core.data.library.LastWatched
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The profile picker: the profiles and, for those without a PIN, what they watched last. A locked
 * profile's history is never loaded, so nothing of it can show before the PIN.
 */
class ProfilesViewModel(private val container: AppContainer) : ViewModel() {
    val profiles: StateFlow<List<Profile>> = container.profiles.profiles

    private val mutableLastWatched = MutableStateFlow<Map<String, LastWatched?>>(emptyMap())
    val lastWatched: StateFlow<Map<String, LastWatched?>> = mutableLastWatched.asStateFlow()

    init {
        viewModelScope.launch {
            profiles.collect { list -> list.filterNot { it.locked || it.id in mutableLastWatched.value }.forEach(::load) }
        }
    }

    private fun load(profile: Profile) {
        mutableLastWatched.update { it + (profile.id to null) }
        val library = container.library(profile) ?: return
        viewModelScope.launch {
            val last = try {
                library.lastWatched()
            } catch (_: ProxyExpiredException) {
                null // the app shows "Sign in once more" already
            }
            mutableLastWatched.update { it + (profile.id to last) }
        }
    }
}
