package io.github.blackrelaxoo.foyarr.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.settings.GridImage
import io.github.blackrelaxoo.foyarr.core.data.settings.GridSize
import io.github.blackrelaxoo.foyarr.core.data.settings.LibraryView
import io.github.blackrelaxoo.foyarr.core.data.settings.WatchedMarks
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable
import io.github.blackrelaxoo.foyarr.rail.railRow

/** Loads artwork in the size it is shown. */
class Images(val loader: ImageLoader, private val address: (ImageRef, Int, Int?) -> String?) {
    fun url(ref: ImageRef, width: Int, height: Int? = null): String? = address(ref, width, height)
}

/** Tile sizes shared by every screen, from the designs (pixels on 1920×1080, halved). */
object Tiles {
    /** Larger in a kids' profile (C4). */
    val Poster: Dp @Composable get() = if (LocalKids.current) 146.dp else 100.dp
    val Wide: Dp @Composable get() = if (LocalKids.current) 270.dp else 186.dp
    val Person = 70.dp
    val Gap = 14.dp
    val Margin = 48.dp
}

@Composable
private fun Artwork(ref: ImageRef?, images: Images, width: Dp, height: Dp, fallback: String?, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val url = ref?.let { images.url(it, with(density) { width.roundToPx() }, with(density) { height.roundToPx() }) }
    Picture(url, images, width, height, fallback, modifier)
}

