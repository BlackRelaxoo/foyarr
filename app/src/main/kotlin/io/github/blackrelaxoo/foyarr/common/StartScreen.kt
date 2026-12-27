package io.github.blackrelaxoo.foyarr.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.Wordmark
import io.github.blackrelaxoo.foyarr.core.designsystem.WordmarkStartHeight

/**
 * The app opens straight into a profile and has nothing to show yet, not even from the last time:
 * the wordmark stays where the window showed it before the app could draw, and on a longer wait its
 * "rr" fades and brightens slowly.
 */
@Composable
fun StartScreen() {
    Box(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("start-screen"), contentAlignment = Alignment.Center) {
        Wordmark(WordmarkStartHeight, waiting = true)
    }
}
