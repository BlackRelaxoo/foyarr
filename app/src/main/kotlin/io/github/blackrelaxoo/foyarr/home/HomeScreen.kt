package io.github.blackrelaxoo.foyarr.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.requestFocus
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.BackdropScrims
import io.github.blackrelaxoo.foyarr.common.FilmColour
import io.github.blackrelaxoo.foyarr.common.FilmColours
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.LocalKids
import io.github.blackrelaxoo.foyarr.common.LocalLook
import io.github.blackrelaxoo.foyarr.common.LocalPlaylistPicker
import io.github.blackrelaxoo.foyarr.common.LocalScreenReader
import io.github.blackrelaxoo.foyarr.common.LogoRoom
import io.github.blackrelaxoo.foyarr.common.Logos
import io.github.blackrelaxoo.foyarr.common.Look
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.common.SeenOnly
import io.github.blackrelaxoo.foyarr.common.TRACK
import io.github.blackrelaxoo.foyarr.common.TitleArt
import io.github.blackrelaxoo.foyarr.common.backdropStyle
import io.github.blackrelaxoo.foyarr.common.facts
import io.github.blackrelaxoo.foyarr.common.playlistAction
import io.github.blackrelaxoo.foyarr.common.ratingActions
import io.github.blackrelaxoo.foyarr.common.rememberNoticed
import io.github.blackrelaxoo.foyarr.common.rowTitle
import io.github.blackrelaxoo.foyarr.common.timeLeft
import io.github.blackrelaxoo.foyarr.core.data.home.HomeRow
import io.github.blackrelaxoo.foyarr.core.data.home.HomeState
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrDownload
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrState
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrStatus
import io.github.blackrelaxoo.foyarr.core.designsystem.AlbertSans
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrMotion
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalFocusAway
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberAnimationsEnabled
import io.github.blackrelaxoo.foyarr.rail.BlockRail
import io.github.blackrelaxoo.foyarr.rail.LocalRail
import io.github.blackrelaxoo.foyarr.requests.outsideName
import io.github.blackrelaxoo.foyarr.requests.outsideStatus
import io.github.blackrelaxoo.foyarr.requests.statusText
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Values of designs 07 and 08 (pixels on 1920×1080), halved to dp. */
class HomeLayout(
    val TitleBottom: Dp = 285.dp,
    val RowTitleTop: Dp = 305.dp,
    val TilesTop: Dp = 336.dp,
    val RowPitch: Dp = 200.dp,
    val Wide: DpSize = DpSize(186.dp, 104.5.dp),
    val Poster: DpSize = DpSize(100.dp, 150.dp),
    /** The plot under the title; the kids' profile leaves it out. */
    val plot: Boolean = true,
    /** For a screen reader (docs/AUDIT.md, L17): it reaches only what is visible, so every neighbour of the focused tile is. */
    val reader: Boolean = false,
) {
    val Margin = 48.dp
    val Gap = 14.dp
    val Progress = 3.5.dp
    val ButtonsCenter = 38.dp
    val Description = 420.dp

    /** The row above fades out within [FADE_ABOVE_MS] while moving up by this. */
    val RiseAbove = 25.dp

    /** Room left of each poster of the Top 10 for its large number. */
    val NumberLead = 54.dp

    fun tile(spec: RowSpec): DpSize = if (spec.wide) Wide else Poster

    /** Space in front of each tile of a row: only the Top 10 has some, for its numbers. */
    fun lead(spec: RowSpec): Dp = if (spec is RowSpec.TopTen) NumberLead else 0.dp

    /** From one tile's left edge to the next. */
    fun pitch(spec: RowSpec): Dp = lead(spec) + tile(spec).width + Gap

    /** Tiles that fit completely on a screen [width] wide. */
    fun slots(spec: RowSpec, width: Dp): Int =
        (((width - Margin + Gap) / pitch(spec)).toInt()).coerceAtLeast(1)

    /**
     * The first visible tile of a row, [first] until now, when the focus is on [column]. The frame
     * moves to the last (or first) visible place, then the row moves under it. For a screen reader
     * the row moves one tile earlier, so that there is always a next one to go to.
     */
    fun first(spec: RowSpec, column: Int, first: Int, width: Dp): Int {
        if (reader) {
            val reach = (((width - Margin - lead(spec) - REACHABLE) / pitch(spec)).toInt() + 1).coerceAtLeast(3)
            return first.coerceIn((column - reach + 2).coerceAtLeast(0), (column - 1).coerceAtLeast(0))
        }
        val slots = slots(spec, width)
        return when {
            column < first -> column
            column > first + slots - 1 -> column - slots + 1
            else -> first
        }
    }

    companion object {
        const val FADE_ABOVE_MS = 100
        const val NEXT_ROW_ALPHA = 0.55f

        /** The row above for a screen reader: not to be seen, but there. At 0 it would not be. */
        const val UNSEEN_ALPHA = 0.01f

        /** Screen readers pass over what shows only a sliver. */
        private val REACHABLE = 24.dp

        val Standard = HomeLayout()

        /** The next row's tiles show a little more than their edge. */
        private val StandardRead = HomeLayout(RowPitch = 185.dp, reader = true)

        /** The kids' profile (C4): larger tiles, less text. */
        val Kids = HomeLayout(
            TitleBottom = 215.dp, RowTitleTop = 238.dp, TilesTop = 270.dp, RowPitch = 268.dp,
            Wide = DpSize(300.dp, 169.dp), Poster = DpSize(146.dp, 219.dp), plot = false,
        )

        private val KidsRead = HomeLayout(
            TitleBottom = Kids.TitleBottom, RowTitleTop = Kids.RowTitleTop, TilesTop = Kids.TilesTop, RowPitch = 253.dp,
            Wide = Kids.Wide, Poster = Kids.Poster, plot = false, reader = true,
        )

        val current: HomeLayout @Composable get() = when {
            LocalScreenReader.current -> if (LocalKids.current) KidsRead else StandardRead
            LocalKids.current -> Kids
            else -> Standard
        }
    }
}

