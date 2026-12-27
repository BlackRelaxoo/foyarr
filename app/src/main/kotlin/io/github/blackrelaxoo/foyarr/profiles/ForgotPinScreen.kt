package io.github.blackrelaxoo.foyarr.profiles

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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTextField
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import kotlinx.coroutines.launch

enum class PinResetResult { DONE, WRONG_PASSWORD, FAILED }

/**
 * "Forgot PIN": the profile's Jellyfin password, typed with the remote, removes the PIN. The
 * password goes straight to Jellyfin and is never stored.
 */
@Composable
fun ForgotPinScreen(profile: Profile, reset: suspend (String) -> PinResetResult, onDone: () -> Unit, onBack: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<PinResetResult?>(null) }
    val scope = rememberCoroutineScope()
    val field = remember { FocusRequester() }
    BackHandler(onBack = onBack)

    fun submit() {
        if (busy) return
        busy = true
        scope.launch {
            val outcome = reset(password)
            busy = false
            password = ""
            result = outcome
            if (outcome == PinResetResult.DONE) onDone()
        }
    }

    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
        ProfileHeader(profile.name, stringResource(R.string.forgot_pin_title))
        Column(Modifier.padding(start = FoyarrDimens.SideMargin, top = FoyarrDimens.RowTitleTop - 16.dp)) {
            Text(stringResource(R.string.forgot_pin_text, profile.name), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.widthIn(max = 560.dp))
            Spacer(Modifier.height(18.dp))
            FoyarrTextField(
                value = password,
                onValueChange = { password = it },
                placeholder = stringResource(R.string.forgot_pin_password),
                password = true,
                imeAction = ImeAction.Done,
                onImeAction = ::submit,
                modifier = Modifier.width(360.dp).focusRequester(field).testTag("forgot-password"),
            )
            Spacer(Modifier.height(14.dp))
            FoyarrButton(stringResource(if (busy) R.string.forgot_pin_checking else R.string.forgot_pin_continue), ::submit, Modifier.testTag("forgot-continue"))
            val message = when (result) {
                PinResetResult.WRONG_PASSWORD -> stringResource(R.string.forgot_pin_wrong)
                PinResetResult.FAILED -> stringResource(R.string.problem_unreachable)
                else -> null
            }
            if (message != null) {
                Spacer(Modifier.height(12.dp))
                Text(message, style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.testTag("forgot-message"))
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
}
