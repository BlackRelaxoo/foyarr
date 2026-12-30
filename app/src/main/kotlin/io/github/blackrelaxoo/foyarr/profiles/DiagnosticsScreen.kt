package io.github.blackrelaxoo.foyarr.profiles

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.BuildConfig
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "Help me test": what the owner needs to describe a problem. Shows no server address, and the
 * error lines are the already redacted log entries.
 */
@Composable
fun DiagnosticsScreen(
    server: ServerConfig?,
    onRemoveServer: () -> Unit,
    onBack: () -> Unit,
    playback: String? = null,
    speed: DeviceSettings? = null,
    onReset: () -> Unit = {},
    resetting: Boolean = false,
) {
    // "Remove server" and "Reset app" ask for a second OK on the same button before anything happens.
    var armed by remember { mutableStateOf<String?>(null) }
    BackHandler(onBack = onBack)
    val back = remember { FocusRequester() }
    val errors = remember { AppLog.lastErrors(5) }
    val time = remember { SimpleDateFormat("HH:mm:ss", Locale.ROOT) }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
        // Scrolls when the errors and the explanation below the buttons do not fit.
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = FoyarrDimens.SideMargin, top = 60.dp, end = FoyarrDimens.SideMargin, bottom = 40.dp)) {
            Text(stringResource(R.string.diag_title), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
            Spacer(Modifier.height(20.dp))
            InfoRow(stringResource(R.string.diag_app), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            InfoRow(stringResource(R.string.diag_device), "${Build.MANUFACTURER} ${Build.MODEL}")
            InfoRow(stringResource(R.string.diag_android), "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            InfoRow(stringResource(R.string.diag_server), server?.version ?: "–")
            InfoRow(stringResource(R.string.diag_proxy), proxyText(server))
            // What this device decodes and shows, as sent to the server in the device profile.
            playback?.let { InfoRow(stringResource(R.string.diag_playback), it) }
            // The speed targets of the brief, as last measured on this device.
            if (speed != null) {
                val notMeasured = stringResource(R.string.diag_not_measured)
                InfoRow(
                    stringResource(R.string.diag_home_time),
                    speed.homeMs?.let { stringResource(R.string.diag_home_value, String.format(Locale.getDefault(), "%.1f", it / 1000f)) } ?: notMeasured,
                    "diag-home-time",
                )
                InfoRow(
                    stringResource(R.string.diag_slow_frames),
                    speed.slowFramesPercent?.let { stringResource(R.string.diag_frames_value, String.format(Locale.getDefault(), "%.1f", it)) } ?: notMeasured,
                    "diag-slow-frames",
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.diag_errors), style = FoyarrType.RowTitle, color = FoyarrColors.Text)
            Spacer(Modifier.height(6.dp))
            if (errors.isEmpty()) {
                Text(stringResource(R.string.diag_no_errors), style = FoyarrType.Body, color = FoyarrColors.TextMuted)
            }
            errors.forEach { entry ->
                Text(
                    "${time.format(Date(entry.time))}  ${entry.tag}: ${entry.message}",
                    style = FoyarrType.Small,
                    color = FoyarrColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("diag-error"),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.diag_log_hint), style = FoyarrType.Small, color = FoyarrColors.TextMuted, modifier = Modifier.widthIn(max = 600.dp))
            Spacer(Modifier.height(20.dp))
            Row {
                FoyarrButton(stringResource(R.string.menu_cancel), onBack, Modifier.focusRequester(back).testTag("diag-back"))
                if (server != null) {
                    Spacer(Modifier.width(10.dp))
                    val confirming = armed == REMOVE
                    FoyarrButton(
                        stringResource(if (confirming) R.string.servers_remove_confirm else R.string.menu_remove_server),
                        { if (confirming) onRemoveServer() else armed = REMOVE },
                        primary = false,
                        modifier = Modifier.testTag("diag-remove-server").onFocusChanged { if (!it.isFocused && armed == REMOVE) armed = null },
                    )
                }
                Spacer(Modifier.width(10.dp))
                val confirmingReset = armed == RESET
                FoyarrButton(
                    stringResource(
                        when {
                            resetting -> R.string.diag_resetting
                            confirmingReset -> R.string.diag_reset_confirm
                            else -> R.string.diag_reset
                        },
                    ),
                    { if (resetting) Unit else if (confirmingReset) onReset() else armed = RESET },
                    primary = false,
                    modifier = Modifier.testTag("diag-reset").onFocusChanged { if (!it.isFocused && armed == RESET) armed = null },
                )
            }
            val explain = when (armed) {
                REMOVE -> stringResource(R.string.diag_remove_server_text)
                RESET -> stringResource(R.string.diag_reset_text)
                else -> null
            }
            if (explain != null) {
                Spacer(Modifier.height(10.dp))
                Text(explain, style = FoyarrType.Small, color = FoyarrColors.TextSecondary, modifier = Modifier.widthIn(max = 640.dp).testTag("diag-explain"))
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { back.requestFocus() } }
}

private const val REMOVE = "remove"
private const val RESET = "reset"

@Composable
private fun InfoRow(label: String, value: String, tag: String? = null) {
    Row(Modifier.height(24.dp)) {
        Text(label, style = FoyarrType.Body, color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(300.dp))
        Text(value, style = FoyarrType.Body, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = if (tag != null) Modifier.testTag(tag) else Modifier)
    }
}

@Composable
private fun proxyText(server: ServerConfig?): String = when {
    server == null -> "–"
    server.customHeaders.isNotEmpty() -> stringResource(R.string.diag_proxy_token)
    server.proxy == "CLOUDFLARE_ACCESS" -> stringResource(R.string.diag_proxy_cloudflare)
    server.proxy == "NETBIRD" -> stringResource(R.string.diag_proxy_netbird)
    server.proxy == "GENERIC" -> stringResource(R.string.diag_proxy_generic)
    else -> stringResource(R.string.diag_proxy_none)
}
