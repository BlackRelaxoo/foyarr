package io.github.blackrelaxoo.foyarr.requests

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.home.DiscoverFeed
import io.github.blackrelaxoo.foyarr.core.data.home.HomeState
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.remote.RemoteCommand
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrProblem
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrSource
import io.github.blackrelaxoo.foyarr.home.HomeActions
import io.github.blackrelaxoo.foyarr.home.HomeNavigation
import io.github.blackrelaxoo.foyarr.home.HomeNavigationTargets
import io.github.blackrelaxoo.foyarr.home.HomeScreen
import io.github.blackrelaxoo.foyarr.home.PageButton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The page "Discover" of one profile: rows from Seerr, and "Request" in the menu of a film. */
class DiscoverViewModel(private val source: SeerrSource?, requests: suspend () -> List<MediaItem>?, saved: SavedStateHandle = SavedStateHandle()) : ViewModel() {
    private val feed = source?.let { DiscoverFeed(it, viewModelScope, requests) }
    val state: StateFlow<HomeState> = feed?.state ?: MutableStateFlow(HomeState(emptyList(), placeholder = false, failed = true))
    val problem: StateFlow<SeerrProblem?> = feed?.problem ?: MutableStateFlow(SeerrProblem.NOT_SET_UP)
    val navigation = HomeNavigation.kept(saved)
    private val mutableOutcome = MutableStateFlow<RequestOutcome?>(null)

    /** What came of a request from the menu, until it was said. */
    val outcome: StateFlow<RequestOutcome?> = mutableOutcome.asStateFlow()

    fun visit() = feed?.start()
    fun retry() = feed?.retry()
    fun refreshRequests() = feed?.refreshRequests()
    fun focus(row: Int, column: Int) = feed?.focus(row, column)

    fun request(item: MediaItem) {
        val outside = item.outside ?: return
        val source = source ?: return
        viewModelScope.launch {
            val outcome = source.ask(outside.kind, outside.id)
            mutableOutcome.value = outcome
            if (outcome.asked) refreshRequests()
        }
    }

    fun said() {
        mutableOutcome.value = null
    }
}

/** "Discover" (S5): what is coming, what the world watches and what each streaming service shows, as far as it is not here yet. */
@Composable
fun DiscoverRoute(container: AppContainer, app: AppViewModel, profile: Profile, targets: HomeNavigationTargets) {
    val source = rememberSeerr(container, profile)
    val model: DiscoverViewModel = viewModel(
        key = "discover-${profile.id}-${source?.hashCode()}",
        factory = viewModelFactory { initializer { DiscoverViewModel(source, { container.requestsRow(profile) }, createSavedStateHandle()) } },
    )
    val state by model.state.collectAsStateWithLifecycle()
    val problem by model.problem.collectAsStateWithLifecycle()
    val outcome by model.outcome.collectAsStateWithLifecycle()
    val device by container.settings.device.collectAsStateWithLifecycle()
    val images = remember(profile.id) { container.images() }
    LaunchedEffect(model) { model.visit() }
    KeepRequestsFresh(state.rows, model.navigation) { model.refreshRequests() }
    val rows by rememberUpdatedState(state.rows)
    LaunchedEffect(model) {
        snapshotFlow { model.navigation.row to model.navigation.column(rows.getOrNull(model.navigation.row)?.spec?.key.orEmpty()) }
            .collect { (row, column) -> model.focus(row, column) }
    }
    outcome?.let { result ->
        val text = outcomeText(result)
        LaunchedEffect(result) {
            container.remote.notices.show(RemoteCommand.Message(null, text, null))
            model.said()
        }
    }
    HomeScreen(
        state = state,
        navigation = model.navigation,
        imageLoader = container.imageLoader,
        image = { ref, w, h -> images?.url(ref, w, h) },
        reduceMotion = device.reduceMotion,
        tag = "discover",
        pageButtons = listOf(PageButton(stringResource(R.string.discover_search), "button-search") { app.open(Destination.Search(profile.id)) }),
        emptyText = stringResource(R.string.discover_empty),
        failedText = problem?.let { problemText(it, SeerrKind.FILM) },
        title = stringResource(R.string.discover),
        actions = HomeActions(
            play = targets.play,
            details = targets.details,
            exit = { app.back(profile.id) },
            retry = { model.retry() },
            request = model::request,
        ),
    )
}
