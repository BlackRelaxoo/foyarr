package io.github.blackrelaxoo.foyarr.browse

import androidx.lifecycle.createSavedStateHandle
import io.github.blackrelaxoo.foyarr.common.FilmColour
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalFocusOverlays
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.blackrelaxoo.foyarr.core.data.settings.LibraryView
import io.github.blackrelaxoo.foyarr.core.data.settings.GridSize
import io.github.blackrelaxoo.foyarr.core.data.settings.GridImage
import io.github.blackrelaxoo.foyarr.common.pictureHeight
import io.github.blackrelaxoo.foyarr.common.tileWidth
import io.github.blackrelaxoo.foyarr.common.GridTile
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.activity.compose.BackHandler
import io.github.blackrelaxoo.foyarr.common.OnServerBack
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import io.github.blackrelaxoo.foyarr.rail.railRow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.common.PosterTile
import io.github.blackrelaxoo.foyarr.common.Tiles
import io.github.blackrelaxoo.foyarr.common.genreName
import io.github.blackrelaxoo.foyarr.common.itemMenuActions
import io.github.blackrelaxoo.foyarr.core.data.library.BrowseQuery
import io.github.blackrelaxoo.foyarr.core.data.library.BrowseSort
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable
import io.github.blackrelaxoo.foyarr.details.openItem
import io.github.blackrelaxoo.foyarr.details.rememberImages

/** Where the grid's choice is kept in the profile's settings. */
private fun browseKey(films: Boolean) = if (films) "browse-films" else "browse-series"

@Composable
fun BrowseRoute(container: AppContainer, app: AppViewModel, profile: Profile, destination: Destination.Browse) {
    val key = browseKey(destination.films)
    val model: BrowseViewModel = viewModel(
        key = "browse-${profile.id}-${destination.films}-${destination.libraryId}-${destination.genre}",
        factory = viewModelFactory {
            initializer {
                val saved = BrowseQuery.decode(container.settings.profile(profile.id).value.pages[key]) ?: BrowseQuery()
                // A genre page opens the grid with its genre; that genre is not kept for later.
                val initial = saved.copy(films = destination.films, libraryId = destination.libraryId, genre = destination.genre ?: saved.genre)
                BrowseViewModel(container.library(profile), initial, createSavedStateHandle()) { query ->
                    val kept = if (destination.genre != null) query.copy(genre = saved.genre) else query
                    container.settings.updateProfile(profile.id) { it.copy(pages = it.pages + (key to kept.copy(libraryId = null).encode())) }
                }
            }
        },
    )
    LaunchedEffect(Unit) { model.start() }
    OnServerBack(container.serverBack) { model.start() }
    val settings by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    val viewKey = destination.libraryId ?: if (destination.films) "films" else "series"
    BrowseScreen(
        model = model,
        images = rememberImages(container, profile),
        onOpen = { app.openItem(profile.id, it) },
        onPlay = { item, fromStart -> app.play(profile, item, fromStart) },
        view = settings.libraryViews[viewKey] ?: LibraryView(),
        onView = { view -> container.settings.updateProfile(profile.id) { it.copy(libraryViews = it.libraryViews + (viewKey to view)) } },
    )
    BackHandler { app.back(profile.id) }
}

private enum class BrowseMenu { SORT, FILTER, GENRE, DECADE, VIEW }

