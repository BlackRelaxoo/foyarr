package io.github.blackrelaxoo.foyarr.rail

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.focused
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.SeenOnly
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrMotion
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalFocusAway
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalLeftEdge
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberAnimationsEnabled

/** The places the navigation rail leads to, from the top; Settings and the profile sit at the bottom. */
enum class RailEntry(@param:StringRes val label: Int, val bottom: Boolean = false) {
    HOME(R.string.nav_home),
    FILMS(R.string.nav_films),
    SERIES(R.string.nav_series),
    LIVE_TV(R.string.live_title),
    MUSIC(R.string.music_title),
    PHOTOS(R.string.photos_title),
    MY_LIST(R.string.nav_my_list),
    MY_MEDIA(R.string.panel_my_media),
    SEARCH(R.string.nav_search),
    UPDATE(R.string.nav_update, bottom = true),

    /** Not a place: the menu of the group this TV watches with. */
    TOGETHER(R.string.nav_together, bottom = true),
    SETTINGS(R.string.panel_settings, bottom = true),
    PROFILE(R.string.panel_switch_profile, bottom = true),
    ;

    val tag: String get() = "rail-" + name.lowercase().replace('_', '-')

    companion object {
        /** What every server has. */
        val STANDARD = entries - setOf(LIVE_TV, MUSIC, PHOTOS, UPDATE, TOGETHER)

        /** With what this server has besides, and a newer Foyarr while there is one (A2). */
        fun standard(liveTv: Boolean, music: Boolean = false, photos: Boolean = false, update: Boolean = false, together: Boolean = false) =
            entries.filter { (it != LIVE_TV || liveTv) && (it != MUSIC || music) && (it != PHOTOS || photos) && (it != UPDATE || update) && (it != TOGETHER || together) }

        /** A kids' profile (C4): no libraries, no settings; the profile entry asks for an adult's PIN. */
        val KIDS = listOf(HOME, FILMS, SERIES, MY_LIST, SEARCH, PROFILE)
    }
}

/** Sizes of the rail: 72 px collapsed on 1920×1080, inside the 96 px margin, so content never moves. */
object RailLayout {
    val Collapsed = 36.dp
    val Expanded = 230.dp
    val Shade = 42.dp
    val Icon = 18.dp
    val Row = 34.dp

    /** With everything a server can have the entries would not fit; they move together a little. */
    fun row(entries: Int) = if (entries > 12) 31.dp else Row
    val Gap = 6.dp
    val Edge = 26.dp
    const val SLIDE_MS = 250
    const val REDUCED_FADE_MS = 150
}

/**
 * Whether the rail is open and which entry has the focus. The rail never takes Compose's focus: it
 * only takes the keys while it is open, so closing it leaves the focus exactly where it was.
 */
class RailState {
    var open by mutableStateOf(false)
        private set
    var focused by mutableStateOf(RailEntry.HOME)

    /** The section on screen; the focus starts there when the rail opens. */
    var section by mutableStateOf(RailEntry.HOME)
        internal set

    /** False in the player, the screensaver and on screens without a profile. */
    var available by mutableStateOf(false)
        internal set

    /** Menus and dialogs over the screen; the rail stays closed under them. */
    internal var blockers by mutableIntStateOf(0)

    /** Counts up when the section on screen was chosen again: its page goes back to the top. */
    var toTop by mutableIntStateOf(0)
        internal set

    val blocked: Boolean get() = blockers > 0

    fun open(at: RailEntry = section): Boolean {
        if (!available || blocked) return false
        focused = at
        open = true
        return true
    }

    fun close() {
        open = false
    }
}

val LocalRail = staticCompositionLocalOf { RailState() }

/** While this is composed (a menu or dialog over the screen), Left and Menu do not open the rail. */
@Composable
fun BlockRail() {
    val rail = LocalRail.current
    DisposableEffect(rail) {
        rail.blockers++
        rail.close()
        onDispose { rail.blockers-- }
    }
}

/**
 * For a row of buttons, tabs or tiles: Left on its first item opens the rail instead of jumping to
 * something further down that happens to sit more to the left.
 */
fun Modifier.railRow(): Modifier = focusProperties {
    onExit = { if (requestedFocusDirection == FocusDirection.Left) cancelFocusChange() }
}.focusGroup()

/**
 * The screens with the navigation rail on their left: closed it shows only its icons inside the
 * margin; Left past the first item of a row opens it, and so does the Menu key (on Settings).
 */
