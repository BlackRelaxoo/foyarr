package io.github.blackrelaxoo.foyarr.signin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.StepTwoHint
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.UnsupportedReason
import io.github.blackrelaxoo.foyarr.core.auth.signin.Problem
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInState.Phase
import io.github.blackrelaxoo.foyarr.core.data.profiles.ProfileSignIn
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.Wordmark
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.ProxyLogin
import io.github.blackrelaxoo.foyarr.core.network.DiscoveredServer
import io.github.blackrelaxoo.foyarr.core.network.UnreachableReason

/** At most this many found servers are offered; more would push the buttons off the screen. */
private const val MAX_FOUND = 2

/** Height of one found-server button with its gap, and of the label with its gap above them, in dp. */
private const val FOUND_HEIGHT = 46
private const val FOUND_LABEL = 46
private val WORDMARK = 36.dp

/** "Sign in once more" while a film was playing: its title and where it continues. */
data class ResumeHint(val title: String, val position: String)

/** First setup ([expired] false) or "Sign in once more" ([expired] true). */
@Composable
fun SignInScreen(
    state: SignInUiState,
    browser: WebViewLoginBrowser?,
    expired: Boolean,
    resume: ResumeHint?,
    onUseRemote: () -> Unit,
    onAddress: (String) -> Unit,
    onRestart: () -> Unit,
    onAdvanced: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
    /** "New profile" on the picker: the server is known, the phone only signs in to Jellyfin. */
    addingProfile: Boolean = false,
    /** The Jellyfin sign-in with the remote, once [SignInUiState.enteringLogin] is set. */
    onSignIn: (user: String, password: String) -> Unit = { _, _ -> },
    onQuickConnect: () -> Unit = {},
    onCloseLogin: () -> Unit = {},
    /** "Found on your Wi-Fi": fills in the address of a server that answered. */
    onFound: (DiscoveredServer) -> Unit = {},
    /** "Add a server" from the picker: like the first setup, with "Cancel" back to the picker. */
    addingServer: Boolean = false,
    /** "I have an invitation": the address entry, which also takes the invitation link. */
    onInvitation: () -> Unit = {},
    /** The proxy in front of a Seerr: laid out like [expired], in its own words. */
    seerr: Boolean = false,
) {
    val screens = rememberSaveableStateHolder()
    when {
        state.flow.showBrowser && browser != null -> FullScreenBrowser(browser, onBack = onRestart)
        state.enteringAddress -> AddressScreen(
            error = state.addressError,
            onContinue = onAddress,
            onBack = onRestart,
            invitation = state.invitation,
            problem = state.flow.problem?.takeIf { it is Problem.InvitationExpired }?.let { problemText(it) },
        )
        state.enteringLogin -> JellyfinLoginScreen(state.profile, onSignIn, onQuickConnect, onBack = onCloseLogin)
        // Kept while the address or the sign-in is typed: Back returns to the button it was opened with.
        expired -> screens.SaveableStateProvider("expired") { ExpiredLayout(state, resume, onUseRemote, onRestart, onAdvanced, onLater, modifier, seerr) }
        else -> screens.SaveableStateProvider("setup") { SetupLayout(state, addingProfile, addingServer, onUseRemote, onRestart, onAdvanced, onLater, onFound, onInvitation, modifier) }
    }
}

