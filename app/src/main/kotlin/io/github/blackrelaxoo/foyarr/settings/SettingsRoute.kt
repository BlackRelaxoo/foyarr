package io.github.blackrelaxoo.foyarr.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.BuildConfig
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.SCREENSAVER_AGES
import io.github.blackrelaxoo.foyarr.common.SCREENSAVER_MINUTES
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrCheck
import io.github.blackrelaxoo.foyarr.core.data.settings.Accent
import io.github.blackrelaxoo.foyarr.core.data.settings.AdvancedPlayback
import io.github.blackrelaxoo.foyarr.core.data.settings.BackdropDim
import io.github.blackrelaxoo.foyarr.core.data.settings.BackdropStyle
import io.github.blackrelaxoo.foyarr.core.data.settings.ClockMode
import io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings
import io.github.blackrelaxoo.foyarr.core.data.settings.NextUpMode
import io.github.blackrelaxoo.foyarr.core.data.settings.ProfileSettings
import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind
import io.github.blackrelaxoo.foyarr.core.data.settings.SkipMode
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleStyle
import io.github.blackrelaxoo.foyarr.core.data.settings.WatchedMarks
import io.github.blackrelaxoo.foyarr.core.data.update.Updates
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.network.ClientLogUploader
import io.github.blackrelaxoo.foyarr.core.network.WakeOnLan
import io.github.blackrelaxoo.foyarr.core.player.AndroidSoundCheck
import io.github.blackrelaxoo.foyarr.core.player.AudioOutput
import io.github.blackrelaxoo.foyarr.player.BITRATES
import io.github.blackrelaxoo.foyarr.player.MenuShortcut
import io.github.blackrelaxoo.foyarr.player.SubtitleSample
import io.github.blackrelaxoo.foyarr.player.bitrateName
import io.github.blackrelaxoo.foyarr.player.delayText
import io.github.blackrelaxoo.foyarr.player.outputName
import io.github.blackrelaxoo.foyarr.player.segmentName
import io.github.blackrelaxoo.foyarr.player.styleActions
import io.github.blackrelaxoo.foyarr.remote.PhoneRemoteScreen
import io.github.blackrelaxoo.foyarr.requests.rememberSeerr
import io.github.blackrelaxoo.foyarr.update.UpdateRoute
import kotlinx.coroutines.launch