/** A button above the title of a curated page, such as "All genres". */
class PageButton(val label: String, val tag: String, val onClick: () -> Unit)

/** What the home screen asks the app to do. */
class HomeActions(
    val play: (MediaItem, fromStart: Boolean) -> Unit = { _, _ -> },
    val details: (MediaItem) -> Unit = {},
    /** Back at the top of the page: home opens the rail, the other pages lead home. */
    val exit: () -> Unit = {},
    val setPlayed: (MediaItem, Boolean) -> Unit = { _, _ -> },
    val setFavorite: (MediaItem, Boolean) -> Unit = { _, _ -> },
    val setLikes: (MediaItem, Boolean?) -> Unit = { _, _ -> },
    val removeFromContinue: (RowSpec, MediaItem) -> Unit = { _, _ -> },
    val focusRow: (Int) -> Unit = {},
    /** "Try again" after nothing could be loaded. */
    val retry: () -> Unit = {},
    /** The first rows with content are on screen (for the speed values in Diagnostics). */
    val shown: () -> Unit = {},
    /** Asks Seerr for a film that is not here yet, from its menu; null where there are none. */
    val request: ((MediaItem) -> Unit)? = null,
    /** Frames drawn while a direction key was held: all, and those that took too long. */
    val frames: (Int, Int) -> Unit = { _, _ -> },
)

/** What a screen reader does with a tile: moves the focus there, chooses it, opens its menu. */
private class TileActions(
    val focus: (RowSpec, Int) -> Boolean,
    val choose: (RowSpec, Int) -> Boolean,
    val menu: (RowSpec, Int) -> Boolean,
    /** Whether the page has the focus at all, and not the rail or a menu. */
    val active: () -> Boolean,
)

/**
 * The home screen of designs 07 and 08. One focusable surface handles the remote itself, so the
 * active row always sits at the same height, rows slide and fade as the brief describes, and a
 * single frame glides between tiles of any size. Only rows near the focus are composed, and only
 * the tiles around the visible ones, so 40 rows of 2,000 titles cost no more than 4.
 *
 * The surface itself has no semantics: it lies over the page, and Android takes everything under a
 * node that says something for covered. The tiles and buttons tell a screen reader which of them
 * has the focus, and take it from there when the screen reader moves by itself.
 */
