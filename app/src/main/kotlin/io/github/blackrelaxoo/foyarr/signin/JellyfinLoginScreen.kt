package io.github.blackrelaxoo.foyarr.signin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.profiles.ProfileSignIn
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTextField
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType

/**
 * The Jellyfin sign-in with the remote's on-screen keyboard: user name and password, or Quick
 * Connect with the code shown here. The phone page keeps working at the same time.
 */
@Composable
fun JellyfinLoginScreen(
    state: ProfileSignIn.State?,
    onSignIn: (user: String, password: String) -> Unit,
    onQuickConnect: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    val waiting = state as? ProfileSignIn.State.WaitingForPhone
    val busy = state is ProfileSignIn.State.SigningIn

    fun submit() {
        if (!busy && user.isNotBlank()) onSignIn(user, password)
    }

    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = FoyarrDimens.SideMargin)) {
            Text(stringResource(R.string.login_title), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.login_text), style = FoyarrType.Step, color = FoyarrColors.TextSecondary, modifier = Modifier.widthIn(max = 560.dp))
            Spacer(Modifier.height(24.dp))
            FoyarrTextField(
                value = user,
                onValueChange = { user = it },
                placeholder = stringResource(R.string.login_user),
                imeAction = ImeAction.Next,
                modifier = Modifier.width(420.dp).focusRequester(field).testTag("login-user"),
            )
            Spacer(Modifier.height(12.dp))
            FoyarrTextField(
                value = password,
                onValueChange = { password = it },
                placeholder = stringResource(R.string.login_password),
                password = true,
                imeAction = ImeAction.Done,
                onImeAction = ::submit,
                modifier = Modifier.width(420.dp).testTag("login-password"),
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FoyarrButton(stringResource(if (busy) R.string.forgot_pin_checking else R.string.login_sign_in), ::submit, Modifier.testTag("login-sign-in"))
                if (waiting?.quickConnect == true || state is ProfileSignIn.State.QuickConnect) {
                    FoyarrButton(stringResource(R.string.login_quick_connect), { if (!busy) onQuickConnect() }, primary = false, modifier = Modifier.testTag("login-quick-connect"))
                }
            }
            val message = when (state) {
                is ProfileSignIn.State.QuickConnect -> stringResource(R.string.setup_quick_connect, state.code)
                is ProfileSignIn.State.Done -> stringResource(R.string.setup_profile_added, state.profile.name)
                is ProfileSignIn.State.WaitingForPhone -> when (state.error) {
                    null -> null
                    "jellyfin_login" -> stringResource(R.string.login_wrong)
                    "quick_connect" -> stringResource(R.string.login_quick_connect_off)
                    "quick_connect_expired" -> stringResource(R.string.login_quick_connect_expired)
                    else -> stringResource(R.string.problem_unreachable)
                }
                else -> null
            }
            Box(Modifier.padding(top = 14.dp).height(40.dp).widthIn(max = 560.dp).testTag("login-message")) {
                if (message != null) Text(message, style = FoyarrType.Body, color = FoyarrColors.Text)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
}