/** Settings: this TV's, then the profile's own. */
@Composable
fun SettingsRoute(
    container: AppContainer,
    profile: Profile,
    onBack: () -> Unit,
    onWake: suspend () -> Boolean = { false },
    onRemoveServer: (String) -> Unit = {},
    onDiagnostics: () -> Unit = {},
    /** Back from the sign-in at Seerr's proxy: its page, which checks again by itself. */
    openSeerr: Boolean = false,
    onSeerrSignIn: () -> Unit = {},
) {
    val device by container.settings.device.collectAsStateWithLifecycle()
    val own by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    val servers by container.servers.servers.collectAsStateWithLifecycle()
    val profiles by container.profiles.profiles.collectAsStateWithLifecycle()
    val server = servers.firstOrNull { it.key == container.serverOf(profile)?.key }
    // Invitations and wake-up only for Jellyfin admins; asked once per visit, they stay hidden if it fails.
    val admin by produceState(false, profile.id) {
        value = try {
            container.library(profile)?.isAdministrator() == true
        } catch (_: ProxyExpiredException) {
            false // The app asks to sign in once more.
        }
    }
    var editingSeerr by remember { mutableStateOf(openSeerr) }
    var editingMac by remember { mutableStateOf(false) }
    var inviting by remember { mutableStateOf(false) }
    // "Remove server" asks for a second OK on the same line.
    var removeArmed by remember { mutableStateOf(false) }
    var sections by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    var soundCheck by remember { mutableStateOf(false) }
    // The lists below a sub-page keep their place and focus while it is open; Back returns there.
    val screens = rememberSaveableStateHolder()
    var assigning by remember { mutableStateOf<MenuShortcut?>(null) }
    var licences by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var phone by remember { mutableStateOf(false) }
    var watching by remember { mutableStateOf(false) }
    var updating by remember { mutableStateOf(false) }
    if (phone) {
        PhoneRemoteScreen(container.phoneRemote, onBack = { phone = false })
        return
    }
    if (licences) {
        LicencesScreen(onBack = { licences = false })
        return
    }
    assigning?.let { target ->
        RemoteKeyScreen(
            title = stringResource(keyLabel(target)),
            current = device.keyFor(target),
            onChosen = { code ->
                container.settings.updateDevice { it.withKey(target, code) }
                assigning = null
            },
            onBack = { assigning = null },
        )
        return
    }
    if (advanced) {
        val reported = remember { container.capabilities }
        val changeAdvanced: ((AdvancedPlayback) -> AdvancedPlayback) -> Unit = { change -> container.settings.updateDevice { it.copy(advanced = change(it.advanced)) } }
        if (soundCheck) {
            val context = LocalContext.current
            val player = remember { AndroidSoundCheck(context) }
            SoundCheckScreen(
                advanced = device.advanced,
                passthrough = reported.audioPassthrough,
                decoders = reported.audioDecoders,
                player = player,
                change = changeAdvanced,
                onBack = { soundCheck = false },
            )
            return
        }
        screens.SaveableStateProvider("advanced") {
            AdvancedPlaybackScreen(
                advanced = device.advanced,
                hdr = reported.hdr,
                passthrough = reported.audioPassthrough,
                decoders = reported.audioDecoders,
                change = changeAdvanced,
                onBack = {
                    advanced = false
                    screens.removeState("advanced") // opened again, it starts at the top
                },
                onSoundCheck = { soundCheck = true },
            )
        }
        return
    }
    if (sections) {
        HomeSectionsScreen(own.homeSections, change = { change -> container.settings.updateProfile(profile.id) { it.copy(homeSections = change(it.homeSections)) } }, liveTv = own.liveTv, requests = rememberSeerr(container, profile) != null, onBack = { sections = false })
        return
    }
    if (inviting && server != null) {
        InviteScreen(server = server, onBack = { inviting = false })
        return
    }
    val seerr by container.seerrStore.configs.collectAsStateWithLifecycle()
    val plugins by container.seerrStore.plugins.collectAsStateWithLifecycle()
    val plugin = server?.let { plugins[it.key] }
    if (editingSeerr && server != null && plugin != null) {
        SeerrPluginScreen(
            plugin = plugin,
            directly = seerr[server.key] != null,
            check = { container.checkPlugin(profile) },
            onRemove = { container.seerrStore.save(server.key, null) },
            onBack = { editingSeerr = false },
        )
        return
    }
    if (editingSeerr && server != null) {
        SeerrScreen(
            current = seerr[server.key],
            checkAtOnce = openSeerr,
            onSignIn = { config ->
                container.seerrStore.save(server.key, config)
                onSeerrSignIn()
            },
            check = { config ->
                // Known to the network layer before the first request, so the proxy's cookies reach it.
                val before = seerr[server.key]
                container.seerrStore.save(server.key, config)
                container.directSeerr(config, profile).check().also { if (it != SeerrCheck.OK) container.seerrStore.save(server.key, before) }
            },
            onSave = { config ->
                container.seerrStore.save(server.key, config)
                editingSeerr = false
            },
            onBack = { editingSeerr = false },
        )
        return
    }
    if (editingMac && server != null) {
        WakeMacScreen(
            serverName = server.displayName,
            current = server.wakeMac,
            onSave = { mac ->
                container.servers.update(server.key) { it.copy(wakeMac = mac) }
                editingMac = false
            },
            onBack = { editingMac = false },
        )
        return
    }
    if (watching) {
        WatchingRoute(load = { container.library(profile)?.nowWatching() }, onBack = { watching = false })
        return
    }
    if (updating) {
        UpdateRoute(container.updates, BuildConfig.VERSION_NAME, onBack = { updating = false })
        return
    }
    val appGroup = appGroup(container, profile, device, openLicences = { licences = true }, openDiagnostics = onDiagnostics, openPhone = { phone = true }, openUpdates = { container.updates.check(); updating = true })
    val serverGroup = server?.let {
        SettingGroup(
            stringResource(R.string.settings_group_server),
            buildList {
                if (admin) {
                    add(
                        SettingLine(
                            label = stringResource(R.string.watching_title),
                            value = null,
                            tag = "setting-watching",
                            description = stringResource(R.string.watching_setting_text),
                        ) { watching = true },
                    )
                    add(
                        SettingLine(
                            label = stringResource(R.string.setting_invite),
                            value = null,
                            tag = "setting-invite",
                            description = stringResource(R.string.setting_invite_text),
                        ) { inviting = true },
                    )
                    add(
                        SettingLine(
                            label = stringResource(R.string.setting_seerr),
                            value = plugin?.let { stringResource(R.string.seerr_plugin, it.version) } ?: seerr[server.key]?.address?.host ?: stringResource(R.string.setting_seerr_none),
                            tag = "setting-seerr",
                            description = stringResource(R.string.setting_seerr_text),
                        ) { editingSeerr = true },
                    )
                    add(
                        SettingLine(
                            label = stringResource(R.string.setting_wake_mac),
                            value = server.wakeMac ?: stringResource(R.string.setting_wake_mac_none),
                            tag = "setting-wake-mac",
                            description = stringResource(R.string.setting_wake_mac_text),
                        ) { editingMac = true },
                    )
                    if (server.wakeMac != null) add(SettingLine(stringResource(R.string.setting_wake_now), null, "setting-wake-now") { scope.launch { onWake() } })
                }
                val count = profiles.count { p -> container.serverOf(p)?.key == server.key }
                add(
                    SettingLine(
                        label = stringResource(if (removeArmed) R.string.servers_remove_confirm else R.string.servers_remove),
                        value = server.displayName,
                        tag = "setting-remove-server",
                        description = stringResource(R.string.servers_remove_text, pluralStringResource(R.plurals.servers_profiles, count, count)),
                    ) { if (removeArmed) onRemoveServer(server.key) else removeArmed = true },
                )
            },
        )
    }
    screens.SaveableStateProvider("settings") {
        SettingsScreen(
            device = device,
            profile = own,
            changeDevice = container.settings::updateDevice,
            changeProfile = { change -> container.settings.updateProfile(profile.id, change) },
            onBack = onBack,
            extraGroups = listOfNotNull(appGroup, serverGroup),
            weak = container.weak(device),
            openHomeSections = { sections = true },
            openAdvanced = { advanced = true },
            openKey = { assigning = it },
        )
    }
}

