package io.github.blackrelaxoo.foyarr.music

import androidx.lifecycle.viewmodel.compose.saveable
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.createSavedStateHandle
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberReturningListState
import io.github.blackrelaxoo.foyarr.core.designsystem.pageTop
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.browse.PagedItems
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.common.OnServerBack
import io.github.blackrelaxoo.foyarr.common.TileRow
import io.github.blackrelaxoo.foyarr.common.Tiles
import io.github.blackrelaxoo.foyarr.core.data.library.BrowsePage
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.music.MusicDetails
import io.github.blackrelaxoo.foyarr.core.data.music.MusicList
import io.github.blackrelaxoo.foyarr.core.data.music.MusicSort
import io.github.blackrelaxoo.foyarr.core.data.music.Song
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.details.rememberImages
import io.github.blackrelaxoo.foyarr.rail.railRow

/** What a long OK opened a menu for. */
private sealed interface Chosen {
    data class Item(val item: MediaItem) : Chosen
    data class One(val song: Song) : Chosen
}

@Composable
private fun ChosenMenu(chosen: Chosen?, model: MusicViewModel, targets: MusicTargets, onDismiss: () -> Unit) {
    when (chosen) {
        is Chosen.Item -> ItemMenu(chosen.item.name, musicItemActions(chosen.item, model, targets), onDismiss = onDismiss)
        is Chosen.One -> ItemMenu(chosen.song.name, songActions(chosen.song, model, targets), text = chosen.song.artist, onDismiss = onDismiss)
        null -> Unit
    }
}

@Composable
internal fun musicTargets(app: AppViewModel, profile: Profile): MusicTargets = remember(app, profile.id) {
    MusicTargets(
        nowPlaying = { app.open(Destination.NowPlaying(profile.id)) },
        open = { id, preview -> app.open(Destination.MusicItem(profile.id, id, preview)) },
    )
}

/** Music: curated rows, with the complete lists behind the buttons at the top. */
@Composable
fun MusicRoute(container: AppContainer, app: AppViewModel, profile: Profile) {
    val model = musicModel(container, profile)
    val targets = musicTargets(app, profile)
    val images = rememberImages(container, profile)
    val playing by container.music.state.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    var chosen by remember { mutableStateOf<Chosen?>(null) }
    LaunchedEffect(Unit) { model.refresh() }
    OnServerBack(container.serverBack) { model.refresh() }
    BackHandler { app.back(profile.id) }
    val page = model.page
    Loading(page == null && !model.failed)
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background), memory) {
        val list = rememberReturningListState(page != null || model.failed)
        LazyColumn(Modifier.fillMaxSize().testTag("music"), list, contentPadding = PaddingValues(top = 36.dp, bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            item(key = "head") {
                Column(Modifier.pageTop(list), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.music_title), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text, modifier = Modifier.padding(start = Tiles.Margin))
                    Row(Modifier.railRow().horizontalScroll(rememberScrollState()).padding(horizontal = Tiles.Margin, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        playing.current?.let { song ->
                            FoyarrButton(stringResource(R.string.music_playing_button, song.name.shortened()), targets.nowPlaying, Modifier.focusRequester(first).testTag("button-now-playing"))
                        }
                        FoyarrButton(stringResource(R.string.music_shuffle_all), { model.shuffleAll(targets.nowPlaying) }, (if (playing.current == null) Modifier.focusRequester(first) else Modifier).testTag("button-shuffle-all"), primary = playing.current == null)
                        MusicList.entries.forEach { list ->
                            FoyarrButton(stringResource(list.label()), { app.open(Destination.MusicLists(profile.id, list)) }, Modifier.testTag("button-${list.name.lowercase().replace('_', '-')}"), primary = false)
                        }
                    }
                    val message = when {
                        model.failed -> R.string.details_failed
                        page == null -> R.string.watching_loading
                        page.isEmpty -> R.string.music_empty
                        else -> null
                    }
                    message?.let { Text(stringResource(it), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(start = Tiles.Margin)) }
                    if (model.failed) FoyarrButton(stringResource(R.string.problem_try_again), model::refresh, Modifier.padding(start = Tiles.Margin).testTag("button-retry"), primary = false)
                }
            }
            if (page != null) {
                fun row(title: Int, tag: String, items: List<MediaItem>) = covers(title, tag, items, images, { chosen = Chosen.Item(it) }) { targets.open(it.id, it) }
                fun songs(title: Int, tag: String, songs: List<Song>) = songTiles(title, tag, songs, images, { chosen = Chosen.One(it) }) { model.play(songs, it, started = targets.nowPlaying) }
                row(R.string.music_row_recent, "row-recent", page.recentAlbums)
                row(R.string.music_row_new, "row-new", page.newAlbums)
                row(R.string.music_row_favourite_albums, "row-favourite-albums", page.favoriteAlbums)
                songs(R.string.music_row_favourite_songs, "row-favourite-songs", page.favoriteSongs)
                row(R.string.music_row_favourite_artists, "row-favourite-artists", page.favoriteArtists)
                songs(R.string.music_row_most_played, "row-most-played", page.mostPlayed)
                row(R.string.music_playlists, "row-playlists", page.playlists)
                row(R.string.music_row_discover, "row-discover", page.discover)
                row(R.string.music_genres, "row-genres", page.genres)
            }
        }
        MusicNoticeBar(model)
    }
    ChosenMenu(chosen, model, targets) { chosen = null }
    InitialFocus(first, memory = memory, complete = page != null || model.failed)
}

