package io.github.blackrelaxoo.foyarr.home

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.OnServerBack
import io.github.blackrelaxoo.foyarr.common.StartScreen
import io.github.blackrelaxoo.foyarr.core.data.home.Category
import io.github.blackrelaxoo.foyarr.core.data.home.HomeFeed
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrAbility
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.rail.LocalRail
import io.github.blackrelaxoo.foyarr.requests.KeepRequestsFresh
import io.github.blackrelaxoo.foyarr.requests.homeRequests
import io.github.blackrelaxoo.foyarr.requests.newsText
import io.github.blackrelaxoo.foyarr.requests.playFromLibrary
import io.github.blackrelaxoo.foyarr.requests.rememberSeerr
import io.github.blackrelaxoo.foyarr.update.UpdateNotice
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the tiles of the curated pages lead to. */
class HomeNavigationTargets(
    val play: (MediaItem, Boolean) -> Unit,
    val details: (MediaItem) -> Unit,
)

@Composable
fun HomeRoute(container: AppContainer, app: AppViewModel, profile: Profile, focusId: String?, targets: HomeNavigationTargets) {
    val model: HomeViewModel = viewModel(
        key = "home-${profile.id}",
        factory = viewModelFactory {
            initializer {
                val library = container.library(profile)
                HomeViewModel(
                    createFeed = { scope ->
                        library?.let { HomeFeed(it, container.homeCache, profile.id, scope, kept = { container.pendingPositions.all(profile.id) }, household = { container.household.of(profile, it) }, trends = { container.trends(profile, it, Category.ALL) }, sections = { container.settings.profile(profile.id).value.homeSections }, requests = container.homeRequests(profile)) }
                    },
                    library = library,
                    saved = createSavedStateHandle(),
                )
            }
        },
    )
    val state by model.state.collectAsStateWithLifecycle()
    val device by container.settings.device.collectAsStateWithLifecycle()
    val lowPower by container.speed.switchedToLowPower.collectAsStateWithLifecycle()
    val update by container.updates.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { container.updates.checkDaily() }
    var surprise by remember { mutableStateOf(false) }
    // The first Back asks, the second closes the app (owner, 2026-12-25).
    var leaving by remember { mutableStateOf(false) }
    val settings by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    val images = remember(profile.id) { container.images() }
    // Only once: when Back leads here from a title opened since, the focus is where it was then.
    var focusedOnce by rememberSaveable(focusId) { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // After playback, wait (briefly) for the stop report so the rows show the new position.
        withTimeoutOrNull(5_000) { app.lastPlayback?.join() }
        container.syncPositions(profile)
        val before = container.hasLiveTv(profile)
        model.visit()
        // Live TV found for the first time: its row comes at once.
        container.checkSections(profile)
        if (container.hasLiveTv(profile) != before) model.visit()
    }
    OnServerBack(container.serverBack) { model.visit() }
    // Requests through Seerr (S1): their row comes as soon as there is a way to it, and what arrived waits as a button (S3).
    val seerr = rememberSeerr(container, profile)
    val knownWay = remember { arrayOf(seerr) }
    LaunchedEffect(seerr) {
        if (knownWay[0] !== seerr) model.refreshRequests()
        knownWay[0] = seerr
    }
    KeepRequestsFresh(state.rows, model.navigation) { model.refreshRequests() }
    val memories by container.seerrStore.profiles.collectAsStateWithLifecycle()
    val news = memories[profile.id]?.news.orEmpty().lastOrNull().takeIf { seerr != null }
    LaunchedEffect(news?.key) { if (news != null) model.refreshRequests() }
    val pageScope = rememberCoroutineScope()

    // The notice about a newer version comes once the remote rests, never under a press meant for something else.
    val rail = LocalRail.current
    val keys = remember { intArrayOf(0) }
    var asking by remember { mutableStateOf(false) }
    val overlay = rememberUpdatedState(surprise || lowPower || leaving)
    LaunchedEffect(update.notice, settings.kids) {
        asking = false
        if (!update.notice || settings.kids) return@LaunchedEffect
        do {
            val before = keys[0]
            delay(QUIET_MS)
        } while (keys[0] != before || app.starting || rail.open || rail.blocked || overlay.value)
        asking = true
    }
    val layout = HomeLayout.current
    // Whoever moves on does not want to leave any more.
    BoxWithConstraints(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) {
                keys[0]++
                if (event.key != Key.Back) leaving = false
            }
            false
        },
    ) {
        val width = maxWidth
        LaunchedEffect(focusId) {
            if (focusId == null || focusedOnce) return@LaunchedEffect
            // After playback the title that just played keeps the focus, wherever it is now.
            val rows = withTimeoutOrNull(5_000) { model.state.first { !it.placeholder && it.rows.any { row -> row.items.any { item -> item.id == focusId } } } }?.rows
            if (rows != null) model.navigation.focus(rows, focusId) { layout.slots(it, width) }
            focusedOnce = true
        }
        HomeScreen(
            state = state,
            navigation = model.navigation,
            imageLoader = container.imageLoader,
            image = { ref, w, h -> images?.url(ref, w, h) },
            reduceMotion = device.reduceMotion,
            lowPowerNote = lowPower,
            onLowPower = container.speed::answered,
            trailer = silentTrailer(container, profile),
            overlayOpen = surprise || asking,
            starting = { app.starting },
            title = stringResource(R.string.nav_home),
            pageButtons = listOfNotNull(
                PageButton(stringResource(R.string.surprise_me), "button-surprise") { surprise = true },
                PageButton(stringResource(R.string.discover), "button-discover") { app.open(Destination.Discover(profile.id)) }.takeIf { SeerrAbility.DISCOVER in seerr?.can.orEmpty() },
                news?.let { title ->
                    val itemId = title.itemId
                    val plays = itemId != null && title.kind == SeerrKind.FILM && !title.declined
                    PageButton(if (plays) stringResource(R.string.request_arrived_play, title.name) else newsText(title), "button-arrived") {
                        container.seerrStore.seen(profile.id, title)
                        when {
                            plays -> pageScope.launch { app.playFromLibrary(container, profile, itemId) }
                            itemId != null && !title.declined -> app.open(Destination.Details(profile.id, itemId))
                            else -> app.open(Destination.Outside(profile.id, title.kind, title.id))
                        }
                    }
                },
            ),
            actions = HomeActions(
                play = targets.play,
                details = targets.details,
                exit = {
                    if (leaving) app.leaveApp()
                    leaving = !leaving
                },
                setPlayed = model::setPlayed,
                setFavorite = model::setFavorite,
                setLikes = model::setLikes,
                removeFromContinue = model::removeFromContinue,
                focusRow = { model.focusRow(it) },
                retry = { model.retry() },
                shown = container.speed::homeShown,
                frames = container.speed::frames,
            ),
        )
        LeaveNotice(leaving, onGone = { leaving = false })
        update.available?.takeIf { asking }?.let { newer ->
            UpdateNotice(
                newer,
                onNow = {
                    container.updates.install()
                    app.open(Destination.Update(profile.id))
                },
                onLater = container.updates::later,
            )
        }
    }

    StartScreenUntilRows(app, state.placeholder)
    if (surprise) {
        SurpriseMenu(
            ask = settings.surpriseAsks,
            lastMinutes = settings.surpriseMinutes,
            find = { model.surprise(it, PageScope.HOME) },
            onFound = { item, minutes ->
                container.settings.updateProfile(profile.id) { it.copy(surpriseMinutes = minutes) }
                targets.details(item)
            },
            onDismiss = { surprise = false },
        )
    }
}

/** How long nobody has pressed a key before a notice opens. */
private const val QUIET_MS = 1_000L

/** By itself, so that the end of the start does not compose the page a second time. */
@Composable
private fun StartScreenUntilRows(app: AppViewModel, placeholder: Boolean) {
    val waiting = app.starting && placeholder
    LaunchedEffect(waiting) { if (!waiting) app.started() }
    if (waiting) StartScreen()
}