/** Housekeeping: image cache, reports to the own server, licences. */
@Composable
private fun appGroup(container: AppContainer, profile: Profile, device: DeviceSettings, openLicences: () -> Unit, openDiagnostics: () -> Unit, openPhone: () -> Unit, openUpdates: () -> Unit): SettingGroup {
    val remote by container.phoneRemote.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var cleared by remember { mutableStateOf(0) }
    val cacheBytes by produceState<Long?>(null, cleared) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { container.imageLoader.diskCache?.size }
    }
    var report by remember { mutableStateOf<ReportState>(ReportState.Idle) }
    return appSettingsGroup(
        cacheBytes = cacheBytes,
        report = report,
        device = device,
        actions = AppSettingsActions(
            clearCache = {
                scope.launch {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        container.imageLoader.memoryCache?.clear()
                        container.imageLoader.diskCache?.clear()
                    }
                    cleared++
                }
            },
            report = {
                if (report != ReportState.Sending) {
                    report = ReportState.Sending
                    scope.launch { report = ReportState.Done(container.sendDocument(profile, container.playbackReport())) }
                }
            },
            changeDevice = container.settings::updateDevice,
            licences = openLicences,
            diagnostics = openDiagnostics,
            updates = openUpdates,
            phone = { if (remote.connected) container.phoneRemote.close() else openPhone() },
        ),
        phoneConnected = remote.connected,
        updates = container.updates.enabled,
    )
}

class AppSettingsActions(
    val clearCache: () -> Unit = {},
    val report: () -> Unit = {},
    val changeDevice: ((DeviceSettings) -> DeviceSettings) -> Unit = {},
    val licences: () -> Unit = {},
    val diagnostics: () -> Unit = {},
    val updates: () -> Unit = {},
    /** Opens the phone's remote, or disconnects the phone. */
    val phone: () -> Unit = {},
)

/** The lines of the "App" group, without the work behind them. */
@Composable
fun appSettingsGroup(cacheBytes: Long?, report: ReportState, device: DeviceSettings, actions: AppSettingsActions, phoneConnected: Boolean = false, updates: Boolean = false): SettingGroup {
    val on = stringResource(R.string.setting_on)
    val off = stringResource(R.string.setting_off)
    return SettingGroup(
        stringResource(R.string.settings_group_app),
        buildList {
            add(
                SettingLine(
                    label = stringResource(if (phoneConnected) R.string.remote_disconnect else R.string.remote_title),
                    value = if (phoneConnected) stringResource(R.string.remote_connected) else null,
                    tag = "setting-phone-remote",
                    description = stringResource(R.string.remote_setting_text),
                    onClick = actions.phone,
                ),
            )
            add(
                SettingLine(
                    label = stringResource(R.string.update_look),
                    value = if (updates) BuildConfig.VERSION_NAME else off,
                    tag = "setting-updates",
                    description = stringResource(if (updates) R.string.update_setting_text else R.string.update_setting_debug),
                ) { if (updates) actions.updates() },
            )
            if (updates) {
                val testVersions = device.updatePreReleases ?: Updates.isTestVersion(BuildConfig.VERSION_NAME)
                add(
                    SettingLine(
                        label = stringResource(R.string.setting_update_pre),
                        value = if (testVersions) on else off,
                        tag = "setting-update-pre",
                        description = stringResource(R.string.setting_update_pre_text),
                    ) { actions.changeDevice { it.copy(updatePreReleases = !testVersions) } },
                )
            }
            add(
                SettingLine(
                    label = stringResource(R.string.setting_image_cache),
                    value = cacheBytes?.let { stringResource(R.string.setting_image_cache_used, megabytes(it)) },
                    tag = "setting-image-cache",
                    description = stringResource(R.string.setting_image_cache_text),
                    onClick = actions.clearCache,
                ),
            )
            add(
                SettingLine(
                    label = stringResource(R.string.setting_report_playback),
                    value = reportText(report),
                    tag = "setting-report-playback",
                    description = stringResource(R.string.setting_report_playback_text),
                    onClick = actions.report,
                ),
            )
            add(
                SettingLine(
                    label = stringResource(R.string.setting_crash_reports),
                    value = if (device.crashReports) on else off,
                    tag = "setting-crash-reports",
                    description = stringResource(R.string.setting_crash_reports_text),
                ) { actions.changeDevice { it.copy(crashReports = !it.crashReports) } },
            )
            if (device.crashReports) {
                add(
                    SettingLine(
                        label = stringResource(R.string.setting_crash_log),
                        value = if (device.crashReportLog) on else off,
                        tag = "setting-crash-log",
                    ) { actions.changeDevice { it.copy(crashReportLog = !it.crashReportLog) } },
                )
            }
            add(SettingLine(stringResource(R.string.menu_diagnostics), null, "setting-diagnostics", stringResource(R.string.setting_diagnostics_text), actions.diagnostics))
            add(SettingLine(stringResource(R.string.setting_licences), null, "setting-licences", stringResource(R.string.setting_licences_text), actions.licences))
        },
    )
}