private fun String.shortened() = if (length > 28) take(27).trimEnd() + "…" else this

internal fun MusicList.label(): Int = when (this) {
    MusicList.ARTISTS -> R.string.music_artists
    MusicList.ALBUM_ARTISTS -> R.string.music_album_artists
    MusicList.ALBUMS -> R.string.music_albums
    MusicList.SONGS -> R.string.music_songs
    MusicList.PLAYLISTS -> R.string.music_playlists
    MusicList.GENRES -> R.string.music_genres
}

private fun LazyListScope.covers(title: Int, tag: String, items: List<MediaItem>, images: Images, onMenu: (MediaItem) -> Unit, onOpen: (MediaItem) -> Unit) {
    if (items.isEmpty()) return
    item(key = tag) {
        TileRow(stringResource(title), tag) {
            items(items, key = { it.id }) { CoverTile(it, images, onLongClick = { onMenu(it) }) { onOpen(it) } }
        }
    }
}

private fun LazyListScope.songTiles(title: Int, tag: String, songs: List<Song>, images: Images, onMenu: (Song) -> Unit, onPlay: (Int) -> Unit) {
    if (songs.isEmpty()) return
    item(key = tag) {
        TileRow(stringResource(title), tag) {
            itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                CoverTile(song.name, song.artist, song.cover, images, "song-${song.name}", onLongClick = { onMenu(song) }) { onPlay(index) }
            }
        }
    }
}

/** One of the complete lists, loaded page by page, with its order and "only favourites". */
@OptIn(SavedStateHandleSaveableApi::class)
class MusicListViewModel(private val model: MusicViewModel, private val list: MusicList, saved: SavedStateHandle = SavedStateHandle()) : ViewModel() {
    var sort by saved.saveable { mutableStateOf(MusicSort.NAME) }
        private set
    var favorites by saved.saveable { mutableStateOf(false) }
        private set
    var focused by saved.saveable { mutableIntStateOf(0) }

    /** Songs by their place; tiles need only [items]. */
    private val songs = mutableStateMapOf<Int, Song>()
    var items by mutableStateOf(load())
        private set

    private fun load(): PagedItems {
        val sort = sort
        val favorites = favorites
        return PagedItems(viewModelScope) { start, limit ->
            if (list == MusicList.SONGS) {
                model.library?.songs(sort, favorites, start, limit)?.let { (found, total) ->
                    found.forEachIndexed { i, song -> songs[start + i] = song }
                    BrowsePage(found.map { MediaItem(id = it.id, name = it.name, kind = ItemKind.OTHER) }, total)
                }
            } else {
                model.library?.list(list, sort, favorites, start, limit)
            }
        }
    }