@Composable
fun HomeScreen(
    state: HomeState,
    navigation: HomeNavigation,
    imageLoader: ImageLoader,
    image: (ImageRef, Int, Int?) -> String?,
    actions: HomeActions,
    reduceMotion: Boolean = false,
    /** Low-power mode was just switched on by itself (W22): true keeps it. */
    lowPowerNote: Boolean = false,
    onLowPower: (keep: Boolean) -> Unit = {},
    /** Draws a silent trailer over the background (N5); null when it is switched off. */
    trailer: (@Composable (MediaItem) -> Unit)? = null,
    overlayOpen: Boolean = false,
    /** The start screen covers the page and says itself that the app is loading. */
    starting: () -> Boolean = { false },
    /** Films and Series use the same screen with their own rows and buttons. */
    scope: PageScope = PageScope.HOME,
    pageButtons: List<PageButton> = emptyList(),
    emptyText: String? = null,
    /** Why nothing could be loaded, where it is not Jellyfin. */
    failedText: String? = null,
    /** The page's name, said by a screen reader when it opens; not shown. */
    title: String? = null,
    tag: String = if (scope.isHome) "home" else "page-${scope.key}",
) {
    val rows = state.rows
    val layout = HomeLayout.current
    PageLoading(state.placeholder, starting)
    // Nothing could be loaded: "Try again" joins the page's buttons and takes the focus.
    val retryLabel = stringResource(R.string.home_retry)
    val buttons = if (state.failed) pageButtons + PageButton(retryLabel, "home-retry", actions.retry) else pageButtons
    val animate = rememberAnimationsEnabled() && !reduceMotion
    val look = LocalLook.current
    val focus = remember { FocusRequester() }
    var menuFor by remember { mutableStateOf<Pair<RowSpec, MediaItem>?>(null) }
    var okHeld by remember { mutableStateOf(false) }
    var okDown by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    val rail = LocalRail.current
    val away = LocalFocusAway.current
    var surfaceFocused by remember { mutableStateOf(false) }
    val picking = LocalPlaylistPicker.current?.item != null
    val uncovered = rememberNoticed(menuFor == null && !lowPowerNote && !overlayOpen && !picking)
    val buttonBounds = remember(buttons.size) { mutableStateListOf<Rect?>().apply { repeat(buttons.size) { add(null) } } }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val context = LocalContext.current

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(FoyarrColors.Background)
            .onGloballyPositioned { origin = it.positionInRoot() }
            .then(if (title != null) Modifier.semantics { paneTitle = title } else Modifier)
            .testTag(tag),
    ) {
        val width = maxWidth
        val density = LocalDensity.current
        LaunchedEffect(rows.isEmpty() && !state.placeholder) { if (rows.isEmpty() && !state.placeholder && buttons.isNotEmpty()) navigation.inButtons = true }
        LaunchedEffect(state.failed) {
            if (state.failed) {
                navigation.inButtons = true
                navigation.buttonIndex = buttons.size - 1
            } else if (navigation.inButtons && navigation.buttonIndex >= buttons.size) {
                navigation.buttonIndex = 0
                navigation.inButtons = buttons.isNotEmpty() && rows.isEmpty()
            }
        }
        val activeRow = navigation.row.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        val active = rows.getOrNull(activeRow)
        fun column(row: HomeRow) = navigation.column(row.spec.key).coerceIn(0, (row.items.size - 1).coerceAtLeast(0))
        fun first(row: HomeRow) = layout.first(row.spec, column(row), navigation.first(row.spec.key), width)
        val focused: MediaItem? = active?.let { row -> row.items.getOrNull(column(row)) }

        // The same as the keys do, for a screen reader.
        val now = rememberUpdatedState(PageNow(rows, buttons, actions))
        val tiles = remember(navigation, layout, width, rail, away, uncovered) {
            fun go(spec: RowSpec, index: Int): Boolean {
                val row = now.value.rows.indexOfFirst { it.spec.key == spec.key }.takeIf { it >= 0 } ?: return false
                rail.close()
                navigation.inButtons = false
                navigation.show(layout, spec, index, width)
                navigation.row = row
                return runCatching { focus.requestFocus() }.isSuccess
            }
            TileActions(
                focus = ::go,
                choose = { spec, index -> go(spec, index) && select(now.value.rows, navigation, now.value.actions, now.value.buttons) },
                menu = { spec, index ->
                    if (go(spec, index)) longPress(now.value.rows, navigation)?.let { menuFor = it }
                    menuFor != null
                },
                active = { surfaceFocused && !away() && uncovered() },
            )
        }

        // The title block and background follow the focus once it rests.
        val ahead = rememberCoroutineScope()
        val tinted = look.colour && !LocalKids.current
        var shown by remember { mutableStateOf(focused) }
        LaunchedEffect(focused?.id, focused) {
            if (focused == null) return@LaunchedEffect
            if (shown?.id == focused.id) {
                shown = focused
                return@LaunchedEffect
            }
            if (shown != null) delay(FoyarrMotion.BACKGROUND_FOCUS_DELAY_MS)
            shown = focused
            // Neighbours in all four directions, so their pictures are ready when the focus moves.
            val neighbours = buildList {
                active?.items?.getOrNull(column(active) - 1)?.let(::add)
                active?.items?.getOrNull(column(active) + 1)?.let(::add)
                rows.getOrNull(activeRow - 1)?.let { row -> row.items.getOrNull(column(row))?.let(::add) }
                rows.getOrNull(activeRow + 1)?.let { row -> row.items.getOrNull(column(row))?.let(::add) }
            }
            neighbours.forEach { item ->
                item.backdrop?.takeIf { look.shown }?.let { image(it, look.width(backdropWidth(density, width)), null) }?.let { url ->
                    // Goes on loading when the focus moves on, for the title it moves to.
                    val picture = imageLoader.enqueue(ImageRequest.Builder(context).data(url).build()).job
                    if (tinted) ahead.launch { if (picture.await() is SuccessResult) FilmColours.load(context, imageLoader, url) }
                }
                logoUrl(item, density, image)?.let { url -> ahead.launch { Logos.load(context, imageLoader, url) } }
            }
        }

        // Background, then the scrims that keep text readable.
        var loaded by remember { mutableStateOf<String?>(null) }
        Crossfade(
            targetState = shown,
            animationSpec = if (animate) tween(FoyarrMotion.BACKGROUND_CROSSFADE_MS, easing = FoyarrMotion.Standard) else tween(SHORT_FADE_MS),
            label = "home-background",
        ) { item ->
            val url = item?.backdrop?.takeIf { look.shown }?.let { image(it, look.width(backdropWidth(density, width)), null) }
            if (url != null) {
                AsyncImage(
                    model = url,
                    imageLoader = imageLoader,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopEnd,
                    onState = { if (it is AsyncImagePainter.State.Success || it is AsyncImagePainter.State.Error) loaded = url },
                    modifier = Modifier.fillMaxSize().backdropStyle(look).testTag("home-backdrop"),
                )
            }
        }
        // Only while the focus rests on the title and nothing is open above it.
        if (trailer != null && focused != null && look.shown && !navigation.inButtons && menuFor == null && !lowPowerNote && !overlayOpen && !away()) {
            key(focused.id) { trailer(focused) }
        }
        BackdropScrims(look) {
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.85f), 0.5f to Color.Black.copy(alpha = 0.35f), 0.8f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 0.62f to Color.Black.copy(alpha = 0.75f), 1f to Color.Black)))
        }
        // Without background pictures a small one is enough for the colour.
        val colourOf = shown?.backdrop?.let { image(it, if (look.shown) look.width(backdropWidth(density, width)) else Look.SOFT_WIDTH, null) }
        FilmColour(colourOf, imageLoader, ready = !look.shown || loaded == colourOf, reduceMotion)

        // The title block, bottom edge at 570 px.
        Crossfade(
            targetState = shown,
            animationSpec = if (animate) tween(FoyarrMotion.BACKGROUND_CROSSFADE_MS, easing = FoyarrMotion.Standard) else tween(SHORT_FADE_MS),
            label = "home-title",
            modifier = Modifier.fillMaxWidth().height(layout.TitleBottom),
        ) { item ->
            if (item != null) TitleBlock(item, imageLoader, image)
        }

        // The page's buttons: visible in the first row, fading out further down.
        val buttonsAlpha by animateFloatAsState(
            if (navigation.inButtons || activeRow == 0) 1f else 0f,
            animationSpec = if (animate) tween(FoyarrMotion.FADE_MS) else tween(SHORT_FADE_MS),
            label = "buttons",
        )
        // New episodes of followed series, a quiet note beside the page's buttons (IDEAS N10).
        val newSeries = if (scope.isHome) rows.firstOrNull { it.spec == RowSpec.NewForYou }?.items.orEmpty() else emptyList()
        val note = when (newSeries.size) {
            0 -> null
            1 -> stringResource(R.string.home_new_episodes_one, newSeries[0].name)
            2 -> stringResource(R.string.home_new_episodes_two, newSeries[0].name, newSeries[1].name)
            else -> pluralStringResource(R.plurals.home_new_episodes_more, newSeries.size - 1, newSeries[0].name, newSeries.size - 1)
        }
        if (buttons.isNotEmpty() || note != null) {
            PageButtons(
                buttons, note, Modifier.graphicsLayer { alpha = buttonsAlpha },
                focused = { navigation.inButtons && navigation.buttonIndex == it && tiles.active() },
                onFocus = { index ->
                    rail.close()
                    navigation.buttonIndex = index
                    navigation.inButtons = true
                    runCatching { focus.requestFocus() }
                },
            ) { index, bounds -> if (index < buttonBounds.size) buttonBounds[index] = bounds }
        }

        if (rows.isEmpty() && !state.placeholder) {
            Text(
                if (state.failed) failedText ?: stringResource(R.string.home_failed) else emptyText ?: stringResource(R.string.home_empty),
                style = FoyarrType.Body,
                color = FoyarrColors.TextSecondary,
                // The failure note sits right under its "Try again" button.
                modifier = Modifier
                    .padding(start = layout.Margin, top = if (state.failed) layout.ButtonsCenter + 40.dp else layout.RowTitleTop)
                    .widthIn(max = 520.dp)
                    .testTag(if (state.failed) "home-failed" else "home-empty"),
            )
        }

        // Rows near the focus: the one above (fading out), the active one, the next at 55 %.
        rows.forEachIndexed { index, row ->
            val rel = index - activeRow
            if (rel in -2..2) {
                key(row.spec.key) {
                    HomeRowView(
                        row = row,
                        rel = rel,
                        column = column(row),
                        first = first(row),
                        focused = !navigation.inButtons && rel == 0 && menuFor == null,
                        placeholder = state.placeholder,
                        animate = animate,
                        imageLoader = imageLoader,
                        image = image,
                        scope = scope,
                        actions = tiles,
                    )
                }
            }
        }

        // The one focus frame of the screen.
        val frameTarget: Rect? = when {
            menuFor != null -> null
            navigation.inButtons -> buttonBounds.getOrNull(navigation.buttonIndex)?.translate(-origin)
            active != null && active.items.isNotEmpty() -> with(density) {
                val tile = layout.tile(active.spec)
                val x = layout.Margin + layout.pitch(active.spec) * (column(active) - first(active)) + layout.lead(active.spec)
                Rect(x.toPx(), layout.TilesTop.toPx(), (x + tile.width).toPx(), (layout.TilesTop + tile.height).toPx())
            }
            else -> null
        }
        if (!away()) FocusFrame(frameTarget, animate, if (navigation.inButtons) 6.dp else FoyarrDimens.TileRadius)

        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(focus)
                .onKeyEvent { event ->
                    val native = event.nativeKeyEvent
                    val down = event.type == KeyEventType.KeyDown
                    when (event.key) {
                        Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> {
                            if (down) {
                                holding = native.repeatCount > 0
                                val fresh = native.repeatCount == 0
                                if (!move(event.key, rows, navigation, layout, width, actions, buttons.size) && event.key == Key.DirectionLeft && fresh) rail.open()
                            } else {
                                holding = false
                            }
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (down) {
                                if (native.repeatCount == 0) {
                                    okDown = true
                                    okHeld = false
                                } else if (!okHeld && okDown) {
                                    okHeld = true
                                    longPress(rows, navigation)?.let { menuFor = it }
                                }
                            } else if (okDown) {
                                okDown = false
                                if (!okHeld && !select(rows, navigation, actions, buttons)) rail.open()
                                okHeld = false
                            }
                            true
                        }
                        else -> false
                    }
                }
                .onFocusChanged { surfaceFocused = it.isFocused }
                // Not focusable(): that has semantics and would cover the page for a screen reader.
                .focusTarget(),
        )

        if (lowPowerNote && menuFor == null) {
            BlockRail()
            LowPowerNote(onLowPower)
        }
    }

    // Back through the dispatcher: on Android 16 the key itself no longer reaches the app.
    BackHandler(enabled = menuFor == null && !overlayOpen && !lowPowerNote) { back(navigation, actions) }

    BackHandler(enabled = lowPowerNote) { onLowPower(true) }

    menuFor?.let { (spec, item) ->
        ItemMenu(title = item.shownTitle, actions = menuActions(spec, item, actions), onDismiss = { menuFor = null })
    }

    // Focus back on the surface whenever no overlay holds it.
    LaunchedEffect(menuFor, lowPowerNote, overlayOpen, picking) {
        if (menuFor == null && !lowPowerNote && !overlayOpen && !picking) {
            withFrameNanos {}
            runCatching { focus.requestFocus() }
        }
    }

    // Speed: the first content on screen, and frame times while a direction key is held.
    LaunchedEffect(Unit) {
        snapshotFlow { !state.placeholder }.distinctUntilChanged().collect { ready ->
            if (ready) {
                withFrameNanos {}
                actions.shown()
            }
        }
    }
    val view = LocalView.current
    LaunchedEffect(holding) {
        if (!holding) return@LaunchedEffect
        val refresh = view.display?.refreshRate?.takeIf { it > 1f } ?: 60f
        val slowNanos = (1_000_000_000f / refresh * 1.5f).toLong()
        var last = withFrameNanos { it }
        var all = 0
        var slow = 0
        try {
            while (true) {
                val now = withFrameNanos { it }
                all++
                if (now - last > slowNanos) slow++
                last = now
            }
        } finally {
            actions.frames(all, slow)
        }
    }
    // The section on screen was chosen again in the rail: back to the top.
    LaunchedEffect(Unit) {
        snapshotFlow { rail.toTop }.drop(1).collect {
            navigation.inButtons = rows.isEmpty() && buttons.isNotEmpty()
            navigation.row = 0
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { navigation.row }.collect { actions.focusRow(it) }
    }
}