/** The capabilities report: not sent yet, on its way, or how the server answered. */
sealed interface ReportState {
    data object Idle : ReportState
    data object Sending : ReportState
    data class Done(val result: ClientLogUploader.Result?) : ReportState
}

@Composable
fun reportText(state: ReportState): String? = when (state) {
    ReportState.Idle -> null
    ReportState.Sending -> stringResource(R.string.report_sending)
    is ReportState.Done -> when (val result = state.result) {
        is ClientLogUploader.Result.Sent -> stringResource(R.string.report_sent)
        ClientLogUploader.Result.NotAllowed -> stringResource(R.string.report_not_allowed)
        ClientLogUploader.Result.Failed, null -> stringResource(R.string.report_failed)
    }
}

private fun megabytes(bytes: Long): String = (bytes / (1024 * 1024)).toString()

/** The server's MAC address for Wake-on-LAN, typed with the remote. Empty removes it. */
@Composable
fun WakeMacScreen(serverName: String, current: String?, onSave: (String?) -> Unit, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(current.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    val field = remember { androidx.compose.ui.focus.FocusRequester() }
    fun save() {
        if (text.isBlank()) return onSave(null)
        val mac = WakeOnLan.parseMac(text)
        if (mac == null) invalid = true else onSave(WakeOnLan.format(mac))
    }
    io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost(Modifier.fillMaxSize().background(io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors.Background)) {
        androidx.compose.foundation.layout.Column(
            Modifier.align(androidx.compose.ui.Alignment.CenterStart).padding(horizontal = io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens.SideMargin),
        ) {
            androidx.tv.material3.Text(stringResource(R.string.wake_mac_title), style = FoyarrType.ScreenTitle, color = io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors.Text)
            androidx.compose.foundation.layout.Spacer(Modifier.height(14.dp))
            androidx.tv.material3.Text(
                stringResource(R.string.wake_mac_text, serverName),
                style = FoyarrType.Step,
                color = io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors.TextSecondary,
                modifier = Modifier.widthIn(max = 640.dp),
            )
            androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp))
            io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTextField(
                value = text,
                onValueChange = { text = it; invalid = false },
                placeholder = "00:11:22:AA:BB:CC",
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii,
                imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                onImeAction = ::save,
                modifier = Modifier.width(420.dp).focusRequester(field).testTag("wake-mac"),
            )
            if (invalid) {
                androidx.compose.foundation.layout.Spacer(Modifier.height(10.dp))
                androidx.tv.material3.Text(stringResource(R.string.wake_mac_invalid), style = FoyarrType.Body, color = io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors.Text, modifier = Modifier.testTag("wake-mac-invalid"))
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(20.dp))
            io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton(stringResource(R.string.servers_save), ::save, Modifier.testTag("wake-mac-save"))
        }
    }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
}

private fun keyLabel(target: MenuShortcut): Int = when (target) {
    MenuShortcut.AUDIO -> R.string.setting_audio_key
    MenuShortcut.SUBTITLES -> R.string.setting_subtitle_key
    MenuShortcut.EPISODES -> R.string.setting_episodes_key
    MenuShortcut.SAY_AGAIN -> R.string.setting_say_again_key
    MenuShortcut.NEXT_CHAPTER -> R.string.setting_next_chapter_key
    MenuShortcut.PREVIOUS_CHAPTER -> R.string.setting_previous_chapter_key
}

private fun DeviceSettings.keyFor(target: MenuShortcut): Int? = when (target) {
    MenuShortcut.AUDIO -> audioKey
    MenuShortcut.SUBTITLES -> subtitleKey
    MenuShortcut.EPISODES -> episodesKey
    MenuShortcut.SAY_AGAIN -> sayAgainKey
    MenuShortcut.NEXT_CHAPTER -> nextChapterKey
    MenuShortcut.PREVIOUS_CHAPTER -> previousChapterKey
}

private fun DeviceSettings.withKey(target: MenuShortcut, code: Int?): DeviceSettings = when (target) {
    MenuShortcut.AUDIO -> copy(audioKey = code)
    MenuShortcut.SUBTITLES -> copy(subtitleKey = code)
    MenuShortcut.EPISODES -> copy(episodesKey = code)
    MenuShortcut.SAY_AGAIN -> copy(sayAgainKey = code)
    MenuShortcut.NEXT_CHAPTER -> copy(nextChapterKey = code)
    MenuShortcut.PREVIOUS_CHAPTER -> copy(previousChapterKey = code)
}

