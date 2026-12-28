package io.github.blackrelaxoo.foyarr.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.LoadViewModel
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.common.OnServerBack
import io.github.blackrelaxoo.foyarr.common.genreName
import io.github.blackrelaxoo.foyarr.core.data.home.Category
import io.github.blackrelaxoo.foyarr.core.data.home.HomeFeed
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.rail.RailEntry
import kotlinx.coroutines.withTimeoutOrNull

/** Where a rail entry leads, from every screen. Back from there leads home. */
fun AppViewModel.rail(profileId: String, entry: RailEntry) {
    val current = destination.value
    when (entry) {
        RailEntry.HOME -> if (current !is Destination.Home) section(profileId, Destination.Home(profileId))
        RailEntry.FILMS -> sectionPage(profileId, Destination.Page(profileId, PageScope.FILMS))
        RailEntry.SERIES -> sectionPage(profileId, Destination.Page(profileId, PageScope.SERIES))
        RailEntry.LIVE_TV -> sectionPage(profileId, Destination.LiveTv(profileId))
        RailEntry.MUSIC -> sectionPage(profileId, Destination.Music(profileId))
        RailEntry.PHOTOS -> sectionPage(profileId, Destination.Photos(profileId))
        RailEntry.MY_LIST -> sectionPage(profileId, Destination.MyList(profileId))
        RailEntry.MY_MEDIA -> sectionPage(profileId, Destination.MyMedia(profileId))
        RailEntry.SEARCH -> if (current !is Destination.Search) section(profileId, Destination.Search(profileId))
        RailEntry.SETTINGS -> if (current !is Destination.Settings) go(Destination.Settings(profileId, current))
        RailEntry.UPDATE -> if (current !is Destination.Update) open(Destination.Update(profileId))
        RailEntry.TOGETHER -> togetherMenu = true
        RailEntry.PROFILE -> backToProfiles(profileId)
    }
}

/** The page is on screen already: it stays (and goes to its top); otherwise a new history starts. */
private fun AppViewModel.sectionPage(profileId: String, page: Destination) {
    if (destination.value != page) section(profileId, page)
}

/** The rail entry a screen belongs to; null where that depends on how it was opened (details, people). */
fun Destination.railEntry(): RailEntry? = when (this) {
    is Destination.Home -> RailEntry.HOME
    is Destination.Page -> if (scope.category == Category.SERIES) RailEntry.SERIES else RailEntry.FILMS
    is Destination.Genres -> if (films) RailEntry.FILMS else RailEntry.SERIES
    is Destination.Browse -> if (films) RailEntry.FILMS else RailEntry.SERIES
    is Destination.ComingSoon -> RailEntry.SERIES
    is Destination.LiveTv, is Destination.Guide, is Destination.Recordings -> RailEntry.LIVE_TV
    is Destination.Music, is Destination.MusicLists, is Destination.MusicItem, is Destination.NowPlaying -> RailEntry.MUSIC
    is Destination.Photos -> RailEntry.PHOTOS
    is Destination.MyList -> RailEntry.MY_LIST
    is Destination.MyMedia -> RailEntry.MY_MEDIA
    is Destination.Search -> RailEntry.SEARCH
    is Destination.Discover -> RailEntry.HOME
    is Destination.Settings -> RailEntry.SETTINGS
    is Destination.Update -> RailEntry.UPDATE
    else -> null
}

/** Collection types of the libraries a page covers. */
internal fun Category.libraryTypes(): Set<String> = when (this) {
    Category.FILMS -> setOf("movies")
    Category.SERIES -> setOf("tvshows")
    Category.ALL -> setOf("movies", "tvshows")
}

/**
 * Films, Series and every genre page: curated rows on the home screen's scene (designs 12 and 13),
 * with "All genres", "A to Z" and, with several libraries, the library choice at the top.
 */
