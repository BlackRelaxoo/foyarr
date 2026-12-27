package io.github.blackrelaxoo.foyarr.update

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.update.AppUpdate
import io.github.blackrelaxoo.foyarr.core.data.update.Updates
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.rail.BlockRail

/** After the start, over Home: a newer Foyarr is here, what is new in it, and whether to update now (A2). */
@Composable
fun UpdateNotice(update: AppUpdate, onNow: () -> Unit, onLater: () -> Unit) {
    BlockRail()
    BackHandler(onBack = onLater)
    val first = remember { FocusRequester() }
    val title = stringResource(R.string.update_available, update.version)
    val news = remember(update) { Updates.headlines(update.notes) }
    // The pane covers the page for a screen reader, as it does for the eye.
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).semantics { paneTitle = title }.testTag("update-notice")) {
        FocusFrameHost(
            Modifier
                .align(Alignment.Center)
                .width(460.dp)
                .background(FoyarrColors.PinKey, RoundedCornerShape(8.dp))
                .padding(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(title, style = FoyarrType.RowTitle, color = FoyarrColors.Text)
                if (news.isNotEmpty()) {
                    Column(Modifier.testTag("update-news"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        news.forEach { Text(it, style = FoyarrType.Body, color = FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FoyarrButton(stringResource(R.string.update_now), onNow, Modifier.focusRequester(first).testTag("update-now"))
                    FoyarrButton(stringResource(R.string.update_later), onLater, primary = false, modifier = Modifier.testTag("update-later"))
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        runCatching { first.requestFocus() }
    }
}
