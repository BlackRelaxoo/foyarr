package io.github.blackrelaxoo.foyarr.core.designsystem

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme

private val ColorScheme = darkColorScheme(
    primary = FoyarrColors.PrimaryButton,
    onPrimary = FoyarrColors.OnPrimaryButton,
    secondary = FoyarrColors.SecondaryButton,
    onSecondary = FoyarrColors.Text,
    background = FoyarrColors.Background,
    onBackground = FoyarrColors.Text,
    surface = FoyarrColors.Background,
    onSurface = FoyarrColors.Text,
    onSurfaceVariant = FoyarrColors.TextSecondary,
)

private val TypographyTokens = Typography(
    displayMedium = FoyarrType.ScreenTitle,
    titleMedium = FoyarrType.RowTitle,
    bodyLarge = FoyarrType.Step,
    bodyMedium = FoyarrType.Body,
    bodySmall = FoyarrType.Small,
    labelLarge = FoyarrType.Button,
)

/** The app's colours and type; also makes Back on the remote always mean "back", see [backKeyGoesBack]. */
@Composable
fun FoyarrTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ColorScheme, typography = TypographyTokens) {
        val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
        val modifier = if (dispatcher != null) Modifier.backKeyGoesBack(dispatcher) else Modifier
        Box(modifier, propagateMinConstraints = true) { content() }
    }
}

/**
 * Back that no item on screen used goes straight to the screen's BackHandler. Compose would first
 * use it to move focus out of the focused group (a menu over the player, for example), so Back
 * seemed to do nothing until the second press (found while fixing the device test of
 * 0.2.0-alpha.1).
 */
private fun Modifier.backKeyGoesBack(dispatcher: OnBackPressedDispatcher): Modifier = onKeyEvent { event ->
    if (event.key != Key.Back) return@onKeyEvent false
    if (event.type == KeyEventType.KeyUp && !event.nativeKeyEvent.isCanceled) dispatcher.onBackPressed()
    true
}