    fun song(index: Int): Song? = songs[index]

    /** The songs around [index] that are loaded, and where it is among them. */
    fun songsFrom(index: Int): Pair<List<Song>, Int> {
        var from = index
        while (from > 0 && index - from < QUEUE_BEFORE && songs[from - 1] != null) from--
        var to = index
        while (to - index < QUEUE_AFTER && songs[to + 1] != null) to++
        return (from..to).mapNotNull { songs[it] } to index - from
    }

    fun change(sort: MusicSort = this.sort, favorites: Boolean = this.favorites) {
        this.sort = sort
        this.favorites = favorites
        songs.clear()
        focused = 0
        items = load()
    }

    private companion object {
        const val QUEUE_BEFORE = 100
        const val QUEUE_AFTER = 200
    }
}

@Composable
fun MusicListRoute(container: AppContainer, app: AppViewModel, profile: Profile, list: MusicList) {
    val music = musicModel(container, profile)
    val model: MusicListViewModel = viewModel(key = "music-list-${profile.id}-$list", factory = viewModelFactory { initializer { MusicListViewModel(music, list, createSavedStateHandle()) } })
    val targets = musicTargets(app, profile)
    val images = rememberImages(container, profile)
    val playing by container.music.state.collectAsStateWithLifecycle()
    var chosen by remember { mutableStateOf<Chosen?>(null) }
    var sorting by remember { mutableStateOf(false) }
    val focusTile = remember { FocusRequester() }
    val sortButton = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    val items = model.items
    LaunchedEffect(items) { items.start() }
    OnServerBack(container.serverBack) { items.start() }
    BackHandler { app.back(profile.id) }
    val total = items.total
    Loading(total == null && !items.failed)
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("music-list"), memory) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.railRow().padding(start = Tiles.Margin, end = Tiles.Margin, top = 28.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(list.label()), style = FoyarrType.ScreenTitle.copy(fontSize = 30.sp, lineHeight = 34.sp), color = FoyarrColors.Text, modifier = Modifier.weight(1f))
                if (list != MusicList.GENRES) {
                    FoyarrButton(stringResource(R.string.browse_sort, stringResource(model.sort.label())), { sorting = true }, Modifier.focusRequester(sortButton).testTag("music-sort"), primary = false)
                    FoyarrButton(stringResource(if (model.favorites) R.string.music_only_favourites_on else R.string.music_only_favourites), { model.change(favorites = !model.favorites) }, Modifier.testTag("music-favourites-only"), primary = false)
                }
            }
            val message = when {
                items.failed -> R.string.details_failed
                total == null -> R.string.watching_loading
                total == 0 -> R.string.music_list_empty
                else -> null
            }
            message?.let { Text(stringResource(it), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(start = Tiles.Margin)) }
            if (total != null && total > 0) {
                fun tile(index: Int) = Modifier.then(if (index == model.focused) Modifier.focusRequester(focusTile) else Modifier).onFocusChanged { if (it.hasFocus) model.focused = index }
                if (list == MusicList.SONGS) {
                    LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState(model.focused), contentPadding = PaddingValues(start = Tiles.Margin, end = Tiles.Margin, bottom = 36.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(total, key = { it }) { index ->
                            val song = items[index]?.let { model.song(index) } ?: Song(id = "", name = "")
                            SongLine(
                                song, number = null, playing = song.id == playing.current?.id, favorite = music.favorite(song), images = images, tag = "line-${song.name}", modifier = tile(index),
                                onLongClick = { if (song.id.isNotEmpty()) chosen = Chosen.One(song) },
                            ) { if (song.id.isNotEmpty()) model.songsFrom(index).let { (songs, at) -> music.play(songs, at, started = targets.nowPlaying) } }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        GridCells.FixedSize(MusicSize.Tile), Modifier.fillMaxSize(), state = rememberLazyGridState(model.focused),
                        contentPadding = PaddingValues(start = Tiles.Margin, end = 16.dp, bottom = 40.dp, top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(Tiles.Gap), verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(total, key = { it }) { index ->
                            val item = items[index]
                            if (item == null) {
                                CoverTile("", " ", null, images, "tile-loading", tile(index)) {}
                            } else {
                                CoverTile(item, images, tile(index), onLongClick = { chosen = Chosen.Item(item) }) { targets.open(item.id, item) }
                            }
                        }
                    }
                }
            }
        }
        MusicNoticeBar(music)
    }
    // A new order starts on its first line; a menu closed with Back returns to its button.
    InitialFocus(focusTile, items, memory = memory, ready = total != null, otherwise = sortButton)
    if (sorting) {
        // Artists have no year; a random order would change with every page that loads ("Shuffle all" is for that).
        val sorts = (MusicSort.entries - MusicSort.RANDOM).filter { it != MusicSort.YEAR || list == MusicList.ALBUMS || list == MusicList.SONGS }
        ItemMenu(
            title = stringResource(R.string.browse_sort_title),
            actions = sorts.map { sort -> MenuAction(stringResource(sort.label()), "sort-${sort.name.lowercase()}", selected = sort == model.sort) { model.change(sort = sort) } },
            onDismiss = { sorting = false },
        )
    }
    ChosenMenu(chosen, music, targets) { chosen = null }
}

