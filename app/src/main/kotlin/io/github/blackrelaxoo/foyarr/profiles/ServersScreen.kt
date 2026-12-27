package io.github.blackrelaxoo.foyarr.profiles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings
import io.github.blackrelaxoo.foyarr.core.data.settings.ProfileOrder
import io.github.blackrelaxoo.foyarr.core.data.settings.StartScreen
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTextField
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.settings.SettingGroup
import io.github.blackrelaxoo.foyarr.settings.SettingLine
import io.github.blackrelaxoo.foyarr.settings.SettingsList

/** What can be done on "Servers and profiles". */
class ServerActions(
    val rename: (ServerConfig) -> Unit,
    val move: (ServerConfig, Int) -> Unit,
    val remove: (ServerConfig) -> Unit,
    val add: () -> Unit,
    val diagnostics: () -> Unit,
    val changeDevice: ((DeviceSettings) -> DeviceSettings) -> Unit,
)

/**
 * "Servers and profiles", reached by holding OK on "+" of the picker: the saved servers (rename,
 * order, remove), "Add a server", the picker's order and what the app opens with.
 */
@Composable
fun ServersScreen(
    servers: List<ServerConfig>,
    current: ServerConfig?,
    profileCounts: Map<String, Int>,
    device: DeviceSettings,
    actions: ServerActions,
    onBack: () -> Unit,
) {
    // "Remove" asks for a second OK on the same line before anything happens.
    var armed by remember { mutableStateOf<String?>(null) }
    val several = servers.size > 1
    val serverGroups = servers.mapIndexed { index, server ->
        val count = profileCounts[server.key] ?: 0
        val title = buildString {
            append(server.displayName)
            if (several && server.key == current?.key) append(" · ").append(stringResource(R.string.servers_in_use))
        }
        SettingGroup(
            title,
            buildList {
                add(
                    SettingLine(
                        label = stringResource(R.string.servers_rename),
                        value = server.displayName,
                        tag = "server-rename-${server.key}",
                        description = server.version?.let { stringResource(R.string.servers_details, it, pluralProfiles(count)) },
                    ) { actions.rename(server) },
                )
                if (several && index > 0) add(SettingLine(stringResource(R.string.servers_move_up), null, "server-up-${server.key}") { actions.move(server, -1) })
                if (several && index < servers.lastIndex) add(SettingLine(stringResource(R.string.servers_move_down), null, "server-down-${server.key}") { actions.move(server, 1) })
                val confirming = armed == server.key
                add(
                    SettingLine(
                        label = stringResource(if (confirming) R.string.servers_remove_confirm else R.string.servers_remove),
                        value = null,
                        tag = "server-remove-${server.key}",
                        description = stringResource(R.string.servers_remove_text, pluralProfiles(count)),
                    ) {
                        if (confirming) {
                            armed = null
                            actions.remove(server)
                        } else {
                            armed = server.key
                        }
                    },
                )
            },
        )
    }
    val tv = SettingGroup(
        stringResource(R.string.servers_group_tv),
        listOf(
            SettingLine(stringResource(R.string.servers_add), null, "servers-add", stringResource(R.string.servers_add_text)) { actions.add() },
            SettingLine(
                label = stringResource(R.string.setting_profile_order),
                value = stringResource(
                    when (device.profileOrder) {
                        ProfileOrder.ADDED -> R.string.profile_order_added
                        ProfileOrder.LAST_USED -> R.string.profile_order_last_used
                        ProfileOrder.NAME -> R.string.profile_order_name
                    },
                ),
                tag = "setting-profile-order",
            ) { actions.changeDevice { it.copy(profileOrder = ProfileOrder.entries[(it.profileOrder.ordinal + 1) % ProfileOrder.entries.size]) } },
            SettingLine(
                label = stringResource(R.string.setting_start),
                value = stringResource(
                    when (device.startScreen) {
                        StartScreen.AUTO -> R.string.start_auto
                        StartScreen.ALWAYS_ASK -> R.string.start_ask
                        StartScreen.LAST_PROFILE -> R.string.start_last
                    },
                ),
                tag = "setting-start",
                description = stringResource(
                    when (device.startScreen) {
                        StartScreen.AUTO -> R.string.start_auto_text
                        StartScreen.ALWAYS_ASK -> R.string.start_ask_text
                        StartScreen.LAST_PROFILE -> R.string.start_last_text
                    },
                ),
            ) { actions.changeDevice { it.copy(startScreen = StartScreen.entries[(it.startScreen.ordinal + 1) % StartScreen.entries.size]) } },
            SettingLine(stringResource(R.string.diag_title), null, "servers-diagnostics") { actions.diagnostics() },
        ),
    )
    SettingsList(title = stringResource(R.string.servers_title), groups = serverGroups + tv, onBack = onBack)
}

@Composable
private fun pluralProfiles(count: Int): String = androidx.compose.ui.res.pluralStringResource(R.plurals.servers_profiles, count, count)

/** "New profile" with several servers: which server it is for, or a new one. */
@Composable
fun ChooseServerScreen(servers: List<ServerConfig>, onChoose: (ServerConfig) -> Unit, onAddServer: () -> Unit, onBack: () -> Unit) {
    SettingsList(
        title = stringResource(R.string.choose_server_title),
        groups = listOf(
            SettingGroup(
                null,
                servers.map { server -> SettingLine(server.displayName, null, "choose-${server.key}") { onChoose(server) } } +
                    SettingLine(stringResource(R.string.servers_add), null, "choose-add-server") { onAddServer() },
            ),
        ),
        onBack = onBack,
    )
}

/** The server's name on this TV, typed with the remote. Empty brings back Jellyfin's name. */
@Composable
fun RenameServerScreen(server: ServerConfig, onSave: (String) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var text by rememberSaveable { mutableStateOf(server.label ?: server.displayName) }
    val field = remember { FocusRequester() }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = FoyarrDimens.SideMargin)) {
            Text(stringResource(R.string.servers_rename), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.servers_rename_text, server.name ?: server.displayName), style = FoyarrType.Step, color = FoyarrColors.TextSecondary)
            Spacer(Modifier.height(24.dp))
            FoyarrTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = server.name ?: server.displayName,
                imeAction = ImeAction.Done,
                onImeAction = { onSave(text) },
                modifier = Modifier.width(420.dp).focusRequester(field).testTag("server-name"),
            )
            Spacer(Modifier.height(20.dp))
            FoyarrButton(stringResource(R.string.servers_save), { onSave(text) }, Modifier.testTag("server-name-save"))
        }
    }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
}
