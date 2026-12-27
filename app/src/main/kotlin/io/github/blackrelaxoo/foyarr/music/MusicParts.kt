package io.github.blackrelaxoo.foyarr.music

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.LocalPlaylistPicker
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.music.Song
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable
import io.github.blackrelaxoo.foyarr.player.formatTime
import kotlinx.coroutines.delay

/** Foyarr's own line icons for music, on a 24×24 grid like the rail's. */
enum class MusicIcon(internal val lines: String, internal val filled: Boolean = false) {
    PLAY("M7,4.5 L19.5,12 L7,19.5 Z", filled = true),
    PAUSE("M6.5,5 H10 V19 H6.5 Z M14,5 H17.5 V19 H14 Z", filled = true),
    PREVIOUS("M19,5 L8,12 L19,19 Z M5.5,5 V19", filled = true),
    NEXT("M5,5 L16,12 L5,19 Z M18.5,5 V19", filled = true),
    SHUFFLE("M3,7 H7 L16,17 H21 M18,14 L21,17 L18,20 M3,17 H7 L9.6,14.1 M13.4,9.9 L16,7 H21 M18,4 L21,7 L18,10"),
    REPEAT("M4,11 V9 A3,3 0 0,1 7,6 H20 M17,3 L20,6 L17,9 M20,13 V15 A3,3 0 0,1 17,18 H4 M7,15 L4,18 L7,21"),
    REPEAT_ONE("M4,11 V9 A3,3 0 0,1 7,6 H20 M17,3 L20,6 L17,9 M20,13 V15 A3,3 0 0,1 17,18 H4 M7,15 L4,18 L7,21 M11,10.5 L12.5,9.5 V14.5"),
    HEART("M12,20 L4.6,12.6 A4.6,4.6 0 0,1 11.1,6.1 L12,7 L12.9,6.1 A4.6,4.6 0 0,1 19.4,12.6 Z"),
    HEART_FULL("M12,20 L4.6,12.6 A4.6,4.6 0 0,1 11.1,6.1 L12,7 L12.9,6.1 A4.6,4.6 0 0,1 19.4,12.6 Z", filled = true),
    LYRICS("M4,6 H20 M4,11 H16 M4,16 H18 M4,21 H11"),
    QUEUE("M4,6 H20 M4,11 H20 M4,16 H12 M16,14 L21,17 L16,20 Z"),
    MORE("M5,12 H5.1 M12,12 H12.1 M19,12 H19.1"),
}

