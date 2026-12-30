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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.HeaderPreset
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrCheck
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrConfig
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrPlugin
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTextField
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.network.CustomHeader
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.signin.HeaderRow
import kotlinx.coroutines.launch

/**
 * The Seerr (formerly Jellyseerr) connected directly: address and API key, entered once by an admin
 * (IDEAS C5), and the service token of a proxy of its own in front of it. Checked before saving. What
 * is secret is never shown again; leaving its field empty keeps it.
 */
@Composable
fun SeerrScreen(
    current: SeerrConfig?,
    check: suspend (SeerrConfig) -> SeerrCheck,
    onSave: (SeerrConfig?) -> Unit,
    onBack: () -> Unit,
    /** The proxy in front of Seerr wants a sign-in: on the phone, for what was entered. */
    onSignIn: (SeerrConfig) -> Unit = {},
    /** Back from that sign-in: does it work now? */
    checkAtOnce: Boolean = false,
) {
    BackHandler(onBack = onBack)
    var address by remember { mutableStateOf(current?.address?.toString().orEmpty()) }
    var key by remember { mutableStateOf("") }
    val saved = current?.headers.orEmpty()
    var name1 by remember { mutableStateOf(saved.getOrNull(0)?.name.orEmpty()) }
    var value1 by remember { mutableStateOf("") }
    var name2 by remember { mutableStateOf(saved.getOrNull(1)?.name.orEmpty()) }
    var value2 by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<Int?>(null) }
    var checking by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf<SeerrConfig?>(null) }
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    val presets = remember { FocusRequester() }
    val signIn = remember { FocusRequester() }
    /** A value left empty stays the saved one of the same header; without either there is no such header. */
    fun header(name: String, value: String): CustomHeader? = CustomHeader(name, value).cleaned().let { entered ->
        if (entered.name.isEmpty()) null else if (entered.value.isNotEmpty()) entered else saved.firstOrNull { it.name == entered.name }
    }
    fun entered(): SeerrConfig? {
        val server = ServerAddress.parse(address) ?: return null
        val secret = key.trim().ifEmpty { current?.apiKey.orEmpty() }
        return if (secret.isEmpty()) null else SeerrConfig(server, secret, listOfNotNull(header(name1, value1), header(name2, value2)))
    }
    fun save() {
        if (checking) return
        val config = entered()
        blocked = null
        if (config == null) {
            message = R.string.seerr_incomplete
            return
        }
        // Seerr reads its own key from this one, and NetBird would take it away.
        if (config.headers.any { it.name.equals("X-Api-Key", ignoreCase = true) }) {
            message = R.string.seerr_header_refused
            return
        }
        checking = true
        message = R.string.seerr_checking
        scope.launch {
            val result = check(config)
            checking = false
            if (result == SeerrCheck.PROXY) blocked = config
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
    fun preset(preset: HeaderPreset?) {
        name1 = preset?.headerNames?.get(0).orEmpty()
        name2 = preset?.headerNames?.get(1).orEmpty()
        value1 = ""
        value2 = ""
    }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("seerr")) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = FoyarrDimens.SideMargin, vertical = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.setting_seerr), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
            Text(stringResource(R.string.seerr_text), style = FoyarrType.Step, color = FoyarrColors.TextSecondary, modifier = Modifier.widthIn(max = 640.dp))
            FoyarrTextField(
                address, { address = it }, Modifier.width(460.dp).focusRequester(first).testTag("seerr-address"),
                placeholder = stringResource(R.string.seerr_address), keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next,
            )
            FoyarrTextField(
                key, { key = it }, Modifier.width(460.dp).focusProperties { down = presets }.testTag("seerr-key"),
                placeholder = stringResource(if (current == null) R.string.seerr_key else R.string.seerr_key_kept),
                imeAction = ImeAction.Done, onImeAction = ::save, password = true,
            )
            Text(stringResource(R.string.seerr_headers), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FoyarrButton(stringResource(R.string.advanced_preset_none), { preset(null) }, primary = false, modifier = Modifier.focusRequester(presets).testTag("preset-none"))
                FoyarrButton(stringResource(R.string.advanced_preset_pangolin), { preset(HeaderPreset.PANGOLIN) }, primary = false, modifier = Modifier.testTag("preset-pangolin"))
                FoyarrButton(stringResource(R.string.advanced_preset_cloudflare), { preset(HeaderPreset.CLOUDFLARE) }, primary = false, modifier = Modifier.testTag("preset-cloudflare"))
                FoyarrButton(stringResource(R.string.advanced_preset_netbird), { preset(HeaderPreset.NETBIRD) }, primary = false, modifier = Modifier.testTag("preset-netbird"))
            }
            if (name1.isNotEmpty() || name2.isNotEmpty()) {
                val kept = stringResource(R.string.seerr_header_kept)
                val empty = stringResource(R.string.advanced_header_value)
                HeaderRow(name1, { name1 = it }, value1, { value1 = it }, "seerr-header-1", if (saved.any { it.name == name1 }) kept else empty)
                HeaderRow(name2, { name2 = it }, value2, { value2 = it }, "seerr-header-2", if (saved.any { it.name == name2 }) kept else empty)
            }
            message?.let { Text(stringResource(it), style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.widthIn(max = 640.dp).testTag("seerr-message")) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                blocked?.let { config -> FoyarrButton(stringResource(R.string.seerr_sign_in), { onSignIn(config) }, Modifier.focusRequester(signIn).testTag("seerr-sign-in")) }
                FoyarrButton(stringResource(R.string.servers_save), ::save, Modifier.testTag("seerr-save"), primary = blocked == null)
                if (current != null) FoyarrButton(stringResource(R.string.seerr_remove), { onSave(null) }, Modifier.testTag("seerr-remove"), primary = false)
            }
            Text(stringResource(R.string.seerr_plugin_better), style = FoyarrType.Body, color = FoyarrColors.TextMuted, modifier = Modifier.widthIn(max = 640.dp).padding(top = 4.dp))
        }
    }
    LaunchedEffect(Unit) {
        runCatching { first.requestFocus() }
        if (checkAtOnce && current != null) save()
    }
    // What helps now is one press away.
    LaunchedEffect(blocked) { if (blocked != null) runCatching { signIn.requestFocus() } }
}