@Composable
fun PageRoute(container: AppContainer, app: AppViewModel, profile: Profile, scope: PageScope, targets: HomeNavigationTargets) {
    val films = scope.category != Category.SERIES
    val model: HomeViewModel = viewModel(
        key = "page-${scope.key}-${profile.id}",
        factory = viewModelFactory {
            initializer {
                val library = container.library(profile)
                HomeViewModel(
                    createFeed = { coroutines ->
                        library?.let { HomeFeed(it, container.homeCache, profile.id, coroutines, kept = { container.pendingPositions.all(profile.id) }, household = { container.household.of(profile, it) }, page = scope, trends = { container.trends(profile, it, scope.category) }) }
                    },
                    library = library,
                    saved = createSavedStateHandle(),
                )
            }
        },
    )
    val libraries: LoadViewModel<List<MediaItem>> = viewModel(
        key = "libraries-${profile.id}",
        factory = viewModelFactory { initializer { LoadViewModel(container.library(profile)?.let { library -> { library.libraries() } }) } },
    )
    val state by model.state.collectAsStateWithLifecycle()
    val shelves by libraries.state.collectAsStateWithLifecycle()
    val device by container.settings.device.collectAsStateWithLifecycle()
    // Episodes that air soon (N11); the button only shows when Jellyfin knows some.
    val coming = comingSoonModel(container, profile)
    val upcoming by coming.state.collectAsStateWithLifecycle()
    var picker by remember { mutableStateOf(false) }
    var surprise by remember { mutableStateOf(false) }
    val settings by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    val images = remember(profile.id) { container.images() }

    LaunchedEffect(Unit) {
        withTimeoutOrNull(5_000) { app.lastPlayback?.join() }
        libraries.refresh()
        if (!films) coming.refresh()
        model.visit()
    }
    OnServerBack(container.serverBack) {
        libraries.refresh()
        model.visit()
    }

    val ownLibraries = shelves.value.orEmpty().filter { it.collectionType in scope.category.libraryTypes() }
    val chosenLibrary = ownLibraries.firstOrNull { it.id == scope.libraryId }
    val buttons = buildList {
        val genre = scope.genre
        if (genre == null) {
            add(PageButton(stringResource(R.string.page_all_genres), "button-genres") { app.open(Destination.Genres(profile.id, films, scope.libraryId)) })
        } else {
            add(PageButton(stringResource(R.string.page_genre, genreName(genre)), "button-genres") { app.open(Destination.Genres(profile.id, films, scope.libraryId)) })
        }
        add(PageButton(stringResource(if (films) R.string.page_films_az else R.string.page_series_az), "button-az") { app.open(Destination.Browse(profile.id, films, scope.libraryId, scope.genre)) })
        add(PageButton(stringResource(R.string.surprise_me), "button-surprise") { surprise = true })
        if (upcoming.value.orEmpty().isNotEmpty() && genre == null) {
            add(PageButton(stringResource(R.string.coming_soon), "button-coming-soon") { app.open(Destination.ComingSoon(profile.id)) })
        }
        if (ownLibraries.size > 1) {
            add(PageButton(chosenLibrary?.name ?: stringResource(R.string.page_all_libraries), "button-library") { picker = true })
        }
    }

    HomeScreen(
        state = state,
        navigation = model.navigation,
        imageLoader = container.imageLoader,
        image = { ref, w, h -> images?.url(ref, w, h) },
        reduceMotion = device.reduceMotion,
        overlayOpen = picker || surprise,
        trailer = silentTrailer(container, profile),
        scope = scope,
        pageButtons = buttons,
        emptyText = stringResource(R.string.page_empty),
        title = scope.genre?.let { stringResource(R.string.page_genre, genreName(it)) } ?: stringResource(if (films) R.string.nav_films else R.string.nav_series),
        actions = HomeActions(
            play = targets.play,
            details = targets.details,
            exit = { app.back(profile.id) },
            setPlayed = model::setPlayed,
            setFavorite = model::setFavorite,
            setLikes = model::setLikes,
            removeFromContinue = model::removeFromContinue,
            focusRow = { model.focusRow(it) },
            retry = { model.retry() },
        ),
    )

    if (surprise) {
        SurpriseMenu(
            ask = settings.surpriseAsks,
            lastMinutes = settings.surpriseMinutes,
            find = { model.surprise(it, scope) },
            onFound = { item, minutes ->
                container.settings.updateProfile(profile.id) { it.copy(surpriseMinutes = minutes) }
                targets.details(item)
            },
            onDismiss = { surprise = false },
        )
    }
    if (picker) {
        ItemMenu(
            title = stringResource(R.string.page_choose_library),
            actions = listOf(
                MenuAction(stringResource(R.string.page_all_libraries), "library-all", selected = scope.libraryId == null) {
                    app.go(Destination.Page(profile.id, scope.copy(libraryId = null)))
                },
            ) + ownLibraries.map { shelf ->
                MenuAction(shelf.name, "library-${shelf.id}", selected = shelf.id == scope.libraryId) {
                    app.go(Destination.Page(profile.id, scope.copy(libraryId = shelf.id)))
                }
            },
            onDismiss = { picker = false },
        )
    }
}
