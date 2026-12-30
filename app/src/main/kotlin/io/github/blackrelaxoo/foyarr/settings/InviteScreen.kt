package io.github.blackrelaxoo.foyarr.settings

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.auth.invite.Invitation
import io.github.blackrelaxoo.foyarr.core.auth.invite.InvitationLink
import io.github.blackrelaxoo.foyarr.core.auth.invite.ProxyHint
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.signin.QrCode
import java.net.InetAddress
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The page that explains the install to the guest. Works once the repository is public. */
const val INVITE_PAGE = "https://blackrelaxoo.github.io/foyarr/invite/"

/** How long an invitation can be used, in days; null: no end. 7 is the default. */
val INVITE_VALIDITY: List<Int?> = listOf(7, 30, null, 1)

/** Why a guest away from home might not reach [server] with this invitation. */
enum class InviteWarning { HOME_ONLY, EXTRA_HEADERS }

fun inviteWarnings(server: ServerConfig): List<InviteWarning> = buildList {
    if (isHomeOnly(server.address.host)) add(InviteWarning.HOME_ONLY)
    // Service tokens and other headers stay on this TV; the guest has to sign in another way.
    if (server.customHeaders.isNotEmpty()) add(InviteWarning.EXTRA_HEADERS)
}

/** True for addresses that only work inside a home network: private IPs, .local, single names. */
fun isHomeOnly(host: String): Boolean {
    val name = host.trim('[', ']').lowercase()
    val literal = name.matches(Regex("[0-9.]+")) || name.contains(':')
    if (!literal) return !name.contains('.') || HOME_SUFFIXES.any { name.endsWith(it) }
    val address = runCatching { InetAddress.getByName(name) }.getOrNull() ?: return false
    val bytes = address.address
    return address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress ||
        (bytes.size == 16 && (bytes[0].toInt() and 0xFE) == 0xFC) || // IPv6 unique local, fc00::/7
        (bytes.size == 4 && bytes[0].toInt() and 0xFF == 100 && bytes[1].toInt() and 0xC0 == 64) // CGNAT, e.g. NetBird or Tailscale
}

private val HOME_SUFFIXES = listOf(".local", ".lan", ".home", ".home.arpa", ".internal", ".localdomain")

fun invitationFor(server: ServerConfig, validDays: Int?, today: LocalDate): Invitation = Invitation(
    address = server.address,
    serverName = server.name ?: server.label,
    proxy = when (server.proxy) {
        "CLOUDFLARE_ACCESS" -> ProxyHint.CLOUDFLARE_ACCESS
        "NETBIRD" -> ProxyHint.NETBIRD
        null -> ProxyHint.NONE
        else -> ProxyHint.OTHER
    },
    expires = validDays?.let { today.plusDays(it.toLong()) },
)

/** "Invite someone" (IDEAS I1): a QR code and the link, for Jellyfin admins. */
@Composable
fun InviteScreen(server: ServerConfig, onBack: () -> Unit, today: LocalDate = LocalDate.now()) {
    BackHandler(onBack = onBack)
    var validityIndex by rememberSaveable { mutableIntStateOf(0) }
    val validDays = INVITE_VALIDITY[validityIndex]
    val invitation = invitationFor(server, validDays, today)
    val link = InvitationLink.create(INVITE_PAGE, invitation)
    val warnings = inviteWarnings(server)
    val locale = LocalConfiguration.current.locales[0]
    val first = remember { FocusRequester() }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
        Row(
            Modifier.align(Alignment.CenterStart).padding(horizontal = FoyarrDimens.SideMargin),
            horizontalArrangement = Arrangement.spacedBy(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.widthIn(max = 470.dp)) {
                Text(stringResource(R.string.invite_title), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
                Spacer(Modifier.height(14.dp))
                Text(
                    stringResource(R.string.invite_text, server.displayName),
                    style = FoyarrType.Step,
                    color = FoyarrColors.TextSecondary,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    if (validDays == null) {
                        stringResource(R.string.invite_valid_forever)
                    } else {
                        stringResource(R.string.invite_valid_until, invitation.expires!!.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)))
                    },
                    style = FoyarrType.Body,
                    color = FoyarrColors.TextSecondary,
                    modifier = Modifier.testTag("invite-valid"),
                )
                warnings.forEach { warning ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(
                            when (warning) {
                                InviteWarning.HOME_ONLY -> R.string.invite_warning_home
                                InviteWarning.EXTRA_HEADERS -> R.string.invite_warning_headers
                            },
                        ),
                        style = FoyarrType.Body,
                        color = FoyarrColors.Text,
                        modifier = Modifier.testTag("invite-warning-${warning.name.lowercase()}"),
                    )
                }
                Spacer(Modifier.height(22.dp))
                FoyarrButton(
                    text = stringResource(R.string.invite_validity) + ": " + (
                        validDays?.let { pluralStringResource(R.plurals.invite_days, it, it) } ?: stringResource(R.string.invite_no_end)
                        ),
                    onClick = { validityIndex = (validityIndex + 1) % INVITE_VALIDITY.size },
                    modifier = Modifier.focusRequester(first).testTag("invite-validity"),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.invite_single_use),
                    style = FoyarrType.Body,
                    color = FoyarrColors.TextSecondary,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(260.dp).background(FoyarrColors.Text, RoundedCornerShape(8.dp)).padding(18.dp).testTag("invite-qr"),
                ) { QrCode(link, Modifier.fillMaxSize()) }
                Spacer(Modifier.height(14.dp))
                Text(
                    link.substringBefore('#'),
                    style = FoyarrType.Body,
                    color = FoyarrColors.TextSecondary,
                    maxLines = 1,
                    modifier = Modifier.width(260.dp).testTag("invite-link"),
                )
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}
