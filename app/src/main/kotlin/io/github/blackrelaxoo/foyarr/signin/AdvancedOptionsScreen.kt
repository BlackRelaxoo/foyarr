package io.github.blackrelaxoo.foyarr.signin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTextField
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.network.CustomHeader
import io.github.blackrelaxoo.foyarr.core.network.JellyfinAuthorization
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress

/**
 * Server address plus a service token (custom headers) that replaces the proxy's interactive
 * sign-in. Presets fill in the header names of Pangolin, Cloudflare and NetBird.
 */
@Composable
fun AdvancedOptionsScreen(current: ServerConfig?, onSave: (ServerConfig) -> Unit, onCancel: () -> Unit) {
    BackHandler(onBack = onCancel)
    var address by rememberSaveable { mutableStateOf(current?.address?.toString().orEmpty()) }
    var name1 by rememberSaveable { mutableStateOf(current?.customHeaders?.getOrNull(0)?.name.orEmpty()) }
    var value1 by rememberSaveable { mutableStateOf(current?.customHeaders?.getOrNull(0)?.value.orEmpty()) }
    var name2 by rememberSaveable { mutableStateOf(current?.customHeaders?.getOrNull(1)?.name.orEmpty()) }
    var value2 by rememberSaveable { mutableStateOf(current?.customHeaders?.getOrNull(1)?.value.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    val presets = remember { FocusRequester() }

    fun preset(preset: HeaderPreset?) {
        name1 = preset?.headerNames?.get(0).orEmpty()
        name2 = preset?.headerNames?.get(1).orEmpty()
        if (preset == null) { value1 = ""; value2 = "" }
    }

    fun save() {
        val parsed = ServerAddress.parse(address)
        if (parsed == null) {
            invalid = true
            return
        }
        val headers = listOf(name1 to value1, name2 to value2)
            .map { (n, v) -> CustomHeader(n, v).cleaned() }
            .filter { it.name.isNotEmpty() && it.value.isNotEmpty() }
        // Jellyfin's own sign-in travels in this one; NetBird offers it as "Basic Auth" and "Bearer".
        if (headers.any { it.name.equals(JellyfinAuthorization.HEADER, ignoreCase = true) }) {
            refused = true
            return
        }
        onSave(current?.takeIf { it.address == parsed }?.copy(customHeaders = headers) ?: ServerConfig(parsed, headers))
    }

    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = FoyarrDimens.SideMargin, vertical = 40.dp),
        ) {
            Text(stringResource(R.string.advanced_title), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
            Spacer(Modifier.height(20.dp))
            Label(stringResource(R.string.advanced_server))
            FoyarrTextField(
                address, { address = it; invalid = false },
                placeholder = stringResource(R.string.address_hint),
                keyboardType = KeyboardType.Uri,
                modifier = Modifier.width(460.dp).focusRequester(first).focusProperties { down = presets }.testTag("advanced-address"),
            )
            if (invalid) Text(stringResource(R.string.problem_invalid_address), style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(18.dp))
            Label(stringResource(R.string.advanced_headers))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FoyarrButton(stringResource(R.string.advanced_preset_none), { preset(null) }, primary = false, modifier = Modifier.focusRequester(presets).testTag("preset-none"))
                FoyarrButton(stringResource(R.string.advanced_preset_pangolin), { preset(HeaderPreset.PANGOLIN) }, primary = false, modifier = Modifier.testTag("preset-pangolin"))
                FoyarrButton(stringResource(R.string.advanced_preset_cloudflare), { preset(HeaderPreset.CLOUDFLARE) }, primary = false, modifier = Modifier.testTag("preset-cloudflare"))
                FoyarrButton(stringResource(R.string.advanced_preset_netbird), { preset(HeaderPreset.NETBIRD) }, primary = false, modifier = Modifier.testTag("preset-netbird"))
            }
            Spacer(Modifier.height(12.dp))
            HeaderRow(name1, { name1 = it; refused = false }, value1, { value1 = it }, "header-1")
            Spacer(Modifier.height(10.dp))
            HeaderRow(name2, { name2 = it; refused = false }, value2, { value2 = it }, "header-2")
            Spacer(Modifier.height(12.dp))
            if (refused) Text(stringResource(R.string.advanced_header_refused), style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.widthIn(max = 560.dp).padding(bottom = 8.dp).testTag("advanced-refused"))
            if (name1 == HeaderPreset.NETBIRD.headerNames[0]) {
                Text(stringResource(R.string.advanced_netbird), style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.widthIn(max = 560.dp).padding(bottom = 8.dp).testTag("advanced-netbird"))
            }
            Text(stringResource(R.string.advanced_note), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.widthIn(max = 560.dp))
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FoyarrButton(stringResource(R.string.advanced_save), ::save, modifier = Modifier.testTag("advanced-save"))
                FoyarrButton(stringResource(R.string.advanced_cancel), onCancel, primary = false)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

@Composable
private fun Label(text: String) {
    Text(text, style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
internal fun HeaderRow(name: String, onName: (String) -> Unit, value: String, onValue: (String) -> Unit, tag: String, hint: String = stringResource(R.string.advanced_header_value)) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FoyarrTextField(name, onName, placeholder = stringResource(R.string.advanced_header_name), modifier = Modifier.width(230.dp).testTag("$tag-name"))
        FoyarrTextField(
            value, onValue,
            placeholder = hint,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Next,
            modifier = Modifier.width(330.dp).testTag("$tag-value"),
        )
    }
}