/** The settings list with a live subtitle preview on the right. */
@Composable
fun SettingsScreen(
    device: DeviceSettings,
    profile: ProfileSettings,
    changeDevice: ((DeviceSettings) -> DeviceSettings) -> Unit,
    changeProfile: ((ProfileSettings) -> ProfileSettings) -> Unit,
    onBack: () -> Unit,
    /** Shown last, for example the server lines for admins. */
    extraGroups: List<SettingGroup> = emptyList(),
    /** Too weak for trailers behind the menus. */
    weak: Boolean = false,
    openHomeSections: () -> Unit = {},
    openAdvanced: () -> Unit = {},
    openKey: (MenuShortcut) -> Unit = {},
) {
    val on = stringResource(R.string.setting_on)
    val off = stringResource(R.string.setting_off)
    val locale = LocalConfiguration.current.locales[0]
    val style = styleActions(profile.subtitles) { change -> changeProfile { it.copy(subtitles = change(it.subtitles)) } }
    SettingsList(
        title = stringResource(R.string.settings_title),
        groups = listOf(
            SettingGroup(
                stringResource(R.string.settings_group_general),
                listOf(
                    SettingLine(
                        label = stringResource(R.string.setting_reduce_motion),
                        value = if (device.reduceMotion) on else off,
                        tag = "setting-reduce-motion",
                        description = stringResource(R.string.setting_reduce_motion_text),
                    ) { changeDevice { it.copy(reduceMotion = !it.reduceMotion) } },
                    SettingLine(
                        label = stringResource(R.string.setting_small_images),
                        value = if (device.smallImages) on else off,
                        tag = "setting-small-images",
                        description = stringResource(R.string.setting_small_images_text),
                    ) { changeDevice { it.copy(smallImages = !it.smallImages) } },
                    SettingLine(
                        label = stringResource(R.string.setting_silent_trailers),
                        value = if (weak) stringResource(R.string.setting_silent_trailers_weak) else if (device.silentTrailers) on else off,
                        tag = "setting-silent-trailers",
                        description = stringResource(if (weak) R.string.setting_silent_trailers_weak_text else R.string.setting_silent_trailers_text),
                    ) { if (!weak) changeDevice { it.copy(silentTrailers = !it.silentTrailers) } },
                    SettingLine(
                        label = stringResource(R.string.setting_hide_spoilers),
                        value = if (profile.hideSpoilers) on else off,
                        tag = "setting-hide-spoilers",
                        description = stringResource(R.string.setting_hide_spoilers_text),
                    ) { changeProfile { it.copy(hideSpoilers = !it.hideSpoilers) } },
                ),
            ),
            SettingGroup(
                stringResource(R.string.settings_group_playback),
                listOfNotNull(
                    SettingLine(
                        label = stringResource(R.string.setting_quality_home),
                        value = bitrateName(device.homeBitrate, locale),
                        tag = "setting-quality-home",
                        description = stringResource(R.string.setting_quality_home_text),
                    ) { changeDevice { it.copy(homeBitrate = nextBitrate(it.homeBitrate)) } },
                    SettingLine(
                        label = stringResource(R.string.setting_quality_away),
                        value = bitrateName(device.awayBitrate, locale),
                        tag = "setting-quality-away",
                        description = stringResource(R.string.setting_quality_away_text),
                    ) { changeDevice { it.copy(awayBitrate = nextBitrate(it.awayBitrate)) } },
                    SettingLine(
                        label = stringResource(R.string.setting_adapt_away),
                        value = if (device.adaptAway) on else off,
                        tag = "setting-adapt-away",
                        description = stringResource(R.string.setting_adapt_away_text),
                    ) { changeDevice { it.copy(adaptAway = !it.adaptAway) } },
                    SettingLine(
                        label = stringResource(R.string.setting_live_direct),
                        value = if (device.liveDirect) on else off,
                        tag = "setting-live-direct",
                        description = stringResource(R.string.setting_live_direct_text),
                    ) { changeDevice { it.copy(liveDirect = !it.liveDirect) } }.takeIf { profile.liveTv },
                    SettingLine(
                        label = stringResource(R.string.setting_match_refresh),
                        value = if (device.matchRefreshRate) on else off,
                        tag = "setting-refresh-rate",
                        description = stringResource(R.string.setting_match_refresh_text),
                    ) { changeDevice { it.copy(matchRefreshRate = !it.matchRefreshRate) } },
                    SettingLine(
                        label = stringResource(R.string.setting_seek_length),
                        value = stringResource(R.string.setting_seconds, device.seekSeconds),
                        tag = "setting-seek-length",
                        description = stringResource(R.string.setting_seek_length_text),
                    ) { changeDevice { it.copy(seekSeconds = it.seekSeconds.nextOf(SEEK_SECONDS)) } },
                    SettingLine(
                        label = stringResource(R.string.setting_resume_rewind),
                        value = if (device.resumeRewindSeconds == 0) off else stringResource(R.string.setting_seconds, device.resumeRewindSeconds),
                        tag = "setting-resume-rewind",
                        description = stringResource(R.string.setting_resume_rewind_text),
                    ) { changeDevice { it.copy(resumeRewindSeconds = it.resumeRewindSeconds.nextOf(REWIND_SECONDS)) } },
                    SettingLine(
                        label = stringResource(R.string.setting_next_up),
                        value = stringResource(
                            when (profile.nextUp) {
                                NextUpMode.FULL -> R.string.next_up_full
                                NextUpMode.MINIMAL -> R.string.next_up_minimal
                                NextUpMode.OFF -> R.string.next_up_off
                            },
                        ),
                        tag = "setting-next-up",
                    ) { changeProfile { it.copy(nextUp = NextUpMode.entries[(it.nextUp.ordinal + 1) % NextUpMode.entries.size]) } },
                    SettingLine(
                        label = stringResource(R.string.setting_next_countdown),
                        value = stringResource(R.string.setting_seconds, profile.nextCountdownSeconds),
                        tag = "setting-next-countdown",
                    ) { changeProfile { it.copy(nextCountdownSeconds = it.nextCountdownSeconds.nextOf(COUNTDOWN_SECONDS)) } },
                    SettingLine(
                        label = stringResource(R.string.setting_after_film),
                        value = if (profile.afterFilm) on else off,
                        tag = "setting-after-film",
                        description = stringResource(R.string.setting_after_film_text),
                    ) { changeProfile { it.copy(afterFilm = !it.afterFilm) } },
                    SettingLine(
                        label = stringResource(R.string.setting_credits_card),
                        value = if (profile.creditsCard) on else off,
                        tag = "setting-credits-card",
                        description = stringResource(R.string.setting_credits_card_text),
                    ) { changeProfile { it.copy(creditsCard = !it.creditsCard) } },
                    SettingLine(
                        label = stringResource(R.string.menu_audio_delay),
                        value = device.audioDelays.entries.mapNotNull { (key, ms) -> AudioOutput.entries.firstOrNull { it.name == key }?.let { "${outputName(it)} ${delayText(ms)}" } }
                            .joinToString(", ").ifEmpty { delayText(0) },
                        tag = "setting-audio-delay",
                        description = stringResource(R.string.setting_audio_delay_text),
                    ) { changeDevice { it.copy(audioDelays = emptyMap()) } },
                    SettingLine(
                        label = stringResource(R.string.setting_cinema_mode),
                        value = if (profile.cinemaMode) on else off,
                        tag = "setting-cinema-mode",
                        description = stringResource(R.string.setting_cinema_mode_text),
                    ) { changeProfile { it.copy(cinemaMode = !it.cinemaMode) } },
                    SettingLine(
                        label = stringResource(R.string.setting_video_player),
                        value = stringResource(if (device.externalPlayer) R.string.video_player_external else R.string.video_player_foyarr),
                        tag = "setting-video-player",
                        description = stringResource(R.string.setting_video_player_text),
                    ) { changeDevice { it.copy(externalPlayer = !it.externalPlayer) } },
                    SettingLine(
                        label = stringResource(R.string.setting_advanced),
                        value = stringResource(if (device.advanced.automatic) R.string.setting_automatic else R.string.setting_advanced_changed),
                        tag = "setting-advanced",
                        description = stringResource(R.string.setting_advanced_text),
                    ) { openAdvanced() },
                ),
            ),
            SettingGroup(
                stringResource(R.string.settings_group_skipping),
                SegmentKind.entries.map { kind ->
                    SettingLine(
                        label = segmentName(kind),
                        value = skipModeName(profile.skipMode(kind)),
                        tag = "setting-skip-${kind.name.lowercase()}",
                    ) { changeProfile { it.copy(skip = it.skip + (kind to it.skipMode(kind).nextMode())) } }
                },
            ),
            SettingGroup(
                stringResource(R.string.settings_group_subtitles),
                style.map { action ->
                    val (label, value) = action.label.split(": ", limit = 2).let { it[0] to it.getOrNull(1) }
                    SettingLine(label, value, "setting-${action.tag}") { action.onClick() }
                } + listOf(
                    SettingLine(
                        label = stringResource(R.string.setting_pgs_direct),
                        value = if (device.pgsDirect) on else off,
                        tag = "setting-pgs-direct",
                        description = stringResource(R.string.setting_pgs_direct_text),
                    ) { changeDevice { it.copy(pgsDirect = !it.pgsDirect) } },
                    SettingLine(
                        label = stringResource(R.string.setting_ass_direct),
                        value = if (device.assDirect) on else off,
                        tag = "setting-ass-direct",
                        description = stringResource(R.string.setting_ass_direct_text),
                    ) { changeDevice { it.copy(assDirect = !it.assDirect) } },
                ),
            ),
            SettingGroup(
                stringResource(R.string.settings_group_home),
                listOf(
                    SettingLine(
                        label = stringResource(R.string.setting_home_sections),
                        value = null,
                        tag = "setting-home-sections",
                        description = stringResource(R.string.setting_home_sections_text),
                    ) { openHomeSections() },
                    SettingLine(
                        label = stringResource(R.string.setting_next_up_days),
                        value = if (profile.nextUpDays <= 0) stringResource(R.string.setting_no_limit) else pluralStringResource(R.plurals.setting_days, profile.nextUpDays, profile.nextUpDays),
                        tag = "setting-next-up-days",
                        description = stringResource(R.string.setting_next_up_days_text),
                    ) { changeProfile { it.copy(nextUpDays = it.nextUpDays.nextOf(NEXT_UP_DAYS)) } },
                    SettingLine(
                        label = stringResource(R.string.setting_next_up_rewatching),
                        value = if (profile.nextUpRewatching) on else off,
                        tag = "setting-next-up-rewatching",
                        description = stringResource(R.string.setting_next_up_rewatching_text),
                    ) { changeProfile { it.copy(nextUpRewatching = !it.nextUpRewatching) } },
                    SettingLine(
                        label = stringResource(R.string.setting_watched_marks),
                        value = stringResource(
                            when (profile.watchedMarks) {
                                WatchedMarks.ALWAYS -> R.string.watched_marks_always
                                WatchedMarks.EPISODES_ONLY -> R.string.watched_marks_episodes
                                WatchedMarks.NEVER -> R.string.watched_marks_never
                            },
                        ),
                        tag = "setting-watched-marks",
                        description = stringResource(R.string.setting_watched_marks_text),
                    ) { changeProfile { it.copy(watchedMarks = WatchedMarks.entries[(it.watchedMarks.ordinal + 1) % WatchedMarks.entries.size]) } },
                    SettingLine(
                        label = stringResource(R.string.setting_missing_episodes),
                        value = if (profile.missingEpisodes) on else off,
                        tag = "setting-missing-episodes",
                        description = stringResource(R.string.setting_missing_episodes_text),
                    ) { changeProfile { it.copy(missingEpisodes = !it.missingEpisodes) } },
                    SettingLine(
                        label = stringResource(R.string.setting_surprise_asks),
                        value = if (profile.surpriseAsks) on else off,
                        tag = "setting-surprise-asks",
                        description = stringResource(R.string.setting_surprise_asks_text),
                    ) { changeProfile { it.copy(surpriseAsks = !it.surpriseAsks) } },
                    SettingLine(
                        label = stringResource(R.string.setting_system_search),
                        value = if (device.systemSearch) on else off,
                        tag = "setting-system-search",
                        description = stringResource(R.string.setting_system_search_text),
                    ) { changeDevice { it.copy(systemSearch = !it.systemSearch) } },
                ),
            ),
            SettingGroup(
                stringResource(R.string.settings_group_saver),
                listOf(
                    SettingLine(
                        label = stringResource(R.string.setting_saver_minutes),
                        value = if (profile.screensaverMinutes <= 0) stringResource(R.string.setting_never) else pluralStringResource(R.plurals.minutes, profile.screensaverMinutes, profile.screensaverMinutes),
                        tag = "setting-saver-minutes",
                        description = stringResource(R.string.setting_saver_minutes_text),
                    ) { changeProfile { it.copy(screensaverMinutes = it.screensaverMinutes.nextOf(SCREENSAVER_MINUTES)) } },
                    SettingLine(
                        label = stringResource(R.string.setting_saver_unwatched),
                        value = if (profile.screensaverUnwatched) on else off,
                        tag = "setting-saver-unwatched",
                    ) { changeProfile { it.copy(screensaverUnwatched = !it.screensaverUnwatched) } },
                    SettingLine(
                        label = stringResource(R.string.setting_saver_age),
                        value = profile.screensaverMaxAge?.let { stringResource(R.string.setting_age, it) } ?: stringResource(R.string.setting_no_limit),
                        tag = "setting-saver-age",
                        description = stringResource(R.string.setting_saver_age_text),
                    ) { changeProfile { it.copy(screensaverMaxAge = SCREENSAVER_AGES[(SCREENSAVER_AGES.indexOf(it.screensaverMaxAge) + 1) % SCREENSAVER_AGES.size]) } },
                ),
            ),
            SettingGroup(
                stringResource(R.string.settings_group_look),
                listOf(
                    SettingLine(
                        label = stringResource(R.string.setting_accent),
                        value = accentName(device.accent),
                        tag = "setting-accent",
                        description = stringResource(R.string.setting_accent_text),
                    ) { changeDevice { it.copy(accent = it.accent.next()) } },
                    SettingLine(
                        label = stringResource(R.string.setting_backdrop),
                        value = backdropName(device.backdrop),
                        tag = "setting-backdrop",
                    ) { changeDevice { it.copy(backdrop = it.backdrop.next()) } },
                    SettingLine(
                        label = stringResource(R.string.setting_backdrop_dim),
                        value = dimName(device.backdropDim),
                        tag = "setting-backdrop-dim",
                    ) { changeDevice { it.copy(backdropDim = it.backdropDim.next()) } },
                    SettingLine(
                        label = stringResource(R.string.setting_film_colour),
                        value = if (device.filmColour) on else off,
                        tag = "setting-film-colour",
                        description = stringResource(if (device.smallImages) R.string.setting_film_colour_low_power else R.string.setting_film_colour_text),
                    ) { changeDevice { it.copy(filmColour = !it.filmColour) } },
                    SettingLine(
                        label = stringResource(R.string.setting_clock),
                        value = clockName(device.clock),
                        tag = "setting-clock",
                    ) { changeDevice { it.copy(clock = it.clock.next()) } },
                ),
            ),
            SettingGroup(
                stringResource(R.string.settings_group_remote),
                listOf(
                    SettingLine(
                        label = stringResource(R.string.setting_audio_key),
                        value = device.audioKey?.let { RemoteKeys.name(it) } ?: stringResource(R.string.remote_key_none),
                        tag = "setting-audio-key",
                        description = stringResource(R.string.setting_audio_key_text),
                    ) { openKey(MenuShortcut.AUDIO) },
                    SettingLine(
                        label = stringResource(R.string.setting_subtitle_key),
                        value = device.subtitleKey?.let { RemoteKeys.name(it) } ?: stringResource(R.string.remote_key_none),
                        tag = "setting-subtitle-key",
                    ) { openKey(MenuShortcut.SUBTITLES) },
                ) + listOf(MenuShortcut.SAY_AGAIN, MenuShortcut.EPISODES, MenuShortcut.NEXT_CHAPTER, MenuShortcut.PREVIOUS_CHAPTER).map { target ->
                    SettingLine(
                        label = stringResource(keyLabel(target)),
                        value = device.keyFor(target)?.let { RemoteKeys.name(it) } ?: stringResource(R.string.remote_key_none),
                        tag = "setting-key-${target.name.lowercase()}",
                    ) { openKey(target) }
                },
            ),
        ) + extraGroups,
        onBack = onBack,
        preview = { SubtitlePreview(profile.subtitles) },
    )
}