/** What the page shows now, for actions that outlive one composition. */
private class PageNow(val rows: List<HomeRow>, val buttons: List<PageButton>, val actions: HomeActions)

/** By itself, like the start screen: [starting] ends just when the rows come and there is enough to do. */
@Composable
private fun PageLoading(placeholder: Boolean, starting: () -> Boolean) = Loading(placeholder && !starting())

private const val SHORT_FADE_MS = 150

private fun logoUrl(item: MediaItem, density: Density, image: (ImageRef, Int, Int?) -> String?): String? =
    item.logo?.let { ref -> LogoRoom.Large.request(density).let { image(ref, it.width, it.height) } }

private fun backdropWidth(density: Density, width: Dp) = with(density) { width.roundToPx() }

/** About the focused title. A screen reader hears it from the tile, so it does not stop here on its way up. */
@Composable
private fun TitleBlock(item: MediaItem, imageLoader: ImageLoader, image: (ImageRef, Int, Int?) -> String?) {
    val layout = HomeLayout.current
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.align(Alignment.BottomStart).padding(start = layout.Margin).testTag("home-title-block")) {
            val title = item.shownTitle
            TitleArt(title, logoUrl(item, density, image), imageLoader, LogoRoom.Large, SeenOnly, tag = "home-logo") {
                Text(
                    title,
                    style = FoyarrType.ScreenTitle.copy(fontFamily = AlbertSans, fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 50.sp, letterSpacing = (-0.5).sp),
                    color = FoyarrColors.Text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 700.dp).testTag("home-title").then(SeenOnly),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.testTag("home-facts")) {
                facts(item).forEach { Text(it, style = FoyarrType.Body, color = FoyarrColors.TextSecondary, maxLines = 1, modifier = SeenOnly) }
            }
            item.overview?.takeIf { layout.plot && it.isNotBlank() }?.let { overview ->
                Spacer(Modifier.height(10.dp))
                Text(
                    overview,
                    style = FoyarrType.Body,
                    color = FoyarrColors.TextSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(layout.Description).testTag("home-description").then(SeenOnly),
                )
            }
        }
    }
}