private fun MusicSort.label(): Int = when (this) {
    MusicSort.NAME -> R.string.music_sort_name
    MusicSort.NEWEST -> R.string.music_sort_newest
    MusicSort.YEAR -> R.string.music_sort_year
    MusicSort.MOST_PLAYED -> R.string.music_sort_most_played
    MusicSort.LAST_PLAYED -> R.string.music_sort_last_played
    MusicSort.RANDOM -> R.string.music_sort_random
}

/** An album, artist, playlist or genre: its cover, what can be done with it, and its songs and albums. */
@Composable
fun MusicItemRoute(container: AppContainer, app: AppViewModel, profile: Profile, destination: Destination.MusicItem) {
    val model = musicModel(container, profile)
    val targets = musicTargets(app, profile)
    val playing by container.music.state.collectAsStateWithLifecycle()
    LaunchedEffect(destination.itemId) { model.open(destination.itemId) }
    OnServerBack(container.serverBack) { model.open(destination.itemId) }
    BackHandler { app.back(profile.id) }
    val details = model.details[destination.itemId]
    val item = details?.item ?: destination.preview
    Loading(details == null && !model.detailsFailed)
    var chosen by remember { mutableStateOf<Chosen?>(null) }
    var more by remember { mutableStateOf(false) }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
        if (item == null) {
            Text(stringResource(if (model.detailsFailed) R.string.details_failed else R.string.watching_loading), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.align(Alignment.Center))
        } else {
            MusicItemScreen(
                item, details, model, playing.current?.id, rememberImages(container, profile), failed = model.detailsFailed && details == null, targets,
                onMore = { more = true }, onSongMenu = { chosen = Chosen.One(it) }, onAlbumMenu = { chosen = Chosen.Item(it) },
            )
        }
        MusicNoticeBar(model)
    }
    if (more && item != null) ItemMenu(item.name, moreActions(item, model, targets), onDismiss = { more = false })
    ChosenMenu(chosen, model, targets) { chosen = null }
}