/** A dark film still with a sample line in the chosen style. */
@Composable
private fun SubtitlePreview(style: SubtitleStyle) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(Brush.linearGradient(listOf(Color(0xFF3B4A5C), Color(0xFF9C7B54), Color(0xFF1C2430))), RoundedCornerShape(8.dp))
            .testTag("subtitle-preview"),
    ) {
        // The preview is a small screen: sizes relative to its height, like on the TV.
        SubtitleSample(stringResource(R.string.sub_sample), style, maxHeight, Modifier.fillMaxSize())
    }
}

@Composable
private fun skipModeName(mode: SkipMode) = stringResource(
    when (mode) {
        SkipMode.ASK -> R.string.skip_mode_ask
        SkipMode.AUTO -> R.string.skip_mode_auto
        SkipMode.NEVER -> R.string.skip_mode_never
    },
)

@Composable
private fun accentName(accent: Accent) = stringResource(
    when (accent) {
        Accent.CHAMPAGNE -> R.string.accent_champagne
        Accent.GREEN -> R.string.accent_green
        Accent.PURPLE -> R.string.accent_purple
        Accent.BLUE -> R.string.accent_blue
    },
)

@Composable
private fun backdropName(style: BackdropStyle) = stringResource(
    when (style) {
        BackdropStyle.SHARP -> R.string.backdrop_sharp
        BackdropStyle.SOFT -> R.string.backdrop_soft
        BackdropStyle.OFF -> R.string.backdrop_off
    },
)

