package io.github.blackrelaxoo.foyarr.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.LocalScreenReader
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrMotion
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberAnimationsEnabled
import io.github.blackrelaxoo.foyarr.rail.LocalRail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "Press Back again to close Foyarr", after the first Back at the top of Home. While it is
 * [shown], the next Back closes the app; it goes by itself, and when the rail opens.
 */
@Composable
fun LeaveNotice(shown: Boolean, onGone: () -> Unit) {
    val rail = LocalRail.current
    // Read aloud first: a screen reader needs the time to say it.
    val time = if (LocalScreenReader.current) READER_MS else NOTICE_MS
    if (shown) {
        LaunchedEffect(Unit) {
            withTimeoutOrNull(time) { snapshotFlow { rail.open }.first { it } }
            onGone()
        }
    }
    val fade = tween<Float>(if (rememberAnimationsEnabled()) FoyarrMotion.FADE_MS else 0)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(shown, enter = fadeIn(fade), exit = fadeOut(fade)) {
            Text(
                stringResource(R.string.leave_again),
                style = FoyarrType.Body,
                color = FoyarrColors.Text,
                modifier = Modifier
                    // Above the line that says the server does not answer.
                    .padding(bottom = 92.dp)
                    .background(FoyarrColors.PinKey, RoundedCornerShape(12.dp))
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .semantics { liveRegion = LiveRegionMode.Assertive }
                    .testTag("leave-notice"),
            )
        }
    }
}

private const val NOTICE_MS = 2_000L
private const val READER_MS = 6_000L