/** The page's buttons at the top, drawn only: the screen's one surface moves the focus over them. */
@Composable
private fun PageButtons(
    buttons: List<PageButton>,
    note: String?,
    modifier: Modifier,
    focused: (Int) -> Boolean,
    onFocus: (Int) -> Unit,
    onBounds: (Int, Rect) -> Unit,
) {
    val layout = HomeLayout.current
    Row(
        modifier.padding(start = layout.Margin, top = layout.ButtonsCenter - 15.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        buttons.forEachIndexed { index, button ->
            val noticed = rememberNoticed()
            Box(
                Modifier
                    .onGloballyPositioned { onBounds(index, it.boundsInRoot()) }
                    .height(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(FoyarrColors.SecondaryButton)
                    .padding(horizontal = 14.dp)
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        this.focused = focused(index) && noticed()
                        requestFocus { onFocus(index); true }
                        onClick { onFocus(index); button.onClick(); true }
                    }
                    .testTag(button.tag),
                contentAlignment = Alignment.Center,
            ) {
                Text(button.label, style = FoyarrType.Button, color = FoyarrColors.Text)
            }
        }
        if (note != null) {
            Text(
                note,
                style = FoyarrType.Small.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                color = FoyarrColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = if (buttons.isEmpty()) 0.dp else 10.dp).widthIn(max = 520.dp).testTag("new-episodes-note"),
            )
        }
    }
}

@Composable
private fun HomeRowView(
    row: HomeRow,
    rel: Int,
    column: Int,
    first: Int,
    focused: Boolean,
    placeholder: Boolean,
    animate: Boolean,
    imageLoader: ImageLoader,
    image: (ImageRef, Int, Int?) -> String?,
    scope: PageScope,
    actions: TileActions,
) {
    val layout = HomeLayout.current
    val density = LocalDensity.current
    val targetY = when {
        rel < 0 && !layout.reader -> -layout.RiseAbove
        else -> layout.RowPitch * rel
    }
    val targetAlpha = when (rel) {
        0 -> 1f
        1 -> HomeLayout.NEXT_ROW_ALPHA
        -1 -> if (layout.reader) HomeLayout.UNSEEN_ALPHA else 0f
        else -> 0f
    }
    val spec = if (!animate) tween<Float>(0) else tween(FoyarrMotion.SLIDE_MS, easing = FoyarrMotion.Standard)
    val y by animateFloatAsState(with(density) { targetY.toPx() }, if (rel < 0 && animate) tween(HomeLayout.FADE_ABOVE_MS) else spec, label = "row-y")
    val alpha by animateFloatAsState(
        targetAlpha,
        when {
            rel < 0 -> tween(HomeLayout.FADE_ABOVE_MS)
            animate -> tween(FoyarrMotion.SLIDE_MS, easing = FoyarrMotion.Standard)
            else -> tween(SHORT_FADE_MS)
        },
        label = "row-alpha",
    )
    val pitch = with(density) { layout.pitch(row.spec).toPx() }
    val now = remember { System.currentTimeMillis() }
    val scroll = remember { Animatable(first.toFloat()) }
    LaunchedEffect(first) {
        if (animate) scroll.animateTo(first.toFloat(), tween(FoyarrMotion.SLIDE_MS, easing = FoyarrMotion.Standard)) else scroll.snapTo(first.toFloat())
    }
    Box(
        Modifier
            .fillMaxWidth()
            .offset(y = layout.RowTitleTop)
            .graphicsLayer {
                translationY = y
                this.alpha = alpha
            }
            .testTag("row-${row.spec.key}"),
    ) {
        if (!placeholder) {
            Text(
                rowTitle(row.spec, scope),
                style = FoyarrType.RowTitle,
                color = FoyarrColors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // A screen reader hears it with each tile, and needs no stop between the rows.
                modifier = Modifier.padding(start = layout.Margin).testTag("row-title").then(SeenOnly),
            )
        }
        val count = if (placeholder) 10 else row.items.size
        val from = (first - 2).coerceAtLeast(0)
        val until = (first + 12).coerceAtMost(count)
        for (index in from until until) {
            val item = row.items.getOrNull(index)
            key(item?.id ?: "placeholder-$index") {
                Box(
                    Modifier
                        .offset(x = layout.Margin, y = layout.TilesTop - layout.RowTitleTop)
                        .graphicsLayer { translationX = (index - scroll.value) * pitch },
                ) {
                    if (row.spec is RowSpec.TopTen && item != null) TopTenNumber(index + 1)
                    Box(Modifier.offset(x = layout.lead(row.spec))) {
                        val timeline = if (item != null) timelineLabel(row, index, now) else null
                        Tile(
                            row.spec, item, index, focused && index == column, imageLoader, image, actions,
                            timeline = timeline,
                            near = rel in -1..1,
                            standsForRow = if (!layout.reader || rel == 0) null else index == column,
                            left = layout.lead(row.spec) + layout.pitch(row.spec) * (index - first),
                            // Only a screen reader needs the long text; without one the rows do no more work than before.
                            spoken = if (layout.reader && item != null) spoken(row, item, index, scope, timeline) else item?.name,
                        )
                    }
                }
            }
        }
    }
}