@Composable
private fun MusicItemScreen(
    item: MediaItem, details: MusicDetails?, model: MusicViewModel, playingId: String?, images: Images, failed: Boolean, targets: MusicTargets,
    onMore: () -> Unit, onSongMenu: (Song) -> Unit, onAlbumMenu: (MediaItem) -> Unit,
) {
    val first = remember { FocusRequester() }
    val songs = details?.songs.orEmpty()
    val album = item.kind == ItemKind.ALBUM
    val list = rememberReturningListState(details != null || failed)
    LazyColumn(Modifier.fillMaxSize().testTag("music-item"), list, contentPadding = PaddingValues(top = 36.dp, bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item(key = "head") {
            Row(Modifier.pageTop(list).padding(start = Tiles.Margin, end = Tiles.Margin, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Bottom) {
                Cover(item.poster ?: songs.firstOrNull()?.cover, images, 180.dp, item.name, round = item.kind == ItemKind.ARTIST)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.name, style = FoyarrType.ScreenTitle.copy(fontSize = 34.sp, lineHeight = 38.sp), color = FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val minutes = (songs.sumOf { it.durationMs } / 60_000).toInt()
                    val whole = album || item.kind == ItemKind.PLAYLIST
                    val line = listOfNotNull(
                        item.artist.takeIf { album }, item.year?.toString().takeIf { album },
                        songs.size.takeIf { whole && it > 0 }?.let { pluralStringResource(R.plurals.music_songs_count, it, it) },
                        minutes.takeIf { whole && it > 0 }?.let { stringResource(R.string.music_minutes, it) },
                        item.genres.take(2).joinToString(", ").takeIf { it.isNotEmpty() && item.kind != ItemKind.MUSIC_GENRE },
                    ).joinToString(" · ")
                    if (line.isNotEmpty()) Text(line, style = FoyarrType.Body, color = FoyarrColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    item.overview?.takeIf { it.isNotBlank() }?.let { Text(it, style = FoyarrType.Body, color = FoyarrColors.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    Row(Modifier.railRow().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FoyarrButton(stringResource(R.string.action_play), { model.play(item, shuffle = false, targets.nowPlaying) }, Modifier.focusRequester(first).testTag("music-play"))
                        FoyarrButton(stringResource(R.string.music_shuffle), { model.play(item, shuffle = true, targets.nowPlaying) }, Modifier.testTag("music-shuffle"), primary = false)
                        FoyarrButton(stringResource(R.string.music_instant_mix), { model.mix(item.id, targets.nowPlaying) }, Modifier.testTag("music-mix"), primary = false)
                        FoyarrButton(stringResource(R.string.music_more), onMore, Modifier.testTag("music-more"), primary = false)
                    }
                }
            }
        }
        if (details == null) {
            item { Text(stringResource(if (failed) R.string.details_failed else R.string.watching_loading), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(start = Tiles.Margin)) }
        } else if (songs.isEmpty() && details.albums.isEmpty() && details.appearsOn.isEmpty()) {
            item { Text(stringResource(R.string.music_list_empty), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(start = Tiles.Margin)) }
        }
        fun open(album: MediaItem) = targets.open(album.id, album)
        if (details != null) {
            covers(R.string.music_albums, "row-albums", details.albums, images, onAlbumMenu, ::open)
            covers(R.string.music_appears_on, "row-appears-on", details.appearsOn, images, onAlbumMenu, ::open)
        }
        if (songs.isNotEmpty() && !album && item.kind != ItemKind.PLAYLIST) {
            item { Text(stringResource(R.string.music_popular), style = FoyarrType.RowTitle, color = FoyarrColors.Text, modifier = Modifier.padding(start = Tiles.Margin, top = 12.dp, bottom = 6.dp)) }
        }
        val discs = if (album) songs.mapNotNull { it.disc }.distinct().size else 0
        itemsIndexed(songs, key = { index, _ -> "song-$index" }) { index, song ->
            Column(Modifier.padding(horizontal = Tiles.Margin)) {
                if (discs > 1 && song.disc != songs.getOrNull(index - 1)?.disc) {
                    Text(stringResource(R.string.music_disc, song.disc ?: 1), style = FoyarrType.Small, color = FoyarrColors.TextMuted, modifier = Modifier.padding(start = 10.dp, top = 10.dp, bottom = 4.dp))
                }
                SongLine(
                    song, number = if (album) (song.track ?: index + 1).toString() else null, playing = song.id == playingId, favorite = model.favorite(song), images = images, tag = "line-${song.name}",
                    // On an album only where it is not the album's own artist.
                    showArtist = !album || song.artist != item.artist, onLongClick = { onSongMenu(song) },
                ) { model.play(songs, index, started = targets.nowPlaying) }
            }
        }
    }
    InitialFocus(first, complete = details != null || failed)
}
