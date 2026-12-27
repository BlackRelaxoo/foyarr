package io.github.blackrelaxoo.foyarr.signin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTextField
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType

/** The server address, typed with the remote's on-screen keyboard. */
@Composable
fun AddressScreen(
    error: Boolean,
    onContinue: (String) -> Unit,
    onBack: () -> Unit,
    /** Opened with "I have an invitation": the same field takes the link or the address in it. */
    invitation: Boolean = false,
    /** A problem with what was entered, worded already (an invitation that ended). */
    problem: String? = null,
) {
    BackHandler(onBack = onBack)
    var text by rememberSaveable { mutableStateOf("") }
    val field = remember { FocusRequester() }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = FoyarrDimens.SideMargin)) {
            Text(stringResource(if (invitation) R.string.invitation_title else R.string.address_title), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
            Spacer(Modifier.height(14.dp))
            Text(stringResource(if (invitation) R.string.invitation_text else R.string.address_text), style = FoyarrType.Step, color = FoyarrColors.TextSecondary, modifier = Modifier.widthIn(max = 640.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(if (invitation) R.string.invitation_phone_help else R.string.address_discovery_help),
                style = FoyarrType.Body,
                color = FoyarrColors.TextMuted,
                modifier = Modifier.widthIn(max = 640.dp).testTag(if (invitation) "invitation-help" else "discovery-help"),
            )
            Spacer(Modifier.height(24.dp))
            FoyarrTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = stringResource(R.string.address_hint),
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
                onImeAction = { onContinue(text) },
                modifier = Modifier.width(420.dp).focusRequester(field).testTag("address"),
            )
            if (error || problem != null) {
                Spacer(Modifier.height(10.dp))
                Text(problem ?: stringResource(R.string.problem_invalid_address), style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.testTag("address-error"))
            }
            Spacer(Modifier.height(20.dp))
            FoyarrButton(stringResource(R.string.address_continue), { onContinue(text) }, Modifier.testTag("address-continue"))
        }
    }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
}