/** The Top 10's large outlined number, left of the poster and partly behind it (IDEAS N2). */
@Composable
private fun TopTenNumber(rank: Int) {
    val layout = HomeLayout.current
    Box(Modifier.size(layout.NumberLead + 18.dp, layout.Poster.height), contentAlignment = Alignment.BottomStart) {
        Text(
            rank.toString(),
            style = FoyarrType.ScreenTitle.copy(
                fontSize = 112.sp,
                lineHeight = 112.sp,
                letterSpacing = (-8).sp,
                fontWeight = FontWeight.Bold,
                drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(width = 5f, join = androidx.compose.ui.graphics.StrokeJoin.Round),
            ),
            color = FoyarrColors.TextSecondary,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.offset(x = (-4).dp, y = 18.dp).testTag("rank-$rank").then(SeenOnly),
        )
    }
}

/** "Today", "Yesterday", "This week", "This month" under the first tile of each group of a Recently added row (IDEAS N7). */
@Composable
private fun timelineLabel(row: HomeRow, index: Int, now: Long): String? {
    if (row.spec != RowSpec.RecentFilms && row.spec != RowSpec.RecentSeries) return null
    fun group(item: MediaItem?) = item?.let { (it.lastAddedMs ?: it.dateCreatedMs)?.let { ms -> AddedWhen.of(ms, now) } }
    val here = group(row.items.getOrNull(index)) ?: return null
    if (index > 0 && group(row.items.getOrNull(index - 1)) == here) return null
    return when (here) {
        AddedWhen.TODAY -> stringResource(R.string.added_today)
        AddedWhen.YESTERDAY -> stringResource(R.string.added_yesterday)
        AddedWhen.THIS_WEEK -> stringResource(R.string.added_this_week)
        AddedWhen.THIS_MONTH -> stringResource(R.string.added_this_month)
        AddedWhen.EARLIER -> stringResource(R.string.added_earlier)
    }
}

/** When a title was added, as the timeline groups it. */
enum class AddedWhen {
    TODAY, YESTERDAY, THIS_WEEK, THIS_MONTH, EARLIER;

    companion object {
        fun of(ms: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): AddedWhen {
            val day = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
            val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val days = java.time.temporal.ChronoUnit.DAYS.between(day, today)
            return when {
                days <= 0 -> TODAY
                days == 1L -> YESTERDAY
                days < 7 -> THIS_WEEK
                days < 31 -> THIS_MONTH
                else -> EARLIER
            }
        }
    }
}

/** Moves what follows sideways without telling the parent. */
private fun Modifier.shifted(by: Density.() -> Int): Modifier = layout { measurable, constraints ->
    val content = measurable.measure(constraints)
    layout(content.width, content.height) { content.place(by(), 0) }
}

/** The title on a tile: an episode goes by its series. */
private val MediaItem.shownTitle: String @Composable get() = if (kind == ItemKind.EPISODE) seriesName ?: name else if (outside != null) outsideName(this) else name

/** The line under a wide tile: what became of a request, or what is left of a film. */
@Composable
private fun secondLine(item: MediaItem): String = item.outside?.let { outsideStatus(it) } ?: timeLeft(item)

/** What a screen reader says: what a person sees of the title, then the row and the place in it. */
@Composable
private fun spoken(row: HomeRow, item: MediaItem, index: Int, scope: PageScope, timeline: String?): String {
    val about = if (row.spec.wide) listOf(secondLine(item)) else facts(item)
    val place = stringResource(R.string.tile_position, rowTitle(row.spec, scope), index + 1, row.items.size)
    return (listOf(item.shownTitle) + about + listOfNotNull(timeline ?: newEpisodes(row.spec, item), place)).joinToString(", ")
}

/** "3 new episodes" on a tile of the row for them (N10). */
@Composable
private fun newEpisodes(spec: RowSpec, item: MediaItem?): String? =
    item?.unplayedCount?.takeIf { spec == RowSpec.NewForYou && it > 0 }?.let { pluralStringResource(R.plurals.new_episodes, it, it) }