/** The plugin Foyarr Companion is on the server: nothing to enter, only how it is. */
@Composable
fun SeerrPluginScreen(
    plugin: SeerrPlugin,
    /** A direct connection from before is still saved on this TV. */
    directly: Boolean,
    check: suspend () -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("seerr-plugin")) {
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = FoyarrDimens.SideMargin), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.setting_seerr), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
            Text(stringResource(R.string.seerr_plugin_text, plugin.version), style = FoyarrType.Step, color = FoyarrColors.TextSecondary, modifier = Modifier.widthIn(max = 640.dp))
            val state = when {
                checking -> R.string.seerr_checking
                plugin.seerr == "not_configured" || (plugin.can.isEmpty() && plugin.seerr != "key_rejected" && plugin.seerr != "unreachable") -> R.string.seerr_plugin_not_set_up
                plugin.seerr == "unreachable" -> R.string.seerr_plugin_unreachable
                plugin.seerr == "key_rejected" -> R.string.seerr_plugin_key
                else -> R.string.seerr_plugin_ok
            }
            Text(stringResource(state), style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.widthIn(max = 640.dp).testTag("seerr-plugin-state"))
            if (directly && plugin.can.isNotEmpty()) {
                Text(stringResource(R.string.seerr_plugin_saved), style = FoyarrType.Body, color = FoyarrColors.TextMuted, modifier = Modifier.widthIn(max = 640.dp).testTag("seerr-plugin-saved"))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FoyarrButton(
                    stringResource(R.string.seerr_plugin_check),
                    {
                        if (!checking) {
                            checking = true
                            scope.launch {
                                check()
                                checking = false
                            }
                        }
                    },
                    Modifier.focusRequester(first).testTag("seerr-plugin-check"),
                )
                if (directly) FoyarrButton(stringResource(R.string.seerr_remove), onRemove, Modifier.testTag("seerr-remove"), primary = false)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}
