package io.github.blackrelaxoo.foyarr.core.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** "Reduce motion" in the settings, or animations switched off in Android's. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/**
 * The app's name as drawn in the logo, [height] high from the top of the "f" to the foot of the
 * "y". While [waiting], the two "r" fade and brighten slowly; with less motion they stay lit.
 * They stay lit for the first second, too, and then change a few times a second only: a weak box
 * is busy loading meanwhile, and drawing every frame would make that take longer.
 */
@Composable
fun Wordmark(height: Dp, modifier: Modifier = Modifier, waiting: Boolean = false) {
    val foya = remember { PathParser().parsePathString(WordmarkPaths.FOYA).toPath() }
    val rr = remember { PathParser().parsePathString(WordmarkPaths.RR).toPath() }
    // Read while drawing only.
    val light = remember { mutableFloatStateOf(1f) }
    if (waiting && !LocalReduceMotion.current && rememberAnimationsEnabled()) {
        LaunchedEffect(Unit) {
            delay(LIT_MS)
            var time = 0L
            while (true) {
                delay(STEP_MS)
                time += STEP_MS
                light.floatValue = lightAt(time)
            }
        }
    }
    Canvas(modifier.size(height * (WordmarkPaths.WIDTH / WordmarkPaths.HEIGHT), height).semantics { contentDescription = "Foyarr" }) {
        scale(size.height / WordmarkPaths.HEIGHT, pivot = Offset.Zero) {
            drawPath(foya, FoyarrColors.LogoLight)
            drawPath(rr, FoyarrColors.Accent, alpha = light.floatValue)
        }
    }
}

/** On the start screen; the window before the app draws shows it in the same size (drawable/wordmark.xml). */
val WordmarkStartHeight = 56.dp

/** From lit to dim and back, [BRIGHTEN_MS] each way. */
private fun lightAt(time: Long): Float {
    val turn = (time % (2 * BRIGHTEN_MS)) / BRIGHTEN_MS.toFloat()
    return 1f - (1f - DIM) * FastOutSlowInEasing.transform(if (turn <= 1f) turn else 2f - turn)
}

private const val DIM = 0.3f
private const val LIT_MS = 1_000L
private const val STEP_MS = 80L
private const val BRIGHTEN_MS = 1_400L