@Composable
private fun Tile(
    spec: RowSpec,
    item: MediaItem?,
    index: Int,
    focused: Boolean,
    imageLoader: ImageLoader,
    image: (ImageRef, Int, Int?) -> String?,
    actions: TileActions,
    timeline: String? = null,
    /** In the focused row or one of its neighbours; the others are not to be seen. */
    near: Boolean = true,
    /**
     * For a screen reader, in the rows above and below: whether this is the tile the arrow keys would
     * go to. Only that one can be reached, and it is as wide as its row, so it is always straight
     * above or below, and never to the left or right of a title. Null in the focused row.
     */
    standsForRow: Boolean? = null,
    /** From the row's first place to this one. */
    left: Dp = 0.dp,
    spoken: String? = null,
) {
    val density = LocalDensity.current
    val layout = HomeLayout.current
    val size = layout.tile(spec)
    val shape = RoundedCornerShape(FoyarrDimens.TileRadius)
    val ref = if (spec.wide) item?.wide else item?.poster
    val url = ref?.let { image(it, with(density) { size.width.roundToPx() }, with(density) { size.height.roundToPx() }) }
    val access = if (item == null) {
        Modifier.testTag("tile-placeholder")
    } else {
        val noticed = rememberNoticed(near)
        // "Press select to play."
        val choose = if (!layout.reader) null else stringResource(if (!spec.playsOnOk || !item.playable) R.string.action_details else if (item.resumable) R.string.action_resume else R.string.action_play)
        Modifier.testTag("tile-${item.name}").semantics {
            if (standsForRow == false) hideFromAccessibility()
            contentDescription = spoken ?: item.name
            this.focused = focused && noticed() && actions.active()
            requestFocus { actions.focus(spec, index) }
            onClick(choose) { actions.choose(spec, index) }
            onLongClick { actions.menu(spec, index) }
        }
    }
    val whole = standsForRow == true
    val place = if (!layout.reader) access else Modifier.shifted { if (whole) -left.roundToPx() else 0 }.then(access).layout { measurable, constraints ->
        val tile = measurable.measure(constraints)
        val row = whole && constraints.hasBoundedWidth
        layout(if (row) constraints.maxWidth - layout.Margin.roundToPx() else tile.width, tile.height) { tile.place(if (row) left.roundToPx() else 0, 0) }
    }
    Column(place.width(size.width)) {
        Box(Modifier.size(size).clip(shape).background(FoyarrColors.PinKey)) {
            var broken by remember(url) { mutableStateOf(false) }
            if (url != null && !broken) {
                AsyncImage(url, contentDescription = null, imageLoader = imageLoader, contentScale = ContentScale.Crop, onError = { broken = item?.outside != null }, modifier = Modifier.fillMaxSize())
            } else if (item != null) {
                // No artwork: the title on the dark tile, so nothing is blank.
                Text(
                    item.shownTitle,
                    style = FoyarrType.Small.copy(hyphens = Hyphens.Auto),
                    color = FoyarrColors.TextSecondary,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(8.dp).then(SeenOnly),
                )
            }
            // The timeline's group on the first poster of each group (N7), or the count of new episodes (N10).
            // On a poster from Seerr, whether it is here or was asked for (S5).
            val status = item?.outside?.takeIf { !spec.wide }?.let { statusText(it.status) }
            val badge = timeline ?: newEpisodes(spec, item) ?: status
            val quiet = timeline != null || status != null
            if (badge != null) {
                Text(
                    badge,
                    style = FoyarrType.Small.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = if (quiet) FoyarrColors.Text else FoyarrColors.OnAccent,
                    maxLines = 1,
                    modifier = Modifier
                        .then(SeenOnly)
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .background(if (quiet) Color.Black.copy(alpha = 0.72f) else LocalAccent.current, RoundedCornerShape(3.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag(if (timeline != null) "timeline-label" else if (status != null) "outside-badge" else "new-episodes-badge"),
                )
            }
            val progress = item?.let { downloaded(it) ?: it.progress.takeIf { _ -> item.positionTicks > 0 } }
            if (progress != null && spec.wide) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(layout.Progress).background(TRACK)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(LocalAccent.current).testTag("progress"))
                }
            }
        }
        if (spec.wide && item != null) {
            Spacer(Modifier.height(8.dp))
            Text(item.shownTitle, style = FoyarrType.Body.copy(fontSize = 12.sp), color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = SeenOnly)
            Text(secondLine(item), style = FoyarrType.Small.copy(fontSize = 10.5.sp), color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = SeenOnly)
        }
    }
}