@Composable
fun MusicIconView(icon: MusicIcon, color: Color, size: Dp, modifier: Modifier = Modifier) {
    val path = remember(icon) { PathParser().parsePathString(icon.lines).toPath() }
    Canvas(modifier.size(size)) {
        scale(this.size.minDimension / 24f, pivot = Offset.Zero) {
            if (icon.filled) drawPath(path, color)
            drawPath(path, color, style = Stroke(width = if (icon == MusicIcon.MORE) 3.4f else 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** A round button with an icon; [on] marks what is switched on. */
@Composable
fun IconButton(icon: MusicIcon, label: String, tag: String, modifier: Modifier = Modifier, on: Boolean = false, large: Boolean = false, onClick: () -> Unit) {
    val size = if (large) 48.dp else 40.dp
    Box(
        modifier.testTag(tag).focusFrame(size / 2).remoteClickable(onClick = onClick).semantics { contentDescription = label }
            .size(size).clip(CircleShape).background(if (large) FoyarrColors.PrimaryButton else FoyarrColors.SecondaryButton),
        contentAlignment = Alignment.Center,
    ) {
        MusicIconView(icon, if (large) FoyarrColors.Background else if (on) LocalAccent.current else FoyarrColors.Text, if (large) 22.dp else 18.dp)
        // Not by colour alone: a dot under what is on.
        if (on) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(3.dp).clip(CircleShape).background(LocalAccent.current))
    }
}

/** A square cover; without one the first letters of [name]. */
@Composable
fun Cover(ref: ImageRef?, images: Images, size: Dp, name: String, modifier: Modifier = Modifier, round: Boolean = false) {
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    val url = ref?.let { images.url(it, pixels, pixels) }
    var missing by remember(url) { mutableStateOf(false) }
    Box(modifier.size(size).clip(if (round) CircleShape else RoundedCornerShape(FoyarrDimens.TileRadius)).background(FoyarrColors.PinKey), contentAlignment = Alignment.Center) {
        if (url != null && !missing) {
            AsyncImage(url, contentDescription = null, imageLoader = images.loader, onError = { missing = true }, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(name.split(' ').mapNotNull { it.firstOrNull { c -> c.isLetterOrDigit() }?.uppercase() }.take(2).joinToString(""), style = FoyarrType.RowTitle, color = FoyarrColors.TextSecondary)
        }
    }
}

/** An album, artist, playlist, genre or song as a square (artists: round) tile. */
@Composable
fun CoverTile(title: String, subtitle: String?, cover: ImageRef?, images: Images, tag: String, modifier: Modifier = Modifier, round: Boolean = false, size: Dp = MusicSize.Tile, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Column(modifier.width(size).testTag(tag), horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        Box(Modifier.focusFrame(if (round) size / 2 else FoyarrDimens.TileRadius).remoteClickable(onLongClick = onLongClick, onClick = onClick).semantics { contentDescription = title }) {
            Cover(cover, images, size, title, round = round)
        }
        Text(title, style = FoyarrType.Small, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (round) TextAlign.Center else null, modifier = Modifier.padding(top = 6.dp))
        subtitle?.takeIf { it.isNotBlank() }?.let { Text(it, style = FoyarrType.Small, color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
fun CoverTile(item: MediaItem, images: Images, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) = CoverTile(
    title = item.name,
    subtitle = if (item.kind == ItemKind.ALBUM) item.artist ?: item.year?.toString() else null,
    cover = item.poster, images = images, tag = "music-${item.name}", modifier = modifier, round = item.kind == ItemKind.ARTIST, onLongClick = onLongClick, onClick = onClick,
)

object MusicSize {
    val Tile = 118.dp
    val Line = 42.dp
}

/** One line of a list of songs: number or cover, title, artist, length. */
@Composable
fun SongLine(
    song: Song, number: String?, playing: Boolean, favorite: Boolean, images: Images, tag: String, modifier: Modifier = Modifier, showArtist: Boolean = true,
    onLongClick: () -> Unit, onClick: () -> Unit,
) {
    Row(
        modifier.testTag(tag).focusFrame(FoyarrDimens.TileRadius).remoteClickable(onLongClick = onLongClick, onClick = onClick)
            .semantics { contentDescription = listOfNotNull(song.name, song.artist).joinToString(", ") }
            .fillMaxWidth().height(MusicSize.Line).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) {
            when {
                playing -> MusicIconView(MusicIcon.PLAY, LocalAccent.current, 12.dp)
                number != null -> Text(number, style = FoyarrType.Body, color = FoyarrColors.TextMuted, maxLines = 1)
                else -> Cover(song.cover, images, 30.dp, song.name)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(song.name, style = FoyarrType.Body, color = if (playing) LocalAccent.current else FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showArtist) song.artist?.let { Text(it, style = FoyarrType.Small, color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (favorite) MusicIconView(MusicIcon.HEART_FULL, FoyarrColors.TextSecondary, 12.dp)
        if (song.durationMs > 0) Text(formatTime(song.durationMs), style = FoyarrType.Small, color = FoyarrColors.TextMuted)
    }
}

/** What the notice says, at the bottom for a moment. */
@Composable
fun BoxScope.MusicNoticeBar(model: MusicViewModel) {
    val notice = model.notice ?: return
    LaunchedEffect(notice) {
        delay(3_000)
        model.notice = null
    }
    val text = when (notice) {
        MusicNotice.PLAYS_NEXT -> R.string.music_notice_next
        MusicNotice.QUEUED -> R.string.music_notice_queued
        MusicNotice.NOTHING -> R.string.music_notice_nothing
        MusicNotice.FAILED -> R.string.music_notice_failed
    }
    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp).clip(RoundedCornerShape(FoyarrDimens.ButtonRadius)).background(FoyarrColors.PinKey).padding(horizontal = 18.dp, vertical = 10.dp).testTag("music-notice")) {
        Text(stringResource(text), style = FoyarrType.Body, color = FoyarrColors.Text)
    }
}

/** Where the menus of songs and albums lead. */
class MusicTargets(val nowPlaying: () -> Unit, val open: (id: String, preview: MediaItem?) -> Unit)

/** The long-OK menu of a song. */
@Composable
fun songActions(song: Song, model: MusicViewModel, targets: MusicTargets, queued: List<MenuAction> = emptyList()): List<MenuAction> = buildList {
    val picker = LocalPlaylistPicker.current
    addAll(queued)
    if (queued.isEmpty()) {
        add(MenuAction(stringResource(R.string.music_play_next), "song-next") { model.enqueue(listOf(song), next = true) })
        add(MenuAction(stringResource(R.string.music_add_to_queue), "song-queue") { model.enqueue(listOf(song), next = false) })
    }
    add(MenuAction(stringResource(R.string.music_instant_mix), "song-mix") { model.mix(song.id, targets.nowPlaying) })
    add(favoriteAction(song.id, model.favorite(song), model))
    song.album?.let { album -> add(MenuAction(stringResource(R.string.music_go_to_album), "song-album") { targets.open(album.id, null) }) }
    song.artists.firstOrNull()?.let { artist -> add(MenuAction(stringResource(R.string.music_go_to_artist, artist.name), "song-artist") { targets.open(artist.id, null) }) }
    if (picker != null) add(MenuAction(stringResource(R.string.action_add_to_playlist), "song-playlist") { picker.item = MediaItem(id = song.id, name = song.name, kind = ItemKind.OTHER) })
}

/** The long-OK menu of an album, artist, playlist or genre. */
@Composable
fun musicItemActions(item: MediaItem, model: MusicViewModel, targets: MusicTargets): List<MenuAction> = buildList {
    val picker = LocalPlaylistPicker.current
    add(MenuAction(stringResource(R.string.action_play), "item-play") { model.play(item, shuffle = false, targets.nowPlaying) })
    add(MenuAction(stringResource(R.string.music_shuffle), "item-shuffle") { model.play(item, shuffle = true, targets.nowPlaying) })
    addAll(moreActions(item, model, targets))
    if (picker != null && item.kind == ItemKind.ALBUM) add(MenuAction(stringResource(R.string.action_add_to_playlist), "item-playlist") { picker.item = item })
}

/** What the page of an album has under "More". */
@Composable
fun moreActions(item: MediaItem, model: MusicViewModel, targets: MusicTargets): List<MenuAction> = buildList {
    add(MenuAction(stringResource(R.string.music_play_next), "item-next") { model.enqueue(item, next = true) })
    add(MenuAction(stringResource(R.string.music_add_to_queue), "item-queue") { model.enqueue(item, next = false) })
    add(MenuAction(stringResource(R.string.music_instant_mix), "item-mix") { model.mix(item.id, targets.nowPlaying) })
    add(favoriteAction(item.id, model.favorite(item), model))
}

@Composable
private fun favoriteAction(id: String, favorite: Boolean, model: MusicViewModel) =
    MenuAction(stringResource(if (favorite) R.string.music_unfavourite else R.string.music_favourite), "music-favourite") { model.setFavorite(id, !favorite) }
