package io.github.blackrelaxoo.foyarr.browse

import androidx.lifecycle.viewmodel.compose.saveable
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.createSavedStateHandle
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.data.settings.LibraryView
import androidx.activity.compose.BackHandler
import io.github.blackrelaxoo.foyarr.common.OnServerBack
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import io.github.blackrelaxoo.foyarr.rail.railRow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.Tiles
import io.github.blackrelaxoo.foyarr.common.itemMenuActions
import io.github.blackrelaxoo.foyarr.core.data.library.BrowsePage
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.settings.GridImage
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.details.openItem
import io.github.blackrelaxoo.foyarr.details.rememberImages
import kotlinx.coroutines.launch

/**
 * My media: every library of the server, home videos and mixed ones included, and inside each its
 * folders and titles as the server orders them.
 */
@OptIn(SavedStateHandleSaveableApi::class)
class MyMediaViewModel(private val library: LibraryRepository?, folder: MediaItem?, photos: Boolean = false, saved: SavedStateHandle = SavedStateHandle()) : ViewModel() {
    /** The folder shown: with a single photo library, Photos opens it at once. */
    var folder by mutableStateOf(folder)
        private set

    val items = PagedItems(viewModelScope) { start, limit ->
        when {
            library == null -> null
            this.folder == null -> if (start > 0) BrowsePage(emptyList(), 0) else library.libraries()?.let { all ->
                val shown = if (photos) all.filter { it.collectionType in PHOTO_LIBRARIES } else all
                val only = shown.singleOrNull()?.takeIf { photos }
                if (only == null) BrowsePage(shown, shown.size) else library.children(only, start, limit)?.also { this.folder = only }
            }
            else -> library.children(this.folder!!, start, limit)
        }
    }
    var focused by saved.saveable { mutableStateOf(0) }

    fun setPlayed(item: MediaItem, played: Boolean) = act(item.copy(played = played, positionTicks = if (played) 0 else item.positionTicks), item) { it.setPlayed(item.id, played) }
    fun setFavorite(item: MediaItem, favorite: Boolean) = act(item.copy(favorite = favorite), item) { it.setFavorite(item.id, favorite) }

    fun setLikes(item: MediaItem, likes: Boolean?) = act(item.copy(likes = likes), item) { it.setLikes(item.id, likes) }

    private fun act(changed: MediaItem, before: MediaItem, call: suspend (LibraryRepository) -> Boolean) {
        val library = library ?: return
        items.update(changed)
        viewModelScope.launch {
            val ok = try {
                call(library)
            } catch (_: ProxyExpiredException) {
                false
            }
            if (!ok) items.update(before)
        }
    }
}

/** Jellyfin's types of the libraries that can hold photos. */
private val PHOTO_LIBRARIES = setOf("homevideos", "photos")

@Composable
fun MyMediaRoute(container: AppContainer, app: AppViewModel, profile: Profile, opened: MediaItem?, photos: Boolean = false) {
    val model: MyMediaViewModel = viewModel(
        key = "${if (photos) "photos" else "media"}-${profile.id}-${opened?.id}",
        factory = viewModelFactory { initializer { MyMediaViewModel(container.library(profile), opened, photos, createSavedStateHandle()) } },
    )
    val folder = model.folder
    var menu by remember { mutableStateOf<MediaItem?>(null) }
    var viewMenu by remember { mutableStateOf(false) }
    val settings by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    // Albums of one photo library look alike, so they share one look.
    val viewKey = if (photos) "photos" else folder?.id ?: "my-media"
    val view = settings.libraryViews[viewKey] ?: if (photos) LibraryView(image = GridImage.THUMB) else LibraryView()
    val images = rememberImages(container, profile)
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = model.focused)
    val focusTile = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    val items = model.items
    Loading(items.total == null && !items.failed)
    LaunchedEffect(Unit) { items.start() }
    OnServerBack(container.serverBack) { items.start() }

    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("my-media"), memory) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.railRow().padding(start = Tiles.Margin, end = Tiles.Margin, top = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    opened?.name ?: stringResource(if (photos) R.string.photos_title else R.string.panel_my_media),
                    style = FoyarrType.ScreenTitle.copy(fontSize = 30.sp, lineHeight = 34.sp),
                    color = FoyarrColors.Text,
                    modifier = Modifier.weight(1f),
                )
                if (photos && folder != null) {
                    FoyarrButton(stringResource(R.string.photos_slideshow), { app.open(Destination.Slideshow(profile.id, folder.id)) }, Modifier.padding(end = 10.dp).testTag("media-slideshow"))
                }
                FoyarrButton(stringResource(R.string.view_button), { viewMenu = true }, Modifier.testTag("media-view"), primary = false)
            }
            val total = items.total
            if (total != null) {
                Text(pluralStringResource(R.plurals.media_items, total, total), style = FoyarrType.Body, color = FoyarrColors.TextMuted, modifier = Modifier.padding(start = Tiles.Margin, bottom = 10.dp))
            }
            when {
                items.failed -> Text(stringResource(R.string.details_failed), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(start = Tiles.Margin))
                total == 0 -> Text(stringResource(R.string.media_empty), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(start = Tiles.Margin))
                total != null -> key(view) {
                    PosterGrid(
                    count = total,
                    state = grid,
                    item = items::get,
                    images = images,
                    focused = model.focused,
                    focusTile = focusTile,
                    onFocus = { model.focused = it },
                    onOpen = { item ->
                        when {
                            item.kind == ItemKind.PHOTO && folder != null -> app.open(Destination.Slideshow(profile.id, folder.id, item.id))
                            // Albums, also those of a library opened from My media, keep the slideshow at hand.
                            item.kind == ItemKind.FOLDER && (photos || item.collectionType in PHOTO_LIBRARIES && settings.photos) -> app.open(Destination.Photos(profile.id, item))
                            else -> app.openItem(profile.id, item)
                        }
                    },
                    onMenu = { if (it.kind != ItemKind.FOLDER && it.kind != ItemKind.PHOTO) menu = it },
                    view = view,
                )
                }
            }
        }
    }
    InitialFocus(focusTile, memory = memory, ready = items.total != null)
    if (viewMenu) {
        ViewMenu(view, { changed -> container.settings.updateProfile(profile.id) { it.copy(libraryViews = it.libraryViews + (viewKey to changed)) } }, onDismiss = { viewMenu = false })
    }
    menu?.let { item ->
        ItemMenu(
            title = item.name,
            actions = itemMenuActions(item, onPlay = { i, fromStart -> app.play(profile, i, fromStart) }, onDetails = { app.openItem(profile.id, it) }, setPlayed = model::setPlayed, setFavorite = model::setFavorite, setLikes = model::setLikes),
            onDismiss = { menu = null },
        )
    }
    BackHandler { app.back(profile.id) }
}