/** The single white frame, gliding and changing size between tiles. Tiles never scale. */
@Composable
private fun FocusFrame(target: Rect?, animate: Boolean, radius: Dp) {
    val left = remember { Animatable(0f) }
    val top = remember { Animatable(0f) }
    val right = remember { Animatable(0f) }
    val bottom = remember { Animatable(0f) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(target) {
        if (target == null) {
            visible = false
            return@LaunchedEffect
        }
        val glide = animate && visible
        visible = true
        coroutineScope {
            listOf(left to target.left, top to target.top, right to target.right, bottom to target.bottom).forEach { (value, to) ->
                launch { if (glide) value.animateTo(to, tween(FoyarrMotion.FOCUS_FRAME_MS, easing = FoyarrMotion.Standard)) else value.snapTo(to) }
            }
        }
    }
    if (!visible) return
    val density = LocalDensity.current
    Canvas(Modifier.fillMaxSize().testTag("focus-frame")) {
        val outset = with(density) { FoyarrDimens.FocusFrameOutset.toPx() }
        val stroke = with(density) { FoyarrDimens.FocusFrameWidth.toPx() }
        val half = stroke / 2
        drawRoundRect(
            color = FoyarrColors.FocusFrame,
            topLeft = Offset(left.value - outset + half, top.value - outset + half),
            size = Size(right.value - left.value + 2 * outset - stroke, bottom.value - top.value + 2 * outset - stroke),
            cornerRadius = CornerRadius(with(density) { (radius + FoyarrDimens.FocusFrameOutset).toPx() }),
            style = Stroke(stroke),
        )
    }
}

@Composable
private fun LowPowerNote(onAnswer: (Boolean) -> Unit) {
    val first = remember { FocusRequester() }
    val note = stringResource(R.string.low_power_note)
    // The pane covers the page for a screen reader, as it does for the eye.
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).semantics { paneTitle = note }.testTag("low-power-note")) {
        FocusFrameHost(
            Modifier
                .align(Alignment.Center)
                .width(420.dp)
                .background(FoyarrColors.PinKey, RoundedCornerShape(8.dp))
                .padding(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(note, style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.heightIn(min = 40.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FoyarrButton(stringResource(R.string.low_power_keep), { onAnswer(true) }, Modifier.focusRequester(first).testTag("low-power-keep"))
                    FoyarrButton(stringResource(R.string.low_power_undo), { onAnswer(false) }, primary = false, modifier = Modifier.testTag("low-power-undo"))
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        runCatching { first.requestFocus() }
    }
}

/** How far the download of a request is, for the bar on its tile (S1). */
private fun downloaded(item: MediaItem): Float? =
    item.outside?.takeIf { it.state == SeerrState.DOWNLOADING }?.download?.takeIf { it.status != SeerrDownload.Status.QUEUED }?.let { it.percent / 100f }

@Composable
private fun menuActions(spec: RowSpec, item: MediaItem, actions: HomeActions): List<MenuAction> = buildList {
    item.outside?.let { outside ->
        // A series is asked for on its page, where its seasons are.
        val request = actions.request
        if (request != null && outside.kind == SeerrKind.FILM && outside.status == SeerrStatus.NONE) add(MenuAction(stringResource(R.string.request_action), "menu-request") { request(item) })
        add(MenuAction(stringResource(R.string.action_details), "menu-details") { actions.details(item) })
        return@buildList
    }
    if (item.kind == ItemKind.CHANNEL) {
        add(MenuAction(stringResource(R.string.live_watch_channel), "menu-details") { actions.details(item) })
        return@buildList
    }
    if (item.playable) {
        add(MenuAction(stringResource(if (item.resumable) R.string.action_resume else R.string.action_play), "menu-play") { actions.play(item, false) })
    }
    add(MenuAction(stringResource(R.string.action_details), "menu-details") { actions.details(item) })
    if (item.resumable) add(MenuAction(stringResource(R.string.action_start_over), "menu-start-over") { actions.play(item, true) })
    if (item.kind != ItemKind.BOX_SET) {
        add(
            MenuAction(stringResource(if (item.played) R.string.action_mark_unwatched else R.string.action_mark_watched), "menu-watched") {
                actions.setPlayed(item, !item.played)
            },
        )
    }
    add(
        MenuAction(stringResource(if (item.favorite) R.string.action_remove_from_list else R.string.action_add_to_list), "menu-list") {
            actions.setFavorite(item, !item.favorite)
        },
    )
    playlistAction(item)?.let(::add)
    addAll(ratingActions(item, actions.setLikes))
    if (spec == RowSpec.ContinueWatching || spec == RowSpec.StartedAndForgotten) {
        add(MenuAction(stringResource(R.string.action_remove_from_continue), "menu-remove-continue") { actions.removeFromContinue(spec, item) })
    }
}

/** Puts the row's focus on [column] and moves the row so that it is visible. */
private fun HomeNavigation.show(layout: HomeLayout, spec: RowSpec, column: Int, width: Dp) {
    columns[spec.key] = column
    firsts[spec.key] = layout.first(spec, column, first(spec.key), width)
}

/** False when the key leads nowhere: past the first item on the left, or an empty page. */
private fun move(key: Key, rows: List<HomeRow>, navigation: HomeNavigation, layout: HomeLayout, width: Dp, actions: HomeActions, buttons: Int): Boolean {
    if (navigation.inButtons) {
        when (key) {
            Key.DirectionLeft -> {
                if (navigation.buttonIndex == 0) return false
                navigation.buttonIndex--
            }
            Key.DirectionRight -> navigation.buttonIndex = (navigation.buttonIndex + 1).coerceAtMost(buttons - 1)
            Key.DirectionDown -> if (rows.any { it.items.isNotEmpty() }) {
                navigation.inButtons = false
                navigation.row = 0
            }
        }
        return true
    }
    val index = navigation.row.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
    val row = rows.getOrNull(index)
    if (row == null) {
        if (key == Key.DirectionUp && buttons > 0) navigation.inButtons = true
        return key != Key.DirectionLeft
    }
    when (key) {
        Key.DirectionUp -> if (index > 0) {
            navigation.row = index - 1
        } else if (buttons > 0) {
            navigation.inButtons = true
        }
        Key.DirectionDown -> if (index < rows.size - 1) navigation.row = index + 1
        Key.DirectionLeft, Key.DirectionRight -> {
            val column = navigation.column(row.spec.key)
            if (key == Key.DirectionLeft && column == 0) return false
            val next = (column + if (key == Key.DirectionRight) 1 else -1).coerceIn(0, (row.items.size - 1).coerceAtLeast(0))
            navigation.show(layout, row.spec, next, width)
        }
    }
    actions.focusRow(navigation.row)
    return true
}

/** False when there is nothing to choose: an empty page. */
private fun select(rows: List<HomeRow>, navigation: HomeNavigation, actions: HomeActions, buttons: List<PageButton>): Boolean {
    if (navigation.inButtons) {
        buttons.getOrNull(navigation.buttonIndex)?.onClick?.invoke()
        return true
    }
    if (rows.isEmpty()) return false
    val row = rows.getOrNull(navigation.row) ?: return true
    val item = row.items.getOrNull(navigation.column(row.spec.key)) ?: return true
    if (row.spec.playsOnOk && item.playable) actions.play(item, false) else actions.details(item)
    return true
}

private fun longPress(rows: List<HomeRow>, navigation: HomeNavigation): Pair<RowSpec, MediaItem>? {
    if (navigation.inButtons) return null
    val row = rows.getOrNull(navigation.row) ?: return null
    val item = row.items.getOrNull(navigation.column(row.spec.key)) ?: return null
    return row.spec to item
}

/** Back: to the first row, then away (home: out of the app, once asked; other pages: to the home screen). */
private fun back(navigation: HomeNavigation, actions: HomeActions) {
    if (!navigation.inButtons && navigation.row > 0) navigation.row = 0 else actions.exit()
}