@Composable
fun RailHost(
    state: RailState,
    entries: List<RailEntry>,
    section: RailEntry,
    available: Boolean,
    reduceMotion: Boolean,
    onSelect: (RailEntry) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * The start screen: the closed rail is not drawn, its keys work. Read only while drawing, so that
     * nothing has to be composed when the start is over and the rows come.
     */
    hidden: () -> Boolean = { false },
    /** The profile picture; null draws nothing in its place. */
    picture: @Composable (Modifier) -> Unit = {},
    /** Small and quiet under the last entry of the open rail: the app's version. */
    footer: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    SideEffect {
        state.available = available
        state.section = section
    }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(available) { if (!available) state.close() }
    fun select(entry: RailEntry) {
        state.close()
        if (entry == state.section) state.toTop++
        onSelect(entry)
    }
    Box(
        modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                when {
                    state.open -> railKey(event, state, entries, ::select)
                    event.key == Key.Menu && available && !state.blocked -> {
                        if (event.type == KeyEventType.KeyUp) state.open(if (RailEntry.SETTINGS in entries) RailEntry.SETTINGS else state.section)
                        true
                    }
                    else -> false
                }
            }
            .onKeyEvent { event ->
                // Nobody on screen used Left: move there, or open the rail at the edge.
                if (event.key != Key.DirectionLeft || event.type != KeyEventType.KeyDown || !available || state.blocked) return@onKeyEvent false
                if (!focusManager.moveFocus(FocusDirection.Left) && event.nativeKeyEvent.repeatCount == 0) state.open()
                true
            },
    ) {
        CompositionLocalProvider(LocalRail provides state, LocalFocusAway provides { state.open }, LocalLeftEdge provides { state.open() }) { content() }
        if (available) {
            Box(Modifier.matchParentSize().drawWithContent { if (state.open || !hidden()) drawContent() }) {
                Rail(state, entries, section, reduceMotion, ::select, picture, footer)
            }
        }
        // Composed only while open, so it is the newest and wins over the screen's own Back.
        if (state.open) BackHandler { state.close() }
    }
}

/** Every key belongs to the open rail, except volume and the like. */
private fun railKey(event: KeyEvent, state: RailState, entries: List<RailEntry>, select: (RailEntry) -> Unit): Boolean {
    val down = event.type == KeyEventType.KeyDown
    val index = entries.indexOf(state.focused).coerceAtLeast(0)
    when (event.key) {
        Key.DirectionUp -> if (down) state.focused = entries[(index - 1).coerceAtLeast(0)]
        Key.DirectionDown -> if (down) state.focused = entries[(index + 1).coerceAtMost(entries.size - 1)]
        Key.DirectionRight -> if (down) state.close()
        Key.DirectionLeft -> Unit
        // On release: the screen that opens must not see the end of this press.
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (!down) select(entries[index])
        Key.Menu -> if (!down) state.close()
        else -> return false
    }
    return true
}

@Composable
private fun BoxScope.Rail(
    state: RailState,
    entries: List<RailEntry>,
    section: RailEntry,
    reduceMotion: Boolean,
    onSelect: (RailEntry) -> Unit,
    picture: @Composable (Modifier) -> Unit,
    footer: String?,
) {
    val animate = rememberAnimationsEnabled()
    val duration = when {
        !animate -> 0
        reduceMotion -> RailLayout.REDUCED_FADE_MS
        else -> RailLayout.SLIDE_MS
    }
    // Read only while measuring and drawing: composing every entry again in each frame would make
    // the slide stutter on a slow box.
    val progress = animateFloatAsState(if (state.open) 1f else 0f, tween(duration, easing = FoyarrMotion.Standard), label = "rail")
    val labels by remember { derivedStateOf { progress.value > 0f } }
    // "Reduce motion": the rail has its full width at once and only fades.
    val slide = { if (reduceMotion || !animate) { if (state.open) 1f else 0f } else progress.value }

    if (labels) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = progress.value }.background(Color.Black.copy(alpha = 0.6f)).testTag("rail-dim"))
        Box(
            Modifier.fillMaxHeight().width(RailLayout.Expanded * 1.7f).graphicsLayer { alpha = progress.value }
                .background(Brush.horizontalGradient(0f to Color.Black, 0.55f to Color.Black.copy(alpha = 0.85f), 1f to Color.Transparent)),
        )
    }
    // Keeps the icons readable on a bright picture; ends before the focus frame of the first tile.
    Box(Modifier.fillMaxHeight().width(RailLayout.Shade).background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.85f), 0.6f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent)))
    val sliding = Modifier.layout { measurable, constraints ->
        val width = (RailLayout.Collapsed + (RailLayout.Expanded - RailLayout.Collapsed) * slide()).roundToPx()
        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(width, placeable.height) { placeable.placeRelative(0, 0) }
    }
    Column(Modifier.fillMaxHeight().then(sliding).padding(vertical = RailLayout.Edge).testTag(if (state.open) "rail-open" else "rail")) {
        val (bottom, top) = entries.partition { it.bottom }
        val height = RailLayout.row(entries.size)
        top.forEach { RailRow(it, height, state, section, labels, progress, onSelect, picture) }
        Spacer(Modifier.weight(1f))
        bottom.forEach { RailRow(it, height, state, section, labels, progress, onSelect, picture) }
    }
    // In the margin below the entries, so it moves none of them.
    if (labels && footer != null) {
        Text(
            footer,
            style = FoyarrType.Body.copy(fontSize = 10.sp, lineHeight = 12.sp),
            color = FoyarrColors.TextMuted,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = LABEL_START, bottom = 9.dp).graphicsLayer { alpha = progress.value }.then(SeenOnly).testTag("rail-version"),
        )
    }
}

