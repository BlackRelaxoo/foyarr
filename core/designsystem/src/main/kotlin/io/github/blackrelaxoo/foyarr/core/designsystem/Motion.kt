package io.github.blackrelaxoo.foyarr.core.designsystem

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Motion values from the spec. */
object FoyarrMotion {
    val Standard: Easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
    const val FOCUS_FRAME_MS = 280
    const val SLIDE_MS = 360
    const val FADE_MS = 300
    const val BACKGROUND_CROSSFADE_MS = 450

    /** The background follows focus only after it has rested this long. */
    const val BACKGROUND_FOCUS_DELAY_MS = 130L
}

/** False when the system setting "remove animations" (animator duration scale 0) is on. */
@Composable
fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
}
