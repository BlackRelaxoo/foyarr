package io.github.blackrelaxoo.foyarr.common

import io.github.blackrelaxoo.foyarr.core.designsystem.FocusOverlay
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import io.github.blackrelaxoo.foyarr.rail.BlockRail
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.PlaylistChoice
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTextField
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import kotlinx.coroutines.launch

/** Titles that can go into a playlist (series and seasons add all their episodes). */
fun MediaItem.fitsPlaylist(): Boolean = kind in setOf(ItemKind.MOVIE, ItemKind.EPISODE, ItemKind.SERIES, ItemKind.SEASON, ItemKind.VIDEO)

/** The playlist picker of the profile on screen; null outside a profile (and in previews). */
val LocalPlaylistPicker = staticCompositionLocalOf<PlaylistPickerState?> { null }

/** "Add to playlist" in a small menu, wherever a title has one. */
@Composable
fun playlistAction(item: MediaItem): MenuAction? {
    val picker = LocalPlaylistPicker.current
    return if (picker == null || !item.fitsPlaylist()) null else MenuAction(stringResource(R.string.action_add_to_playlist), "menu-playlist") { picker.item = item }
}

/** Which title the playlist picker is open for; one for the whole app. */
class PlaylistPickerState {
    var item by mutableStateOf<MediaItem?>(null)
}

@Composable
fun rememberPlaylistPicker(): PlaylistPickerState = remember { PlaylistPickerState() }

/**
 * Add to playlist (PARITY "Playlists: show, play, add to"): the playlists this profile may change,
 * then "New playlist", which asks for a name. A short note says where the title went.
 */
@Composable
fun PlaylistPicker(state: PlaylistPickerState, library: LibraryRepository?) {
    val item = state.item ?: return
    val scope = rememberCoroutineScope()
    var playlists by remember(item.id) { mutableStateOf<List<PlaylistChoice>?>(null) }
    var naming by remember(item.id) { mutableStateOf(false) }
    var named by remember(item.id) { mutableStateOf(false) }
    var done by remember(item.id) { mutableStateOf<String?>(null) }
    var failed by remember(item.id) { mutableStateOf(false) }
    fun close() {
        state.item = null
    }
    suspend fun <T> guard(block: suspend () -> T?): T? = try {
        block()
    } catch (_: ProxyExpiredException) {
        null
    }
    LaunchedEffect(item.id) { playlists = guard { library?.playlists() } ?: emptyList() }
    when {
        done != null -> ItemMenu(
            title = stringResource(R.string.playlist_added, done!!),
            actions = listOf(MenuAction(stringResource(R.string.action_ok), "playlist-ok") {}),
            onDismiss = ::close,
        )
        naming -> NewPlaylistScreen(
            initial = item.name,
            onSave = { name ->
                scope.launch {
                    val id = guard { library?.createPlaylist(name, listOf(item.id)) }
                    naming = false
                    if (id != null) done = name else failed = true
                }
            },
            onBack = {
                naming = false
                named = true
            },
        )
        playlists != null -> ItemMenu(
            title = if (failed) stringResource(R.string.playlist_failed) else stringResource(R.string.playlist_choose, item.name),
            actions = playlists.orEmpty().map { playlist ->
                MenuAction(playlist.name, "playlist-${playlist.id}", keepOpen = true) {
                    scope.launch {
                        if (guard { library?.addToPlaylist(playlist.id, listOf(item.id)) } == true) done = playlist.name else failed = true
                    }
                }
            } + MenuAction(stringResource(R.string.playlist_new), "playlist-new", keepOpen = true) { naming = true },
            focus = "playlist-new".takeIf { named },
            onDismiss = ::close,
        )
    }
}

/** The name of a new playlist, typed with the remote or the TV's keyboard. */
@Composable
fun NewPlaylistScreen(initial: String, onSave: (String) -> Unit, onBack: () -> Unit) = FocusOverlay {
    BackHandler(onBack = onBack)
    BlockRail()
    val title = stringResource(R.string.playlist_new_title)
    var name by remember { mutableStateOf(initial) }
    val field = remember { FocusRequester() }
    fun save() {
        if (name.isNotBlank()) onSave(name.trim())
    }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).semantics { paneTitle = title }.testTag("new-playlist")) {
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = FoyarrDimens.SideMargin)) {
            Text(title, style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
            Spacer(Modifier.height(24.dp))
            FoyarrTextField(
                value = name,
                onValueChange = { name = it },
                imeAction = ImeAction.Done,
                onImeAction = ::save,
                modifier = Modifier.width(520.dp).focusRequester(field).testTag("playlist-name"),
            )
            Spacer(Modifier.height(20.dp))
            Box { FoyarrButton(stringResource(R.string.playlist_create), ::save, Modifier.testTag("playlist-create")) }
        }
    }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
}