@Composable
private fun dimName(dim: BackdropDim) = stringResource(
    when (dim) {
        BackdropDim.LIGHT -> R.string.dim_light
        BackdropDim.NORMAL -> R.string.dim_normal
        BackdropDim.STRONG -> R.string.dim_strong
    },
)

@Composable
private fun clockName(mode: ClockMode) = stringResource(
    when (mode) {
        ClockMode.NEVER -> R.string.setting_never
        ClockMode.MENUS -> R.string.clock_menus
        ClockMode.VIDEO -> R.string.clock_video
        ClockMode.ALWAYS -> R.string.clock_always
    },
)

private inline fun <reified T : Enum<T>> T.next(): T = enumValues<T>().let { it[(ordinal + 1) % it.size] }

private fun SkipMode.nextMode(): SkipMode = SkipMode.entries[(ordinal + 1) % SkipMode.entries.size]

private val SEEK_SECONDS = listOf(5, 10, 15, 30)
private val REWIND_SECONDS = listOf(0, 5, 10, 30)
private val COUNTDOWN_SECONDS = listOf(5, 10, 15, 20, 30)

/** Next up keeps series watched within this many days; 0 is no limit. */
private val NEXT_UP_DAYS = listOf(30, 90, 180, 365, 0)

private fun Int.nextOf(steps: List<Int>): Int = steps[(steps.indexOf(this).coerceAtLeast(0) + 1) % steps.size]

/** No limit, then the steps from high to low. */
private fun nextBitrate(current: Int?): Int? {
    val steps = listOf<Int?>(null) + BITRATES
    return steps[(steps.indexOf(current).coerceAtLeast(0) + 1) % steps.size]
}
