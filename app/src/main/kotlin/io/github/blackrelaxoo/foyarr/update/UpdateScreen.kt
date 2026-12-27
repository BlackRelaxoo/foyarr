package io.github.blackrelaxoo.foyarr.update

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.update.Updates
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType

@Composable
fun UpdateRoute(updates: AppUpdates, currentVersion: String, onBack: () -> Unit) {
    val state by updates.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (state.available == null) updates.check() }
    UpdateScreen(state, currentVersion, onInstall = updates::install, onCheck = updates::check, onAllow = updates::openPermission, onBack = onBack)
}

private const val NOTES_LINES = 14

/** "A new version is available": what is new, and one press to install it (IDEAS A2). */
@Composable
fun UpdateScreen(state: UpdateState, currentVersion: String, onInstall: () -> Unit, onCheck: () -> Unit, onAllow: () -> Boolean, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val first = remember { FocusRequester() }
    val allow = remember { FocusRequester() }
    var noSetting by remember { mutableStateOf(false) }
    val update = state.available
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("update")) {
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = FoyarrDimens.SideMargin).widthIn(max = 700.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                if (update != null) stringResource(R.string.update_available, update.version) else stringResource(R.string.update_title),
                style = FoyarrType.ScreenTitle, color = FoyarrColors.Text,
            )
            Text(stringResource(R.string.update_installed, currentVersion), style = FoyarrType.Body, color = FoyarrColors.TextSecondary)
            if (update != null && state.step != UpdateState.Step.NOT_ALLOWED) {
                // As much as leaves room for the message and the button.
                val notes = remember(update) { Updates.plain(update.notes).joinToString("\n") }
                Text(notes, style = FoyarrType.Body, color = FoyarrColors.Text, maxLines = NOTES_LINES, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("update-notes"))
            }
            val message = when (state.step) {
                UpdateState.Step.IDLE -> null
                UpdateState.Step.CHECKING -> stringResource(R.string.update_checking)
                UpdateState.Step.UP_TO_DATE -> stringResource(R.string.update_none)
                UpdateState.Step.NO_ANSWER -> stringResource(R.string.update_no_answer)
                UpdateState.Step.DOWNLOADING -> stringResource(R.string.update_downloading, (state.progress * 100).toInt())
                UpdateState.Step.INSTALLING -> stringResource(R.string.update_installing)
                UpdateState.Step.FAILED -> stringResource(R.string.update_failed)
                UpdateState.Step.NOT_ALLOWED -> stringResource(if (noSetting) R.string.update_no_setting else R.string.update_not_allowed)
            }
            message?.let { Text(it, style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.testTag("update-message")) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.step == UpdateState.Step.NOT_ALLOWED) FoyarrButton(stringResource(R.string.update_allow), { noSetting = !onAllow() }, Modifier.focusRequester(allow).testTag("update-allow"), primary = false)
                FoyarrButton(
                    stringResource(if (update != null) R.string.update_install else R.string.update_check),
                    if (update != null) onInstall else onCheck,
                    Modifier.focusRequester(first).testTag("update-go"),
                )
            }
        }
    }
    LaunchedEffect(state.step == UpdateState.Step.NOT_ALLOWED) { runCatching { (if (state.step == UpdateState.Step.NOT_ALLOWED) allow else first).requestFocus() } }
}
