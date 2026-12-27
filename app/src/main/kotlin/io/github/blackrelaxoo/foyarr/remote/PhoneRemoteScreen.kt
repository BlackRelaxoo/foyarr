package io.github.blackrelaxoo.foyarr.remote

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.signin.QrCode

/** "Phone as remote" while it waits: QR code, address and code. Left without a phone, it closes. */
@Composable
fun PhoneRemoteScreen(remote: PhoneRemote, onBack: () -> Unit) {
    val state by remote.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { remote.open() }
    fun leave() {
        if (!state.connected) remote.close()
        onBack()
    }
    BackHandler { leave() }
    // Connected: straight back, the phone takes over.
    LaunchedEffect(state.connected) { if (state.connected) onBack() }
    PhoneRemoteView(state, onClose = ::leave)
}

@Composable
fun PhoneRemoteView(state: PhoneRemoteState, onClose: () -> Unit) {
    val close = remember { FocusRequester() }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("phone-remote")) {
        Row(Modifier.align(Alignment.CenterStart).padding(horizontal = FoyarrDimens.SideMargin), horizontalArrangement = Arrangement.spacedBy(48.dp), verticalAlignment = Alignment.CenterVertically) {
            state.qrContent?.let { content ->
                Box(Modifier.size(210.dp).background(FoyarrColors.Text, RoundedCornerShape(8.dp)).padding(16.dp)) { QrCode(content, Modifier.fillMaxSize()) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.widthIn(max = 480.dp)) {
                Text(stringResource(R.string.remote_title), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
                Text(stringResource(R.string.remote_text), style = FoyarrType.Body, color = FoyarrColors.TextSecondary)
                val lan = state.lanAddress
                when {
                    state.noNetwork -> Text(stringResource(R.string.search_phone_no_network), style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.testTag("remote-no-network"))
                    lan != null -> Text(stringResource(R.string.search_phone_manual, lan, state.code), style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.testTag("remote-code"))
                }
                FoyarrButton(stringResource(R.string.menu_cancel), onClose, Modifier.focusRequester(close).testTag("remote-close"), primary = false)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { close.requestFocus() } }
}

/** The small note at the top while a phone is the remote. Settings and the phone itself disconnect it. */
@Composable
fun BoxScope.PhoneConnected(container: AppContainer) {
    val state by container.phoneRemote.state.collectAsStateWithLifecycle()
    if (state.connected) PhoneConnectedNote()
}

@Composable
fun BoxScope.PhoneConnectedNote() {
    Text(
        stringResource(R.string.remote_connected),
        style = FoyarrType.Small,
        color = FoyarrColors.TextSecondary,
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 10.dp, vertical = 4.dp).testTag("phone-connected"),
    )
}
