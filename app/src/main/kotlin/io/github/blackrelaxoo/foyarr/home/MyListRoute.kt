package io.github.blackrelaxoo.foyarr.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.createSavedStateHandle
import androidx.compose.runtime.Composable
import io.github.blackrelaxoo.foyarr.common.OnServerBack
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.home.HomeRow
import io.github.blackrelaxoo.foyarr.core.data.home.HomeState
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** My list: the profile's Jellyfin favourites, a row for each kind of title. */
class MyListViewModel(private val library: LibraryRepository?, saved: SavedStateHandle = SavedStateHandle()) : ViewModel() {
    private val mutableState = MutableStateFlow(HomeState(emptyList(), placeholder = library != null))
    val state: StateFlow<HomeState> = mutableState.asStateFlow()
    val navigation = HomeNavigation.kept(saved)

    fun refresh() {
        val library = library ?: return
        viewModelScope.launch {
            val items = guard { library.favorites() } ?: return@launch mutableState.update { it.copy(placeholder = false) }
            mutableState.value = HomeState(rows(items), placeholder = false, version = state.value.version + 1)
        }
    }

    /** Removed from the list: gone from the row at once, back if the server refuses. */
    fun setFavorite(item: MediaItem, favorite: Boolean) = act(item, { rows -> if (favorite) rows else rows.without(item.id) }) { it.setFavorite(item.id, favorite) }

    fun setLikes(item: MediaItem, likes: Boolean?) = act(item, { rows ->
        rows.map { row -> row.copy(items = row.items.map { if (it.id == item.id) it.copy(likes = likes) else it }) }
    }) { it.setLikes(item.id, likes) }

    fun setPlayed(item: MediaItem, played: Boolean) = act(item, { rows ->
        rows.map { row -> row.copy(items = row.items.map { if (it.id == item.id) it.copy(played = played, positionTicks = if (played) 0 else it.positionTicks) else it }) }
    }) { it.setPlayed(item.id, played) }

    private fun act(item: MediaItem, change: (List<HomeRow>) -> List<HomeRow>, call: suspend (LibraryRepository) -> Boolean) {
        val library = library ?: return
        val before = state.value
        mutableState.value = before.copy(rows = change(before.rows).filter { it.items.isNotEmpty() }, version = before.version + 1)
        viewModelScope.launch { if (guard { call(library) } != true) mutableState.value = before }
    }

    private fun List<HomeRow>.without(id: String) = map { row -> row.copy(items = row.items.filter { it.id != id }) }

    private suspend fun <T> guard(block: suspend () -> T?): T? = try {
        block()
    } catch (_: ProxyExpiredException) {
        null
    }

    companion object {
        private val ORDER = listOf(ItemKind.MOVIE, ItemKind.SERIES, ItemKind.EPISODE, ItemKind.BOX_SET, ItemKind.VIDEO)

        fun rows(items: List<MediaItem>): List<HomeRow> = ORDER.mapNotNull { kind ->
            items.filter { it.kind == kind }.takeIf { it.isNotEmpty() }?.let { HomeRow(RowSpec.MyList(kind), it) }
        }
    }
}

@Composable
fun MyListRoute(container: AppContainer, app: AppViewModel, profile: Profile, targets: HomeNavigationTargets) {
    val model: MyListViewModel = viewModel(
        key = "my-list-${profile.id}",
        factory = viewModelFactory { initializer { MyListViewModel(container.library(profile), createSavedStateHandle()) } },
    )
    val state by model.state.collectAsStateWithLifecycle()
    val device by container.settings.device.collectAsStateWithLifecycle()
    val images = remember(profile.id) { container.images() }
    LaunchedEffect(Unit) {
        withTimeoutOrNull(5_000) { app.lastPlayback?.join() }
        model.refresh()
    }
    OnServerBack(container.serverBack) { model.refresh() }
    HomeScreen(
        state = state,
        navigation = model.navigation,
        imageLoader = container.imageLoader,
        image = { ref, w, h -> images?.url(ref, w, h) },
        reduceMotion = device.reduceMotion,
        emptyText = stringResource(R.string.my_list_empty),
        title = stringResource(R.string.nav_my_list),
        actions = HomeActions(
            play = targets.play,
            details = targets.details,
            exit = { app.back(profile.id) },
            setPlayed = model::setPlayed,
            setFavorite = model::setFavorite,
            setLikes = model::setLikes,
        ),
    )
}
