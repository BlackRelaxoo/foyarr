package io.github.blackrelaxoo.foyarr.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Where the one focus frame of a screen should be. */
class FocusFrameState {
    internal var target by mutableStateOf<Rect?>(null)
    internal var radius by mutableStateOf(FoyarrDimens.FocusFrameRadius)
    internal var owner: Any? = null
}

val LocalFocusFrame = staticCompositionLocalOf<FocusFrameState?> { null }

/** The chosen accent for progress and for what is active; champagne unless the person picked another. */
val LocalAccent = staticCompositionLocalOf { FoyarrColors.Accent }

/**
 * Draws the single white focus frame of a screen (spec: 5 px white, 10 px outside the item,
 * radius 16, gliding 280 ms). Items opt in with [focusFrame]; they never scale or glow.
 * [memory] knows the focused item, for coming back to it.
 */
@Composable
fun FocusFrameHost(modifier: Modifier = Modifier, memory: FocusMemory = rememberFocusMemory(), content: @Composable BoxScope.() -> Unit) {
    val state = remember { FocusFrameState() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val animate = rememberAnimationsEnabled()
    val left = remember { Animatable(0f) }
    val top = remember { Animatable(0f) }
    val right = remember { Animatable(0f) }
    val bottom = remember { Animatable(0f) }
    var visible by remember { mutableStateOf(false) }
    val target = state.target
    RegisterMemory(memory)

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

    Box(modifier.onGloballyPositioned { origin = it.positionInRoot() }) {
        CompositionLocalProvider(LocalFocusFrame provides state, LocalFocusMemory provides memory) { content() }
        val away = LocalFocusAway.current
        if (visible && !away()) {
            val density = LocalDensity.current
            val outset = with(density) { FoyarrDimens.FocusFrameOutset.toPx() }
            val stroke = with(density) { FoyarrDimens.FocusFrameWidth.toPx() }
            val radius = with(density) { (state.radius + FoyarrDimens.FocusFrameOutset).toPx() }
            Canvas(Modifier.matchParentSize().testTag("focus-frame")) {
                val half = stroke / 2
                drawRoundRect(
                    color = FoyarrColors.FocusFrame,
                    topLeft = Offset(left.value - origin.x - outset + half, top.value - origin.y - outset + half),
                    size = Size(right.value - left.value + 2 * outset - stroke, bottom.value - top.value + 2 * outset - stroke),
                    cornerRadius = CornerRadius(radius),
                    style = Stroke(stroke),
                )
            }
        }
    }
}

/**
 * Lets the screen's focus frame follow this item. Put it before the item's focusable or clickable
 * modifier. [radius] is the item's own corner radius; the frame adds its outset to it.
 */
fun Modifier.focusFrame(radius: Dp = FoyarrDimens.ButtonRadius): Modifier = composed {
    val state = LocalFocusFrame.current
    val key = remember { Any() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    var focused by remember { mutableStateOf(false) }
    this
        .onGloballyPositioned {
            bounds = it.boundsInRoot()
            if (focused && state != null) state.target = bounds
        }
        .onFocusChanged {
            focused = it.isFocused
            if (state == null) return@onFocusChanged
            if (it.isFocused) {
                state.owner = key
                state.radius = radius
                state.target = bounds
            } else if (state.owner == key) {
                state.owner = null
                state.target = null
            }
        }
}

/** True while the focus is shown somewhere else (the open navigation rail): the frame hides, the focus stays. */
val LocalFocusAway = staticCompositionLocalOf<() -> Boolean> { { false } }

/** Left at the start of a text field goes here (it opens the navigation rail); true if it was used. */
val LocalLeftEdge = staticCompositionLocalOf<() -> Boolean> { { false } }
