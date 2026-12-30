package io.github.blackrelaxoo.foyarr.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import io.github.blackrelaxoo.foyarr.core.data.settings.Accent
import io.github.blackrelaxoo.foyarr.core.data.settings.BackdropDim
import io.github.blackrelaxoo.foyarr.core.data.settings.BackdropStyle
import io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import okhttp3.HttpUrl

/** How the large background pictures look on this TV (settings "Appearance"). */
data class Look(val backdrop: BackdropStyle = BackdropStyle.SHARP, val dim: BackdropDim = BackdropDim.NORMAL, /** The colour from the film (D2). */ val colour: Boolean = false) {
    /** Width to ask the server for: a soft picture only needs a small one, which then gets blurred. */
    fun width(full: Int): Int = if (backdrop == BackdropStyle.SOFT) SOFT_WIDTH else full

    /** The same picture, small, for a soft background. */
    fun url(url: HttpUrl): HttpUrl = if (backdrop == BackdropStyle.SOFT && url.queryParameter("maxWidth") != null) {
        url.newBuilder().setQueryParameter("maxWidth", SOFT_WIDTH.toString()).build()
    } else {
        url
    }

    val shown: Boolean get() = backdrop != BackdropStyle.OFF

    companion object {
        /** Small enough that scaling up blurs it, also on Android before 12 where blur() does nothing. */
        const val SOFT_WIDTH = 160

        /** Low-power mode (W22) stays plain black. */
        fun of(device: DeviceSettings) = Look(device.backdrop, device.backdropDim, device.filmColour && !device.smallImages)
    }
}

val LocalLook = staticCompositionLocalOf { Look() }

/** The accent colours: all bright enough on black and on the dark edge of a picture. */
fun Accent.color(): Color = when (this) {
    Accent.CHAMPAGNE -> FoyarrColors.Accent
    Accent.GREEN -> FoyarrColors.AccentGreen
    Accent.PURPLE -> FoyarrColors.AccentPurple
    Accent.BLUE -> FoyarrColors.AccentBlue
}

/** For the background picture itself: blurred when the soft style is chosen. */
fun Modifier.backdropStyle(look: Look): Modifier = if (look.backdrop == BackdropStyle.SOFT) blur(SOFT_BLUR) else this

private val SOFT_BLUR = 24.dp

/**
 * The dark wash over a background picture, as chosen: light keeps more of the picture, strong
 * darkens all of it. [scrims] draws the screen's own gradients that keep the text readable.
 */
@Composable
fun BackdropScrims(look: Look, scrims: @Composable () -> Unit) {
    val alpha = if (look.dim == BackdropDim.LIGHT) LIGHT_SCRIMS else 1f
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) { scrims() }
    if (look.dim == BackdropDim.STRONG) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = STRONG_WASH)))
}

private const val LIGHT_SCRIMS = 0.7f
private const val STRONG_WASH = 0.35f