/** The complete grid with its sort and filter buttons and the letters on the right. */
@Composable
fun BrowseScreen(
    model: BrowseViewModel,
    images: Images,
    onOpen: (MediaItem) -> Unit,
    onPlay: (MediaItem, Boolean) -> Unit,
    view: LibraryView = LibraryView(),
    onView: (LibraryView) -> Unit = {},
) {
    val query = model.query
    val items = model.items
    Loading(items.total == null && !items.failed)
    var menu by remember { mutableStateOf<BrowseMenu?>(null) }
    var itemMenu by remember { mutableStateOf<MediaItem?>(null) }
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = model.focused)
    val focusTile = remember { FocusRequester() }
    val sortButton = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    val overlays = LocalFocusOverlays.current
    // The line of the filter menu that Back returns to.
    var filterLine by remember { mutableStateOf<String?>(null) }

    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("browse"), memory) {
        FilmColour(items.get(model.focused), images)
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.railRow().padding(start = Tiles.Margin, end = Tiles.Margin, top = 28.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(if (query.films) R.string.page_films_az else R.string.page_series_az), style = FoyarrType.ScreenTitle.copy(fontSize = 30.sp, lineHeight = 34.sp), color = FoyarrColors.Text)
                    val total = items.total
                    if (total != null) {
                        Text(
                            pluralStringResource(if (query.films) R.plurals.browse_films else R.plurals.browse_series, total, total),
                            style = FoyarrType.Body,
                            color = FoyarrColors.TextMuted,
                            modifier = Modifier.testTag("browse-total"),
                        )
                    }
                }
                FoyarrButton(stringResource(R.string.browse_sort, sortName(query.sort)), { menu = BrowseMenu.SORT }, Modifier.focusRequester(sortButton).testTag("browse-sort"), primary = false)
                val active = filterCount(query)
                FoyarrButton(
                    if (active == 0) stringResource(R.string.browse_filter) else stringResource(R.string.browse_filter_count, active),
                    {
                        filterLine = null
                        menu = BrowseMenu.FILTER
                    },
                    Modifier.testTag("browse-filter"),
                    primary = false,
                )
                if (active > 0) FoyarrButton(stringResource(R.string.browse_clear), model::clearFilters, Modifier.testTag("browse-clear"), primary = false)
                FoyarrButton(stringResource(R.string.view_button), { menu = BrowseMenu.VIEW }, Modifier.testTag("browse-view"), primary = false)
            }
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    val total = items.total
                    when {
                        total == 0 -> Text(stringResource(R.string.browse_nothing), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(start = Tiles.Margin, top = 20.dp).testTag("browse-empty"))
                        items.failed -> Text(stringResource(R.string.details_failed), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(start = Tiles.Margin, top = 20.dp))
                        total != null -> key(view) { PosterGrid(total, grid, items::get, images, model.focused, focusTile, onFocus = { model.focused = it }, onOpen = onOpen, onMenu = { itemMenu = it }, view = view) }
                    }
                }
                if (query.sort == BrowseSort.NAME && (items.total ?: 0) > 0) LetterRail(model::jumpTo)
            }
        }
    }

    // After a letter jump or a new sort: there, and the focus on that tile.
    LaunchedEffect(model.jump) {
        val target = model.jump ?: return@LaunchedEffect
        grid.scrollToItem(target)
        // Tiles that scrolled away may have passed the focus on meanwhile.
        model.focused = target
        withFrameNanos {}
        // A filter chosen in the open menu leaves the focus there.
        if (!overlays.open) runCatching { focusTile.requestFocus() }
        model.jump = null
    }
    // Coming back: the focus where it was, otherwise on the current tile.
    InitialFocus(focusTile, memory = memory, ready = items.total != null, otherwise = sortButton)

    key(menu) {
    when (menu) {
        BrowseMenu.SORT -> ItemMenu(
            title = stringResource(R.string.browse_sort_title),
            actions = BrowseSort.entries.map { sort ->
                MenuAction(sortName(sort), "sort-${sort.name.lowercase()}", selected = sort == query.sort) { model.sort(sort) }
            } + MenuAction(stringResource(if (query.descending) R.string.browse_descending else R.string.browse_ascending), "sort-order") { model.reverse() },
            onDismiss = { menu = null },
        )
        BrowseMenu.FILTER -> ItemMenu(
            title = stringResource(R.string.browse_filter),
            actions = buildList {
                add(MenuAction(query.genre?.let { stringResource(R.string.browse_genre_is, genreName(it)) } ?: stringResource(R.string.browse_genre_any), "filter-genre", keepOpen = true) { menu = BrowseMenu.GENRE })
                add(MenuAction(query.decade?.let { stringResource(R.string.browse_decade_is, it) } ?: stringResource(R.string.browse_decade_any), "filter-decade", keepOpen = true) { menu = BrowseMenu.DECADE })
                add(MenuAction(stringResource(R.string.browse_unseen), "filter-unseen", selected = query.unseen, keepOpen = true) { model.change(query.copy(unseen = !query.unseen)) })
                add(MenuAction(stringResource(R.string.browse_favourites), "filter-favourites", selected = query.favourites, keepOpen = true) { model.change(query.copy(favourites = !query.favourites)) })
                if (query.films) {
                    add(MenuAction(stringResource(R.string.quality_4k), "filter-4k", selected = query.uhd, keepOpen = true) { model.change(query.copy(uhd = !query.uhd)) })
                    add(MenuAction(stringResource(R.string.quality_hdr), "filter-hdr", selected = query.hdr, keepOpen = true) { model.change(query.copy(hdr = !query.hdr)) })
                }
            },
            focus = filterLine,
            onDismiss = { menu = null },
        )
        BrowseMenu.GENRE -> ItemMenu(
            title = stringResource(R.string.browse_genre_title),
            actions = listOf(MenuAction(stringResource(R.string.browse_any), "genre-any", selected = query.genre == null) { model.change(query.copy(genre = null)) }) +
                model.genres.map { genre -> MenuAction(genreName(genre), "genre-$genre", selected = genre == query.genre) { model.change(query.copy(genre = genre)) } },
            onDismiss = {
                filterLine = "filter-genre"
                menu = BrowseMenu.FILTER
            },
        )
        BrowseMenu.DECADE -> ItemMenu(
            title = stringResource(R.string.browse_decade_title),
            actions = listOf(MenuAction(stringResource(R.string.browse_any), "decade-any", selected = query.decade == null) { model.change(query.copy(decade = null)) }) +
                DECADES.map { start -> MenuAction(stringResource(R.string.browse_decade, start), "decade-$start", selected = start == query.decade) { model.change(query.copy(decade = start)) } },
            onDismiss = {
                filterLine = "filter-decade"
                menu = BrowseMenu.FILTER
            },
        )
        BrowseMenu.VIEW -> ViewMenu(view, onView, onDismiss = { menu = null })
        null -> Unit
    }
    }
    itemMenu?.let { item ->
        ItemMenu(
            title = item.name,
            actions = itemMenuActions(item, onPlay = onPlay, onDetails = onOpen, setPlayed = model::setPlayed, setFavorite = model::setFavorite, setLikes = model::setLikes),
            onDismiss = { itemMenu = null },
        )
    }
}

