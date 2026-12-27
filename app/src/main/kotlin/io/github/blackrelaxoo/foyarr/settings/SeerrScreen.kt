package io.github.blackrelaxoo.foyarr.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrCheck
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrConfig
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTextField
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import kotlinx.coroutines.launch

/**
 * Jellyseerr's address and API key, entered once by an admin (IDEAS C5). Checked before saving. The
 * saved key is never shown again; leaving its field empty keeps it.
 */
@Composable
fun SeerrScreen(current: SeerrConfig?, check: suspend (SeerrConfig) -> SeerrCheck, onSave: (SeerrConfig?) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var address by remember { mutableStateOf(current?.address?.toString().orEmpty()) }
    var key by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<Int?>(null) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    fun save() {
        if (checking) return
        val server = ServerAddress.parse(address)
        val secret = key.trim().ifEmpty { current?.apiKey.orEmpty() }
        if (server == null || secret.isEmpty()) {
            message = R.string.seerr_incomplete
            return
        }
        val config = SeerrConfig(server, secret)
        checking = true
        message = R.string.seerr_checking
        scope.launch {
            val result = check(config)
            checking = false
            message = when (result) {
                SeerrCheck.OK -> {
                    onSave(config)
                    null
                }
                SeerrCheck.WRONG_KEY -> R.string.seerr_wrong_key
                SeerrCheck.NOT_SEERR -> R.string.seerr_not_seerr
                SeerrCheck.PROXY -> R.string.seerr_proxy
                SeerrCheck.UNREACHABLE -> R.string.seerr_unreachable
            }
        }
    }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("seerr")) {
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = FoyarrDimens.SideMargin), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.setting_seerr), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
            Text(stringResource(R.string.seerr_text), style = FoyarrType.Step, color = FoyarrColors.TextSecondary, modifier = Modifier.widthIn(max = 640.dp))
            FoyarrTextField(address, { address = it; message = null }, Modifier.width(520.dp).focusRequester(first).testTag("seerr-address"), placeholder = stringResource(R.string.seerr_address), keyboardType = KeyboardType.Uri)
            FoyarrTextField(
                key, { key = it; message = null }, Modifier.width(520.dp).testTag("seerr-key"),
                placeholder = stringResource(if (current == null) R.string.seerr_key else R.string.seerr_key_kept),
                imeAction = ImeAction.Done, onImeAction = ::save, password = true,
            )
            message?.let { Text(stringResource(it), style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.widthIn(max = 640.dp).testTag("seerr-message")) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FoyarrButton(stringResource(R.string.servers_save), ::save, Modifier.testTag("seerr-save"))
                if (current != null) FoyarrButton(stringResource(R.string.seerr_remove), { onSave(null) }, Modifier.testTag("seerr-remove"), primary = false)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}