@Composable
private fun SetupLayout(
    state: SignInUiState,
    addingProfile: Boolean,
    addingServer: Boolean,
    onUseRemote: () -> Unit,
    onRestart: () -> Unit,
    onAdvanced: () -> Unit,
    onCancel: () -> Unit,
    onFound: (DiscoveredServer) -> Unit,
    onInvitation: () -> Unit,
    modifier: Modifier,
) {
    if (addingProfile || addingServer) BackHandler(onBack = onCancel)
    // Only while the address is still open: once a server is being checked, the choice is made.
    val found = state.found.takeIf { state.flow.phase == Phase.WAITING_FOR_PHONE && !addingProfile }.orEmpty().take(MAX_FOUND)
    val first = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    FocusFrameHost(modifier.fillMaxSize().background(FoyarrColors.Background), memory = memory) {
        // Positions from docs/design/01-setup.png: title top 240 px, QR card top 210 px. The phone
        // path (QR code and its hint) keeps its place on the right; everything done on the TV
        // itself is on the left: servers found on the Wi-Fi (one press), then the remote, the
        // invitation and the advanced options. Found servers move the left column up, not the QR code.
        val foundHeight = if (found.isEmpty()) 0 else FOUND_LABEL + FOUND_HEIGHT * found.size
        Row(Modifier.fillMaxSize().padding(horizontal = FoyarrDimens.SideMargin)) {
            Column(Modifier.weight(1f).padding(top = (118 - foundHeight).coerceAtLeast(40).dp, end = 24.dp)) {
                Text(
                    stringResource(
                        when {
                            addingProfile -> R.string.add_profile_title
                            addingServer -> R.string.add_server_title
                            else -> R.string.setup_title
                        },
                    ),
                    style = FoyarrType.ScreenTitle,
                    color = FoyarrColors.Text,
                    modifier = Modifier.widthIn(max = 340.dp),
                )
                // Step rows 73.5 px apart, first centred at 519 px, button top at 755 px.
                Spacer(Modifier.height(19.dp))
                Step(1, stringResource(R.string.setup_step_scan))
                Step(2, stringResource(if (addingProfile) R.string.add_profile_step else stepTwo(state.flow.stepTwoHint)))
                Step(3, stringResource(R.string.setup_step_done))
                if (found.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    Text(stringResource(R.string.setup_found), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.height(26.dp))
                    found.forEachIndexed { index, server ->
                        FoundServerButton(server, { onFound(server) }, if (index == 0) Modifier.focusRequester(first) else Modifier)
                        Spacer(Modifier.height(8.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                } else {
                    Spacer(Modifier.height(25.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // With a server found, it has the focus; the remote is the next way in.
                    val remoteFocus = if (found.isEmpty()) Modifier.focusRequester(first) else Modifier
                    if (state.flow.phase == Phase.PROBLEM) {
                        FoyarrButton(stringResource(R.string.problem_try_again), onRestart, Modifier.focusRequester(first).testTag("try-again"))
                        FoyarrButton(stringResource(R.string.setup_advanced), onAdvanced, primary = false, modifier = Modifier.testTag("advanced"))
                    } else {
                        FoyarrButton(stringResource(R.string.setup_use_remote), onUseRemote, remoteFocus.testTag("use-remote"))
                        if (addingProfile) {
                            FoyarrButton(stringResource(R.string.menu_cancel), onCancel, primary = false, modifier = Modifier.testTag("cancel"))
                        } else {
                            if (!addingServer) FoyarrButton(stringResource(R.string.setup_invitation), onInvitation, primary = false, modifier = Modifier.testTag("invitation"))
                            FoyarrButton(stringResource(R.string.setup_advanced), onAdvanced, primary = false, modifier = Modifier.testTag("advanced"))
                            if (addingServer) FoyarrButton(stringResource(R.string.menu_cancel), onCancel, primary = false, modifier = Modifier.testTag("cancel"))
                        }
                    }
                }
                Status(state, Modifier.padding(top = 8.dp))
            }
            // The design keeps 160 px to the right of the QR card, not the 96 px side margin.
            Column(Modifier.padding(top = 45.dp, end = 32.dp).width(260.dp)) {
                // Above the code, where nothing moves when servers are found.
                Wordmark(WORDMARK, Modifier.testTag("wordmark"))
                Spacer(Modifier.height(60.dp - WORDMARK))
                QrCard(state, Modifier.size(260.dp))
                Spacer(Modifier.height(17.dp))
                ManualHint(state)
            }
        }
    }
    LaunchedEffect(found.isNotEmpty()) { if (found.isNotEmpty() && !memory.restored) runCatching { first.requestFocus() } }
    InitialFocus(first, state.flow.phase == Phase.PROBLEM, memory = memory)
}

@Composable
private fun ExpiredLayout(state: SignInUiState, resume: ResumeHint?, onUseRemote: () -> Unit, onRestart: () -> Unit, onAdvanced: () -> Unit, onLater: () -> Unit, modifier: Modifier, seerr: Boolean) {
    // NetBird ends every sign-in after a day, so the header that avoids it is one press away.
    val netBird = !seerr && (state.flow.proxyKind == ProxyLogin.Kind.NETBIRD || (state.flow.problem as? Problem.Unsupported)?.reason?.needsHeader == true)
    val first = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    FocusFrameHost(modifier.fillMaxSize().background(FoyarrColors.Background), memory = memory) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = FoyarrDimens.SideMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Positions from docs/design/03-expired.png: title top 365 px, QR card centred.
            Column(Modifier.weight(1f).padding(end = 40.dp).align(Alignment.Top).padding(top = 180.dp)) {
                Text(stringResource(if (seerr) R.string.seerr_sign_in_title else R.string.expired_title), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
                Spacer(Modifier.height(12.dp))
                val text = resume?.let { stringResource(R.string.expired_text, it.title, it.position) } ?: stringResource(if (seerr) R.string.seerr_sign_in_text else R.string.expired_text_plain)
                Text(text, style = FoyarrType.Step, color = FoyarrColors.TextSecondary, modifier = Modifier.widthIn(max = 420.dp))
                Spacer(Modifier.height(30.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (state.flow.phase == Phase.PROBLEM) {
                        FoyarrButton(stringResource(R.string.problem_try_again), onRestart, Modifier.focusRequester(first))
                    } else {
                        FoyarrButton(stringResource(R.string.setup_use_remote), onUseRemote, Modifier.focusRequester(first).testTag("use-remote"))
                    }
                    if (netBird) FoyarrButton(stringResource(R.string.setup_advanced), onAdvanced, primary = false, modifier = Modifier.testTag("advanced"))
                    FoyarrButton(stringResource(R.string.expired_later), onLater, primary = false, modifier = Modifier.testTag("later"))
                }
                Status(state, Modifier.padding(top = 16.dp))
                if (netBird && state.flow.phase != Phase.PROBLEM) {
                    Text(stringResource(R.string.expired_netbird), style = FoyarrType.Body, color = FoyarrColors.TextMuted, modifier = Modifier.widthIn(max = 420.dp).testTag("expired-netbird"))
                }
            }
            QrCard(state, Modifier.padding(end = 32.dp).size(220.dp))
        }
    }
    InitialFocus(first, state.flow.phase == Phase.PROBLEM, memory = memory)
}

/** A server found on the Wi-Fi: its name, and the address that will be used (checked to answer). */
@Composable
private fun FoundServerButton(server: DiscoveredServer, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(FoyarrDimens.ButtonRadius)
    Row(
        modifier
            .widthIn(min = 300.dp, max = 460.dp)
            .height(FoyarrDimens.ButtonHeight)
            .focusFrame(FoyarrDimens.ButtonRadius)
            .remoteClickable { onClick() }
            .clip(shape)
            .background(FoyarrColors.SecondaryButton)
            .padding(horizontal = 19.dp)
            .testTag("found-${server.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(server.name, style = FoyarrType.Button, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(16.dp))
        Text(
            displayAddress(server.address),
            style = FoyarrType.Button.copy(fontWeight = FontWeight.Normal),
            color = FoyarrColors.TextSecondary,
            maxLines = 1,
            modifier = Modifier.testTag("found-${server.id}-address"),
        )
    }
}

/** "192.168.1.5:8096", "media.example.com/jellyfin": the scheme only when it is not plain http. */
internal fun displayAddress(address: io.github.blackrelaxoo.foyarr.core.network.ServerAddress): String {
    val url = address.baseUrl
    val defaultPort = url.port == okhttp3.HttpUrl.defaultPort(url.scheme)
    val host = if (':' in url.host) "[${url.host}]" else url.host
    val text = host + (if (defaultPort) "" else ":${url.port}") + url.encodedPath.trimEnd('/')
    return if (url.scheme == "https") "https://$text" else text
}

@Composable
private fun Step(number: Int, text: String) {
    Row(Modifier.height(36.75.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(number.toString(), style = FoyarrType.Step.copy(fontWeight = FontWeight.SemiBold), color = FoyarrColors.Text, modifier = Modifier.width(29.dp))
        Text(text, style = FoyarrType.Step, color = FoyarrColors.Text)
    }
}

/** One muted line for what is happening now, or the problem. */
@Composable
private fun Status(state: SignInUiState, modifier: Modifier = Modifier) {
    val flow = state.flow
    val text = when {
        state.noNetwork -> stringResource(R.string.setup_no_network)
        flow.phase == Phase.PROBLEM -> flow.problem?.let { problemText(it) }
        flow.phase == Phase.CHECKING_SERVER -> stringResource(R.string.setup_checking)
        flow.phase == Phase.PROXY_SIGN_IN -> stringResource(R.string.setup_signing_in)
        flow.phase == Phase.REMOTE_KEYBOARD -> stringResource(R.string.setup_remote_keyboard)
        flow.phase == Phase.VERIFYING -> stringResource(R.string.setup_verifying)
        flow.phase == Phase.SIGNED_IN -> when (val profile = state.profile) {
            is ProfileSignIn.State.WaitingForPhone -> stringResource(R.string.setup_jellyfin_login)
            ProfileSignIn.State.SigningIn -> stringResource(R.string.setup_verifying)
            is ProfileSignIn.State.QuickConnect -> stringResource(R.string.setup_quick_connect, profile.code)
            is ProfileSignIn.State.Done -> stringResource(R.string.setup_profile_added, profile.profile.name)
            else -> flow.server?.let { stringResource(R.string.setup_signed_in, it.name) }
        }
        flow.phoneConnected -> stringResource(R.string.setup_phone_connected)
        else -> null
    }
    Box(modifier.heightIn(min = 40.dp).widthIn(max = 460.dp).testTag("status")) {
        // The proxy's sign-in, or the profile's, is through.
        val done = flow.phase == Phase.SIGNED_IN && (state.profile == null || state.profile is ProfileSignIn.State.Done)
        if (text != null) Row(verticalAlignment = Alignment.CenterVertically) {
            if (done) Text("✓", style = FoyarrType.Body.copy(fontWeight = FontWeight.Bold), color = LocalAccent.current, modifier = Modifier.padding(end = 8.dp).testTag("signed-in-check"))
            Text(text, style = FoyarrType.Body, color = if (flow.phase == Phase.PROBLEM || state.noNetwork) FoyarrColors.Text else FoyarrColors.TextMuted)
        }
    }
}

@Composable
private fun QrCard(state: SignInUiState, modifier: Modifier) {
    Box(
        modifier.background(FoyarrColors.Text, RoundedCornerShape(8.dp)).padding(23.dp).testTag("qr"),
        contentAlignment = Alignment.Center,
    ) {
        state.qrContent?.let { QrCode(it, Modifier.fillMaxSize()) }
    }
}

@Composable
private fun ManualHint(state: SignInUiState) {
    val address = state.lanAddress ?: return
    val template = stringResource(R.string.setup_manual, "\u0001", "\u0002")
    val text = buildAnnotatedString {
        template.split('\u0001', '\u0002').forEachIndexed { index, part ->
            append(part)
            when (index) {
                0 -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = FoyarrColors.Text)) { append(address) }
                1 -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = FoyarrColors.Text)) { append(state.code) }
            }
        }
    }
    Text(text, style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.fillMaxWidth().testTag("manual"))
}

@Composable
private fun FullScreenBrowser(browser: WebViewLoginBrowser, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    AndroidView(
        factory = { browser.webView.also { view -> (view.parent as? android.view.ViewGroup)?.removeView(view) } },
        modifier = Modifier.fillMaxSize().testTag("browser"),
        update = { it.requestFocus() },
    )
}

private fun stepTwo(hint: StepTwoHint) = when (hint) {
    StepTwoHint.EMAIL_AND_CODE -> R.string.setup_step_email_code
    StepTwoHint.CREDENTIALS -> R.string.setup_step_credentials
    StepTwoHint.CODE -> R.string.setup_step_code
    StepTwoHint.GENERIC -> R.string.setup_step_generic
    StepTwoHint.PASSWORD -> R.string.setup_step_password
    StepTwoHint.PIN -> R.string.setup_step_pin
}

@Composable
fun problemText(problem: Problem): String = when (problem) {
    Problem.InvalidAddress -> stringResource(R.string.problem_invalid_address)
    is Problem.Unreachable -> stringResource(
        when (problem.reason) {
            UnreachableReason.TIMEOUT -> R.string.problem_timeout
            UnreachableReason.HOST_NOT_FOUND -> R.string.problem_host_not_found
            UnreachableReason.TLS -> R.string.problem_tls
            UnreachableReason.CONNECTION_REFUSED -> R.string.problem_refused
            UnreachableReason.OTHER -> R.string.problem_unreachable
            UnreachableReason.PRIVATE_NETWORK -> R.string.problem_private_network
        },
    )
    is Problem.NotJellyfin -> stringResource(R.string.problem_not_jellyfin)
    Problem.NotSeerr -> stringResource(R.string.seerr_not_seerr)
    is Problem.OldServer -> stringResource(R.string.problem_old_server, problem.version)
    Problem.ProxyStillBlocking -> stringResource(R.string.problem_still_blocking)
    is Problem.InvitationExpired -> stringResource(
        R.string.problem_invitation_expired,
        java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.LONG).withLocale(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]).format(problem.lastDay),
    )
    is Problem.Unsupported -> stringResource(
        when (problem.reason) {
            UnsupportedReason.GOOGLE -> R.string.problem_google
            UnsupportedReason.PASSKEY -> R.string.problem_passkey
            UnsupportedReason.BASIC_AUTH -> R.string.problem_basic_auth
            UnsupportedReason.NETBIRD_GOOGLE -> R.string.problem_netbird_google
            UnsupportedReason.NETBIRD_HEADER -> R.string.problem_netbird_header
            UnsupportedReason.NETBIRD_HEADER_WRONG -> R.string.problem_netbird_header_wrong
            UnsupportedReason.NETBIRD_AUTHORIZATION -> R.string.problem_netbird_authorization
            UnsupportedReason.NETBIRD_TOO_MANY -> R.string.problem_netbird_too_many
            UnsupportedReason.NETBIRD_DENIED -> R.string.problem_netbird_denied
            UnsupportedReason.NETBIRD_PENDING -> R.string.problem_netbird_pending
            UnsupportedReason.NETBIRD_NOT_FOUND -> R.string.problem_netbird_not_found
            UnsupportedReason.NETBIRD_FORBIDDEN -> R.string.problem_netbird_forbidden
        },
    )
}