/** 2020s back to the 1920s. */
private val DECADES = (2020 downTo 1920 step 10).toList()

private fun filterCount(query: BrowseQuery) = listOf(query.genre != null, query.decade != null, query.unseen, query.favourites, query.uhd, query.hdr).count { it }

@Composable
fun sortName(sort: BrowseSort): String = stringResource(
    when (sort) {
        BrowseSort.NAME -> R.string.sort_name
        BrowseSort.DATE_ADDED -> R.string.sort_date_added
        BrowseSort.RELEASE_DATE -> R.string.sort_release_date
        BrowseSort.RATING -> R.string.sort_rating
        BrowseSort.CRITIC_RATING -> R.string.sort_critic_rating
        BrowseSort.RUNTIME -> R.string.sort_runtime
        BrowseSort.DATE_PLAYED -> R.string.sort_date_played
        BrowseSort.PLAY_COUNT -> R.string.sort_play_count
        BrowseSort.PARENTAL_RATING -> R.string.sort_parental_rating
        BrowseSort.RANDOM -> R.string.sort_random
    },
)

/**
 * A grid of titles of any length, in the library's look (picture, size, direction); tiles load
 * page by page as they come near.
 */
@Composable
fun PosterGrid(
    count: Int,
    state: LazyGridState,
    item: (Int) -> MediaItem?,
    images: Images,
    focused: Int,
    focusTile: FocusRequester,
    onFocus: (Int) -> Unit,
    onOpen: (MediaItem) -> Unit,
    onMenu: (MediaItem) -> Unit,
    view: LibraryView = LibraryView(),
) {
    val tileWidth = view.tileWidth()
    val content: LazyGridScope.() -> Unit = {
        items(count, key = { it }) { index ->
            val tile = item(index)
            val modifier = Modifier
                .then(if (index == focused) Modifier.focusRequester(focusTile) else Modifier)
                .onFocusChanged { if (it.hasFocus) onFocus(index) }
            if (tile == null) {
                Box(modifier.width(tileWidth).height(view.pictureHeight() + 30.dp).padding(bottom = 30.dp).background(FoyarrColors.PinKey, RoundedCornerShape(4.dp)).focusFrame().remoteClickable {})
            } else {
                GridTile(tile, view, images, onClick = { onOpen(tile) }, onLongClick = { onMenu(tile) }, modifier = modifier)
            }
        }
    }
    if (view.across) {
        LazyHorizontalGrid(
            rows = GridCells.FixedSize(view.pictureHeight() + 44.dp),
            state = state,
            contentPadding = PaddingValues(start = Tiles.Margin, end = 40.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(Tiles.Gap),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().testTag("grid"),
            content = content,
        )
    } else {
        LazyVerticalGrid(
            columns = GridCells.FixedSize(tileWidth),
            state = state,
            contentPadding = PaddingValues(start = Tiles.Margin, end = 16.dp, top = 8.dp, bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(Tiles.Gap),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize().testTag("grid"),
            content = content,
        )
    }
}

/** The look of a library's grid: picture, size and direction, each changed in place with OK. */
@Composable
fun ViewMenu(view: LibraryView, onChange: (LibraryView) -> Unit, onDismiss: () -> Unit) {
    ItemMenu(
        title = stringResource(R.string.view_title),
        actions = listOf(
            MenuAction(stringResource(R.string.view_picture, stringResource(view.image.label())), "view-picture", keepOpen = true) {
                onChange(view.copy(image = GridImage.entries[(view.image.ordinal + 1) % GridImage.entries.size]))
            },
            MenuAction(stringResource(R.string.view_size, stringResource(view.size.label())), "view-size", keepOpen = true) {
                onChange(view.copy(size = GridSize.entries[(view.size.ordinal + 1) % GridSize.entries.size]))
            },
            MenuAction(stringResource(R.string.view_direction, stringResource(if (view.across) R.string.view_across else R.string.view_down)), "view-direction", keepOpen = true) {
                onChange(view.copy(across = !view.across))
            },
        ),
        onDismiss = onDismiss,
    )
}

private fun GridImage.label() = when (this) {
    GridImage.POSTER -> R.string.view_poster
    GridImage.THUMB -> R.string.view_thumb
    GridImage.BANNER -> R.string.view_banner
}

private fun GridSize.label() = when (this) {
    GridSize.SMALL -> R.string.view_small
    GridSize.MEDIUM -> R.string.view_medium
    GridSize.LARGE -> R.string.view_large
}

/** "#", then A to Z: OK jumps to the first title with that letter. */
@Composable
private fun LetterRail(onLetter: (Char) -> Unit) {
    Column(Modifier.fillMaxHeight().padding(end = 18.dp, bottom = 12.dp).testTag("letters"), verticalArrangement = Arrangement.SpaceEvenly) {
        ("#" + ('A'..'Z').joinToString("")).forEach { letter ->
            Text(
                letter.toString(),
                style = FoyarrType.Small.copy(fontSize = 10.sp, lineHeight = 12.sp),
                color = FoyarrColors.TextSecondary,
                modifier = Modifier.focusFrame(3.dp).remoteClickable { onLetter(letter) }.padding(horizontal = 5.dp).testTag("letter-$letter"),
            )
        }
    }
}