@Composable
private fun RailRow(
    entry: RailEntry,
    height: Dp,
    state: RailState,
    section: RailEntry,
    labels: Boolean,
    progress: State<Float>,
    onSelect: (RailEntry) -> Unit,
    picture: @Composable (Modifier) -> Unit,
) {
    val focused = state.open && state.focused == entry
    val label = stringResource(entry.label)
    val color = when {
        focused -> FoyarrColors.OnPrimaryButton
        entry == section -> FoyarrColors.Text
        else -> FoyarrColors.TextMuted
    }
    val accent = LocalAccent.current
    Row(
        Modifier
            .padding(vertical = RailLayout.Gap / 2)
            .height(height)
            // Where the person is: a bar at the edge, next to the white pill of the focus.
            .then(if (entry == section) Modifier.drawBehind { drawRoundRect(accent, Offset(0f, (size.height - MARK_HEIGHT.toPx()) / 2), Size(MARK_WIDTH.toPx(), MARK_HEIGHT.toPx()), CornerRadius(MARK_WIDTH.toPx() / 2)) } else Modifier)
            .padding(horizontal = PILL_INSET)
            .clip(RoundedCornerShape(FoyarrDimens.ButtonRadius))
            .then(if (focused) Modifier.background(FoyarrColors.PrimaryButton) else Modifier)
            .pointerInput(entry) { detectTapGestures { onSelect(entry) } }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                selected = focused
                // Compose's own focus stays on the screen; this says each entry the arrows come to.
                this.focused = focused
                // A menu lies over the screen: a screen reader does not get past it either.
                if (state.blocked) hideFromAccessibility()
                onClick { onSelect(entry); true }
            }
            .testTag(entry.tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = Modifier.padding(start = ICON_INSET).size(RailLayout.Icon)
        when (entry) {
            RailEntry.PROFILE -> picture(icon.clip(CircleShape))
            RailEntry.SETTINGS -> Gear(color, icon)
            else -> RailIcon(entry, color, icon)
        }
        if (labels) {
            Text(
                label,
                style = FoyarrType.Body.copy(fontSize = 14.sp, fontWeight = if (entry == section) FontWeight.Bold else FontWeight.Medium),
                color = color,
                maxLines = 1,
                softWrap = false,
                // Said by the entry itself.
                modifier = Modifier.padding(start = LABEL_GAP, end = 12.dp).weight(1f).graphicsLayer { alpha = progress.value }.then(SeenOnly),
            )
        }
    }
}

private val PILL_INSET: Dp = 3.dp
private val MARK_WIDTH: Dp = 2.5.dp
private val MARK_HEIGHT: Dp = 20.dp

/** Puts every icon's centre in the middle of the collapsed rail, open or closed. */
private val ICON_INSET: Dp = (RailLayout.Collapsed - RailLayout.Icon) / 2 - PILL_INSET
private val LABEL_GAP: Dp = 16.dp

/** Where the entries' names begin. */
private val LABEL_START: Dp = PILL_INSET + ICON_INSET + RailLayout.Icon + LABEL_GAP