@Composable
private fun Picture(url: String?, images: Images, width: Dp, height: Dp, fallback: String?, modifier: Modifier = Modifier) {
    Box(modifier.size(width, height).clip(RoundedCornerShape(FoyarrDimens.TileRadius)).background(FoyarrColors.PinKey)) {
        if (url != null) {
            AsyncImage(url, contentDescription = null, imageLoader = images.loader, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else if (fallback != null) {
            // No artwork: the title on the dark tile, so nothing is blank.
            Text(
                fallback,
                style = FoyarrType.Small.copy(hyphens = Hyphens.Auto),
                color = FoyarrColors.TextSecondary,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(8.dp).then(SeenOnly),
            )
        }
    }
}

/** Where tiles show watched marks; set per profile (PARITY "Watched and unwatched indicators"). */
val LocalWatchedMarks = staticCompositionLocalOf { WatchedMarks.ALWAYS }

/**
 * What a screen reader says for a tile: its lines and the watched mark in one go. The lines
 * themselves are [SeenOnly], or it would stop at each of them.
 */
@Composable
private fun spoken(item: MediaItem, title: String, subtitle: String?): String {
    val mark = when {
        !marked(item) -> null
        item.played -> stringResource(R.string.details_watched)
        else -> item.unwatched?.let { pluralStringResource(R.plurals.episodes_unwatched, it, it) }
    }
    return listOfNotNull(title, subtitle, mark).joinToString(", ")
}

/** Episodes left in a series or season that was started; null where there is nothing to count. */
private val MediaItem.unwatched: Int?
    get() = unplayedCount?.takeIf { (kind == ItemKind.SERIES || kind == ItemKind.SEASON) && it > 0 && it < (episodeCount ?: Int.MAX_VALUE) }

/** Whether the profile wants watched marks on this kind of title. */
@Composable
private fun marked(item: MediaItem): Boolean = when (LocalWatchedMarks.current) {
    WatchedMarks.ALWAYS -> true
    WatchedMarks.NEVER -> false
    WatchedMarks.EPISODES_ONLY -> item.kind == ItemKind.EPISODE || item.kind == ItemKind.SERIES || item.kind == ItemKind.SEASON
}

/** Watched mark or the number of unwatched episodes, top right. */
@Composable
private fun WatchedBadge(item: MediaItem, modifier: Modifier) {
    val unwatched = item.unwatched
    if (!marked(item)) return
    when {
        item.played -> Box(modifier.padding(5.dp).size(16.dp).clip(CircleShape).background(Color.White).testTag("watched"), contentAlignment = Alignment.Center) {
            Text("✓", style = FoyarrType.Small.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = Color.Black, modifier = SeenOnly)
        }
        unwatched != null ->
            Box(modifier.padding(5.dp).clip(RoundedCornerShape(8.dp)).background(LocalAccent.current).padding(horizontal = 5.dp).testTag("unwatched-count"), contentAlignment = Alignment.Center) {
                Text(unwatched.toString(), style = FoyarrType.Small.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = FoyarrColors.OnAccent, modifier = SeenOnly)
            }
    }
}

/** A poster tile (2:3). Its title is read out and shown under it when [showTitle]. */
@Composable
fun PosterTile(
    item: MediaItem,
    images: Images,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    width: Dp = Tiles.Poster,
    showTitle: Boolean = false,
    subtitle: String? = null,
) {
    val spoken = spoken(item, item.name, subtitle)
    Column(modifier.width(width).testTag("tile-${item.name}")) {
        Box(
            Modifier
                .focusFrame(FoyarrDimens.TileRadius)
                .remoteClickable(onLongClick = onLongClick, onClick = onClick)
                .semantics { contentDescription = spoken },
        ) {
            Artwork(item.poster, images, width, width * 1.5f, item.name)
            WatchedBadge(item, Modifier.align(Alignment.TopEnd))
            if (item.positionTicks > 0 && !item.played) Progress(item.progress, Modifier.align(Alignment.BottomStart))
        }
        if (showTitle) {
            Spacer(Modifier.height(6.dp))
            Text(item.name, style = FoyarrType.Small, color = FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = SeenOnly)
            subtitle?.let { Text(it, style = FoyarrType.Small.copy(fontSize = 10.sp), color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = SeenOnly) }
        }
    }
}

/** A poster of something that is not in the library (Seerr); the title stays when there is no picture. */
@Composable
fun OutsideTile(name: String, subtitle: String?, poster: ImageRef?, tag: String, images: Images, onClick: () -> Unit) {
    val width = Tiles.Poster
    val density = LocalDensity.current
    val url = poster?.let { images.url(it, with(density) { width.roundToPx() }, with(density) { (width * 1.5f).roundToPx() }) }
    var broken by remember(url) { mutableStateOf(false) }
    Column(Modifier.width(width).testTag(tag)) {
        Box(Modifier.focusFrame(FoyarrDimens.TileRadius).remoteClickable(onClick = onClick).semantics { contentDescription = listOfNotNull(name, subtitle).joinToString(", ") }) {
            Picture(null, images, width, width * 1.5f, name)
            if (url != null && !broken) {
                AsyncImage(
                    url, contentDescription = null, imageLoader = images.loader, contentScale = ContentScale.Crop, onError = { broken = true },
                    modifier = Modifier.size(width, width * 1.5f).clip(RoundedCornerShape(FoyarrDimens.TileRadius)),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(name, style = FoyarrType.Small, color = FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = SeenOnly)
        subtitle?.let { Text(it, style = FoyarrType.Small.copy(fontSize = 10.sp), color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = SeenOnly) }
    }
}

/** A wide tile (16:9) with a title and a second line, as in Continue watching and the episode row. */
@Composable
fun WideTile(
    item: MediaItem,
    images: Images,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    image: ImageRef? = item.wide,
    width: Dp = Tiles.Wide,
    dimmed: Boolean = false,
    /** Shown in the middle where there is no picture, instead of the title. */
    placeholder: (@Composable () -> Unit)? = null,
) {
    val spoken = spoken(item, title, subtitle)
    Column(modifier.width(width).testTag("tile-${item.name}")) {
        Box(
            Modifier
                .focusFrame(FoyarrDimens.TileRadius)
                .remoteClickable(onLongClick = onLongClick, onClick = onClick)
                .semantics { contentDescription = spoken },
        ) {
            Artwork(image, images, width, width * 9f / 16f, if (image == null && placeholder == null) title else null, if (dimmed) Modifier.background(Color.Black) else Modifier)
            if (dimmed) Box(Modifier.size(width, width * 9f / 16f).background(Color.Black.copy(alpha = 0.55f)))
            if (image == null && placeholder != null) Box(Modifier.align(Alignment.Center)) { placeholder() }
            WatchedBadge(item, Modifier.align(Alignment.TopEnd))
            if (item.positionTicks > 0 && !item.played) Progress(item.progress, Modifier.align(Alignment.BottomStart))
        }
        Spacer(Modifier.height(8.dp))
        Text(title, style = FoyarrType.Body.copy(fontSize = 12.sp), color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = SeenOnly)
        subtitle?.let { Text(it, style = FoyarrType.Small.copy(fontSize = 10.5.sp), color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = SeenOnly) }
    }
}

/** An episode as a line: its picture, and beside it the title and a second line. For narrow panels. */
@Composable
fun EpisodeLine(item: MediaItem, images: Images, title: String, subtitle: String?, onClick: () -> Unit, modifier: Modifier = Modifier, dimmed: Boolean = false) {
    Row(
        modifier.fillMaxWidth().focusFrame(FoyarrDimens.TileRadius).remoteClickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Artwork(item.wide, images, LINE_PICTURE, LINE_PICTURE * 9f / 16f, null)
            if (dimmed) Box(Modifier.size(LINE_PICTURE, LINE_PICTURE * 9f / 16f).background(Color.Black.copy(alpha = 0.55f)))
            WatchedBadge(item, Modifier.align(Alignment.TopEnd))
            if (item.positionTicks > 0 && !item.played) Progress(item.progress, Modifier.align(Alignment.BottomStart).width(LINE_PICTURE))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = FoyarrType.Button, color = if (dimmed) FoyarrColors.TextMuted else FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, style = FoyarrType.Small, color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

private val LINE_PICTURE = 116.dp

/** A round portrait with name and role, for cast and crew. */
@Composable
fun PersonTile(name: String, role: String?, image: ImageRef?, images: Images, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val size = Tiles.Person
    Column(modifier.width(size + 24.dp).testTag("person-$name"), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .focusFrame(size / 2)
                .remoteClickable(onClick = onClick)
                .semantics { contentDescription = listOfNotNull(name, role?.takeIf { it.isNotBlank() }).joinToString(", ") }
                .size(size)
                .clip(CircleShape)
                .background(FoyarrColors.PinKey),
            contentAlignment = Alignment.Center,
        ) {
            val url = image?.let { images.url(it, with(density) { size.roundToPx() }, with(density) { size.roundToPx() }) }
            if (url != null) {
                AsyncImage(url, contentDescription = null, imageLoader = images.loader, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(name.split(' ').mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""), style = FoyarrType.RowTitle, color = FoyarrColors.TextSecondary, modifier = SeenOnly)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(name, style = FoyarrType.Small, color = FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = SeenOnly)
        role?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = FoyarrType.Small.copy(fontSize = 10.sp), color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = SeenOnly)
        }
    }
}

/** The rest of a progress bar on a picture: dark enough that the accent stands out on a white poster too. */
val TRACK = Color.Black.copy(alpha = 0.66f)

@Composable
fun Progress(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(3.5.dp).background(TRACK)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(LocalAccent.current).testTag("progress"))
    }
}

/** A titled row of tiles that scrolls sideways with the focus. */
@Composable
fun TileRow(title: String, tag: String, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    Column(modifier.fillMaxWidth().testTag(tag)) {
        Text(title, style = FoyarrType.RowTitle, color = FoyarrColors.Text, modifier = Modifier.padding(start = Tiles.Margin, bottom = 10.dp))
        LazyRow(
            modifier = Modifier.railRow(),
            contentPadding = PaddingValues(horizontal = Tiles.Margin, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(Tiles.Gap),
            content = content,
        )
    }
}

/** A banner tile (about 5.4:1), with the title under it; without a banner the wide picture stands in. */
@Composable
fun BannerTile(
    item: MediaItem,
    images: Images,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    width: Dp = 330.dp,
    subtitle: String? = null,
) {
    val image = item.banner ?: item.wide
    val spoken = spoken(item, item.name, subtitle)
    Column(modifier.width(width).testTag("tile-${item.name}")) {
        Box(
            Modifier
                .focusFrame(FoyarrDimens.TileRadius)
                .remoteClickable(onLongClick = onLongClick, onClick = onClick)
                .semantics { contentDescription = spoken },
        ) {
            Artwork(image, images, width, width / BANNER_RATIO, if (image == null) item.name else null)
            WatchedBadge(item, Modifier.align(Alignment.TopEnd))
            if (item.positionTicks > 0 && !item.played) Progress(item.progress, Modifier.align(Alignment.BottomStart))
        }
        Spacer(Modifier.height(8.dp))
        Text(item.name, style = FoyarrType.Body.copy(fontSize = 12.sp), color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = SeenOnly)
        subtitle?.let { Text(it, style = FoyarrType.Small.copy(fontSize = 10.5.sp), color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = SeenOnly) }
    }
}

/** Jellyfin's banners are 1000 × 185. */
const val BANNER_RATIO = 1000f / 185f

/** Width of a grid tile for a library's look. */
@Composable
fun LibraryView.tileWidth(): Dp = when (image) {
    GridImage.POSTER -> when (size) { GridSize.SMALL -> 80.dp; GridSize.MEDIUM -> Tiles.Poster; GridSize.LARGE -> 132.dp }
    GridImage.THUMB -> when (size) { GridSize.SMALL -> 150.dp; GridSize.MEDIUM -> Tiles.Wide; GridSize.LARGE -> 240.dp }
    GridImage.BANNER -> when (size) { GridSize.SMALL -> 260.dp; GridSize.MEDIUM -> 330.dp; GridSize.LARGE -> 420.dp }
}

/** Height of a grid tile's picture. */
@Composable
fun LibraryView.pictureHeight(): Dp = when (image) {
    GridImage.POSTER -> tileWidth() * 1.5f
    GridImage.THUMB -> tileWidth() * 9f / 16f
    GridImage.BANNER -> tileWidth() / BANNER_RATIO
}

/** One title in a library grid, in the library's look. */
@Composable
fun GridTile(item: MediaItem, view: LibraryView, images: Images, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    val subtitle = item.year?.toString()
    when (view.image) {
        GridImage.POSTER -> PosterTile(item, images, onClick = onClick, onLongClick = onLongClick, modifier = modifier, width = view.tileWidth(), showTitle = true, subtitle = subtitle)
        GridImage.THUMB -> WideTile(item, images, title = item.name, subtitle = subtitle, onClick = onClick, onLongClick = onLongClick, modifier = modifier, width = view.tileWidth())
        GridImage.BANNER -> BannerTile(item, images, onClick = onClick, onLongClick = onLongClick, modifier = modifier, width = view.tileWidth(), subtitle = subtitle)
    }
}
