package io.github.blackrelaxoo.foyarr.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.common.keepFocusInside
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusOverlay
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrMotion
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberAnimationsEnabled
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable

/** False while a panel slides out: Back no longer belongs to it. */
private val LocalPanelOpen = staticCompositionLocalOf { true }

/** How much of the right side a panel covers now, so subtitles can move out from under a narrow one. */
internal val LocalPanelWidth = staticCompositionLocalOf<MutableState<Dp>> { mutableStateOf(0.dp) }

/**
 * Slides a [SidePanel] in from the right over the running picture, and out again. "Reduce motion"
 * leaves a short fade; without system animations it is simply there.
 */
@Composable
fun BoxScope.PanelHost(open: Boolean, reduceMotion: Boolean = false, content: @Composable () -> Unit) {
    val animate = rememberAnimationsEnabled()
    val fade = when {
        !animate -> snap<Float>()
        reduceMotion -> tween(REDUCED_FADE_MS)
        else -> tween(FoyarrMotion.FADE_MS)
    }
    val moves = animate && !reduceMotion
    val enter = fadeIn(fade)
    val exit = fadeOut(fade)
    AnimatedVisibility(
        visible = open,
        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
        enter = if (moves) enter + slideInHorizontally(tween(FoyarrMotion.SLIDE_MS, easing = FoyarrMotion.Standard)) { it } else enter,
        exit = if (moves) exit + slideOutHorizontally(tween(FoyarrMotion.SLIDE_MS, easing = FoyarrMotion.Standard)) { it } else exit,
    ) {
        CompositionLocalProvider(LocalPanelOpen provides open, content = content)
    }
}

/** A panel along the right edge; the rest of the picture stays free. Back goes where [onBack] says. */
@Composable
fun SidePanel(width: Dp, onBack: () -> Unit, content: @Composable BoxScope.() -> Unit) = FocusOverlay {
    BackHandler(enabled = LocalPanelOpen.current, onBack = onBack)
    val covered = LocalPanelWidth.current
    val open = LocalPanelOpen.current
    DisposableEffect(width, open) {
        covered.value = if (open) width else 0.dp
        onDispose { covered.value = 0.dp }
    }
    Box(
        Modifier
            .keepFocusInside()
            .width(width)
            .fillMaxHeight()
            .background(PANEL, RoundedCornerShape(topStart = CORNER, bottomStart = CORNER))
            .testTag("side-panel"),
    ) {
        FocusFrameHost(Modifier.fillMaxSize().padding(start = 26.dp, end = 40.dp, top = 28.dp, bottom = 26.dp), content = content)
    }
}

/** One choice of a panel: a line across its width, three lines of text at most. */
@Composable
fun PanelLine(action: MenuAction, modifier: Modifier = Modifier) {
    val click by rememberUpdatedState(action.onClick)
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = FoyarrDimens.ButtonHeight)
            .focusFrame(FoyarrDimens.ButtonRadius)
            .remoteClickable { click() }
            .clip(RoundedCornerShape(FoyarrDimens.ButtonRadius))
            .background(FoyarrColors.SecondaryButton)
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag(action.tag),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            buildAnnotatedString {
                if (action.selected || action.ticked) withStyle(SpanStyle(color = LocalAccent.current)) { append("✓  ") }
                append(action.label)
            },
            style = FoyarrType.Button, color = FoyarrColors.Text, maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A panel with one list. The focus starts on the line with the tag [focus] (where Back leads to
 * from the page behind it), else on the selected line, else on the first.
 */
@Composable
fun ListPanel(title: String, actions: List<MenuAction>, width: Dp = LIST_WIDTH, focus: String? = null, onBack: () -> Unit) = SidePanel(width, onBack) {
    val first = remember { FocusRequester() }
    Column(Modifier.fillMaxHeight()) {
        Text(title, style = FoyarrType.RowTitle, color = FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 14.dp))
        // The room at the edges is for the focus frame.
        Column(Modifier.verticalScroll(rememberScrollState()).padding(6.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            val start = (actions.indexOfFirst { it.tag == focus }.takeIf { it >= 0 } ?: actions.indexOfFirst { it.selected }).coerceAtLeast(0)
            actions.forEachIndexed { index, action -> PanelLine(action, if (index == start) Modifier.focusRequester(first) else Modifier) }
        }
    }
    FocusOnce(first)
}

/** Gives [first] the focus once it has its place, so a list also scrolls to it. */
@Composable
internal fun FocusOnce(first: FocusRequester) {
    LaunchedEffect(Unit) {
        repeat(FOCUS_TRIES) {
            withFrameNanos {}
            if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
}

private val CORNER = 12.dp
private val PANEL = Color(0xF21A1A1A)
private const val FOCUS_TRIES = 20
private val LIST_WIDTH = 380.dp
private const val REDUCED_FADE_MS = 120
