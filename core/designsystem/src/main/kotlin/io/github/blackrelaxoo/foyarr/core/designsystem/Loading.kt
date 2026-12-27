package io.github.blackrelaxoo.foyarr.core.designsystem

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** How many parts of the screen wait for the server; [LoadingLine] shows it for all of them. */
class LoadingState {
    internal var waiting by mutableIntStateOf(0)
}

val LocalLoading = staticCompositionLocalOf<LoadingState?> { null }

/** Says that this screen waits for its content while [active]. */
@Composable
fun Loading(active: Boolean) {
    val state = LocalLoading.current ?: return
    if (!active) return
    DisposableEffect(state) {
        state.waiting++
        onDispose { state.waiting-- }
    }
}

/**
 * The thin line at the top edge of the TV while content loads. It comes only when the wait is long
 * enough to notice, so quick screens do not flicker. With less motion it stands still.
 */
@Composable
fun LoadingLine(state: LoadingState, modifier: Modifier = Modifier) {
    if (state.waiting == 0) return
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(NOTICEABLE_MS)
        shown = true
    }
    if (!shown) return
    val accent = LocalAccent.current
    val moving = if (LocalReduceMotion.current || !rememberAnimationsEnabled()) {
        null
    } else {
        rememberInfiniteTransition(label = "loading").animateFloat(0f, 1f, infiniteRepeatable(tween(PASS_MS, easing = LinearEasing), RepeatMode.Restart), label = "line")
    }
    Canvas(modifier.fillMaxWidth().height(2.dp).testTag("loading-line")) {
        // Read while drawing only: the screen under it is not composed again.
        val at = moving?.value
        if (at == null) {
            drawRect(accent)
        } else {
            val length = size.width * LENGTH
            drawRect(accent, Offset((size.width + length) * at - length, 0f), Size(length, size.height))
        }
    }
}

private const val NOTICEABLE_MS = 300L
private const val PASS_MS = 1_400
private const val LENGTH = 0.3f
