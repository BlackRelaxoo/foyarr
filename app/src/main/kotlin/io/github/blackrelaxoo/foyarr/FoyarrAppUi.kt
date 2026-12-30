package io.github.blackrelaxoo.foyarr

import android.app.Application
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.blackrelaxoo.foyarr.browse.BrowseRoute
import io.github.blackrelaxoo.foyarr.browse.GenresRoute
import io.github.blackrelaxoo.foyarr.browse.MyMediaRoute
import io.github.blackrelaxoo.foyarr.common.LocalKids
import io.github.blackrelaxoo.foyarr.common.LocalLook
import io.github.blackrelaxoo.foyarr.common.LocalPlaylistPicker
import io.github.blackrelaxoo.foyarr.common.LocalScreenReader
import io.github.blackrelaxoo.foyarr.common.LocalWatchedMarks
import io.github.blackrelaxoo.foyarr.common.Look
import io.github.blackrelaxoo.foyarr.common.MenuClock
import io.github.blackrelaxoo.foyarr.common.PlaylistPicker
import io.github.blackrelaxoo.foyarr.common.ScreensaverHost
import io.github.blackrelaxoo.foyarr.common.ScreensaverState
import io.github.blackrelaxoo.foyarr.common.ServerStatusBar
import io.github.blackrelaxoo.foyarr.common.color
import io.github.blackrelaxoo.foyarr.common.inMenus
import io.github.blackrelaxoo.foyarr.common.rememberPlaylistPicker
import io.github.blackrelaxoo.foyarr.common.rememberScreenReader
import io.github.blackrelaxoo.foyarr.common.screensaverKey
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInState
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.profiles.ProfileSignIn
import io.github.blackrelaxoo.foyarr.core.data.remote.RemoteCommand
import io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings
import io.github.blackrelaxoo.foyarr.core.data.settings.WatchedMarks
import io.github.blackrelaxoo.foyarr.core.data.together.TogetherAccess
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusOverlays
import io.github.blackrelaxoo.foyarr.core.designsystem.LoadingLine
import io.github.blackrelaxoo.foyarr.core.designsystem.LoadingState
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalFocusOverlays
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalLoading
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalReduceMotion
import io.github.blackrelaxoo.foyarr.core.designsystem.PhoneText
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.details.DetailsRoute
import io.github.blackrelaxoo.foyarr.details.PersonRoute
import io.github.blackrelaxoo.foyarr.details.openItem
import io.github.blackrelaxoo.foyarr.details.rememberImages
import io.github.blackrelaxoo.foyarr.home.ComingSoonRoute
import io.github.blackrelaxoo.foyarr.home.HomeNavigationTargets
import io.github.blackrelaxoo.foyarr.home.HomeRoute
import io.github.blackrelaxoo.foyarr.home.MyListRoute
import io.github.blackrelaxoo.foyarr.home.PageRoute
import io.github.blackrelaxoo.foyarr.home.rail
import io.github.blackrelaxoo.foyarr.livetv.GuideRoute
import io.github.blackrelaxoo.foyarr.livetv.LivePlayerRoute
import io.github.blackrelaxoo.foyarr.livetv.LiveTvRoute
import io.github.blackrelaxoo.foyarr.livetv.RecordingsRoute
import io.github.blackrelaxoo.foyarr.music.MusicItemRoute
import io.github.blackrelaxoo.foyarr.music.MusicListRoute
import io.github.blackrelaxoo.foyarr.music.MusicRoute
import io.github.blackrelaxoo.foyarr.music.NowPlayingRoute
import io.github.blackrelaxoo.foyarr.photos.SlideshowRoute
import io.github.blackrelaxoo.foyarr.player.PlayerRoute
import io.github.blackrelaxoo.foyarr.player.formatTime
import io.github.blackrelaxoo.foyarr.profiles.Backdrop
import io.github.blackrelaxoo.foyarr.profiles.ChooseServerScreen
import io.github.blackrelaxoo.foyarr.profiles.DiagnosticsScreen
import io.github.blackrelaxoo.foyarr.profiles.ForgotPinScreen
import io.github.blackrelaxoo.foyarr.profiles.NEW_PROFILE
import io.github.blackrelaxoo.foyarr.profiles.PinScreen
import io.github.blackrelaxoo.foyarr.profiles.ProfileImage
import io.github.blackrelaxoo.foyarr.profiles.AvatarScreen
import io.github.blackrelaxoo.foyarr.profiles.ProfileMenuScreen
import io.github.blackrelaxoo.foyarr.profiles.ProfilesScreen
import io.github.blackrelaxoo.foyarr.profiles.ProfilesViewModel
import io.github.blackrelaxoo.foyarr.profiles.RenameServerScreen
import io.github.blackrelaxoo.foyarr.profiles.ServerActions
import io.github.blackrelaxoo.foyarr.profiles.ServersScreen
import io.github.blackrelaxoo.foyarr.profiles.pickerEntries
import io.github.blackrelaxoo.foyarr.rail.RailEntry
import io.github.blackrelaxoo.foyarr.rail.RailHost
import io.github.blackrelaxoo.foyarr.rail.RailState
import io.github.blackrelaxoo.foyarr.remote.PhoneConnected
import io.github.blackrelaxoo.foyarr.remote.RemoteNoticeOverlay
import io.github.blackrelaxoo.foyarr.requests.DiscoverRoute
import io.github.blackrelaxoo.foyarr.requests.OutsideRoute
import io.github.blackrelaxoo.foyarr.requests.SeerrHost
import io.github.blackrelaxoo.foyarr.search.SearchRoute
import io.github.blackrelaxoo.foyarr.search.SystemRequest
import io.github.blackrelaxoo.foyarr.settings.SettingsRoute
import io.github.blackrelaxoo.foyarr.signin.AdvancedOptionsScreen
import io.github.blackrelaxoo.foyarr.signin.ResumeHint
import io.github.blackrelaxoo.foyarr.signin.SignInScreen
import io.github.blackrelaxoo.foyarr.signin.SignInViewModel
import io.github.blackrelaxoo.foyarr.together.TogetherHost
import io.github.blackrelaxoo.foyarr.update.UpdateRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun FoyarrAppUi(container: AppContainer) {
    val app: AppViewModel = viewModel(factory = viewModelFactory { initializer { AppViewModel(container, createSavedStateHandle()) } })
    val device by container.settings.device.collectAsStateWithLifecycle()
    val loading = remember { LoadingState() }
    val activity = LocalActivity.current
    LaunchedEffect(app.closing) { if (app.closing) activity?.finish() }
    val phone by container.phoneRemote.state.collectAsStateWithLifecycle()
    LaunchedEffect(container) { container.remote.start() }
    LifecycleStartEffect(app) {
        container.remote.app = app
        container.onScreen.value = true
        onStopOrDispose {
            if (activity?.isChangingConfigurations != true) app.forgetWanted()
            // A new activity may have taken over already.
            if (container.remote.app === app) {
                container.remote.app = null
                container.onScreen.value = false
            }
        }
    }
    CompositionLocalProvider(
        LocalAccent provides device.accent.color(),
        LocalLook provides Look.of(device),
        LocalReduceMotion provides device.reduceMotion,
        LocalScreenReader provides rememberScreenReader(),
        LocalLoading provides loading,
        LocalFocusOverlays provides remember { FocusOverlays() },
    ) {
        Box(Modifier.fillMaxSize()) {
            Screens(container, app)
            ServerStatusOverlay(container, app)
            if (device.clock.inMenus()) MenuClockOverlay(app)
            PhoneConnected(container)
            TogetherHost(container, app)
            SeerrHost(container, app)
            RemoteNoticeOverlay(container.remote.notices, phoneConnected = phone.connected)
            app.notFor?.let { name ->
                val text = stringResource(R.string.search_not_for, name)
                LaunchedEffect(name) {
                    container.remote.notices.show(RemoteCommand.Message(null, text, null))
                    app.saidNotFor()
                }
            }
            LoadingLine(loading, Modifier.align(Alignment.TopStart))
        }
    }
}

/** The time of day at the top right of the menus. */
@Composable
private fun BoxScope.MenuClockOverlay(app: AppViewModel) {
    val destination by app.destination.collectAsStateWithLifecycle()
    val shown = destination is Destination.Profiles || (destination is ProfileScreen && !destination.fullScreen)
    if (!shown || app.starting) return
    MenuClock()
}

/**
 * The server status over the picker and the library's screens, at the bottom where Down from the
 * last row reaches it. Not during playback (the player has its own messages) or the sign-in.
 */
@Composable
private fun BoxScope.ServerStatusOverlay(container: AppContainer, app: AppViewModel) {
    val destination by app.destination.collectAsStateWithLifecycle()
    val status by container.reachability.status.collectAsStateWithLifecycle()
    val server by container.servers.server.collectAsStateWithLifecycle()
    val current = server ?: return
    val shown = destination is Destination.Profiles || (destination is ProfileScreen && !destination.fullScreen)
    if (!shown || status.reachable || !status.host.equals(current.address.host, ignoreCase = true)) return
    ServerStatusBar(
        serverName = current.displayName,
        lastOnlineAt = status.lastOnlineAt,
        canWake = current.wakeMac != null,
        onRetry = app::retryServer,
        onWake = app::wakeServer,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
    )
}

@Composable
private fun Screens(container: AppContainer, app: AppViewModel) {
    val destination by app.destination.collectAsStateWithLifecycle()
    val server by container.servers.server.collectAsStateWithLifecycle()
    val servers by container.servers.servers.collectAsStateWithLifecycle()
    val profiles by container.profiles.profiles.collectAsStateWithLifecycle()
    val backdrop by app.backdrop.collectAsStateWithLifecycle()
    val device by container.settings.device.collectAsStateWithLifecycle()
    val update by container.updates.state.collectAsStateWithLifecycle()
    fun profile(id: String) = profiles.firstOrNull { it.id == id }
    val profileId = (destination as? ProfileScreen)?.profileId
    val profileSettings = profileId?.let { container.settings.profile(it).collectAsStateWithLifecycle().value }
    val marks = profileSettings?.watchedMarks ?: WatchedMarks.ALWAYS
    val kids = profileSettings?.kids == true
    // One playlist picker for every screen of a profile (PARITY "Playlists: add to").
    val picker = rememberPlaylistPicker()
    val profile = profileId?.let(::profile)
    val library = remember(profile?.id, server?.address) { profile?.let(container::library) }
    // The screensaver in the menus (W2): after the profile's minutes without a key. The player has its own.
    val lastKey = remember { longArrayOf(SystemClock.uptimeMillis()) }
    var saverOn by remember { mutableStateOf(false) }
    val saver = remember { ScreensaverState() }
    val rail = remember { RailState() }
    DisposableEffect(app) {
        container.phoneRemote.text = { text -> if (!PhoneText.type(text)) app.searchFor(text) }
        onDispose { container.phoneRemote.text = null }
    }
    val saverMinutes = profileSettings?.screensaverMinutes ?: 0
    val saverAllowed = profile != null && saverMinutes > 0 && !destination.fullScreen
    LaunchedEffect(saverAllowed, saverMinutes, saverOn) {
        if (!saverAllowed || saverOn) return@LaunchedEffect
        while (SystemClock.uptimeMillis() - lastKey[0] < saverMinutes * MINUTE_MS) delay(SAVER_CHECK_MS)
        saverOn = true
    }
    fun closeSaver() {
        lastKey[0] = SystemClock.uptimeMillis()
        saverOn = false
    }
    // A title or a film opened from another device: somebody is there after all.
    LaunchedEffect(destination) { closeSaver() }
    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            lastKey[0] = SystemClock.uptimeMillis()
            if (saverOn && saverAllowed) {
                screensaverKey(event, saver, onOpen = { item -> closeSaver(); profile?.let { app.openItem(it.id, item) } }, onClose = ::closeSaver)
            } else {
                false
            }
        },
    ) {
        CompositionLocalProvider(LocalWatchedMarks provides marks, LocalKids provides kids, LocalPlaylistPicker provides picker.takeIf { profile != null && !kids && !destination.fullScreen }) {
            RailHost(
                state = rail,
                entries = if (kids) RailEntry.KIDS else RailEntry.standard(liveTv = profileSettings?.liveTv == true, music = profileSettings?.music == true, photos = profileSettings?.photos == true, update = update.available != null, together = profileSettings?.together.let { it != null && it != TogetherAccess.NONE }),
                section = app.railSection(destination),
                available = profile != null && !destination.fullScreen && !(saverOn && saverAllowed),
                reduceMotion = device.reduceMotion,
                hidden = { app.starting },
                onSelect = { entry ->
                    if (profile != null) {
                        if (entry == RailEntry.UPDATE) container.updates.install()
                        app.rail(profile.id, entry)
                    }
                },
                picture = { modifier -> if (profile != null) Box(modifier) { ProfileImage(profile, server?.address, container.imageLoader, RAIL_INITIAL) } },
                footer = "Foyarr ${BuildConfig.VERSION_NAME}",
            ) {
                // Every screen keeps its scroll position and focus while Back can lead to it.
                val screens = rememberSaveableStateHolder()
                screens.SaveableStateProvider(remember(app, destination) { app.screenKey(destination) }) {
                    Destinations(container, app, destination, server, servers, profiles, backdrop, device)
                }
                LaunchedEffect(app, destination) { app.forgetScreens().forEach(screens::removeState) }
                if (profile != null) PlaylistPicker(picker, library)
            }
        }
        if (saverOn && saverAllowed && profile != null && profileSettings != null) {
            ScreensaverHost(saver, library, profileSettings.screensaverUnwatched, profileSettings.screensaverMaxAge, rememberImages(container, profile), ::closeSaver)
        }
    }
}

/** The profile's initial in the rail, where it has no picture. */
private val RAIL_INITIAL = 11.sp
private const val MINUTE_MS = 60_000L
private const val SAVER_CHECK_MS = 5_000L

@Composable
private fun Destinations(
    container: AppContainer,
    app: AppViewModel,
    destination: Destination,
    server: io.github.blackrelaxoo.foyarr.core.data.ServerConfig?,
    servers: List<io.github.blackrelaxoo.foyarr.core.data.ServerConfig>,
    profiles: List<Profile>,
    backdrop: okhttp3.HttpUrl?,
    device: DeviceSettings,
) {
    fun profile(id: String) = profiles.firstOrNull { it.id == id }

    when (val current = destination) {
        Destination.Setup -> SignInRoute(container, app, mode = SignInMode.SETUP, address = null)
        Destination.Connect -> SignInRoute(container, app, mode = SignInMode.SETUP, address = server?.address)
        Destination.AddProfile -> SignInRoute(container, app, mode = SignInMode.ADD_PROFILE, address = server?.address)
        Destination.AddServer -> SignInRoute(container, app, mode = SignInMode.ADD_SERVER, address = null)
        Destination.ChooseServer -> ChooseServerScreen(
            servers = servers,
            onChoose = { app.addProfileOn(it.key) },
            onAddServer = app::addServer,
            onBack = { app.backToProfiles(NEW_PROFILE) },
        )
        Destination.Servers -> ServersScreen(
            servers = servers,
            current = server,
            profileCounts = profiles.groupingBy { container.serverOf(it)?.key.orEmpty() }.eachCount(),
            device = device,
            actions = ServerActions(
                rename = { app.go(Destination.RenameServer(it.key)) },
                move = { s, by -> app.moveServer(s.key, by) },
                remove = { app.removeServer(it.key) },
                add = app::addServer,
                diagnostics = { app.go(Destination.Diagnostics(Destination.Servers)) },
                changeDevice = container.settings::updateDevice,
            ),
            onBack = { app.backToProfiles(NEW_PROFILE) },
        )
        is Destination.RenameServer -> {
            val target = servers.firstOrNull { it.key == current.key } ?: return Gone(app)
            RenameServerScreen(target, onSave = { app.renameServer(target.key, it) }, onBack = { app.go(Destination.Servers) })
        }
        is Destination.SignInAgain -> SignInRoute(container, app, mode = SignInMode.EXPIRED, address = server?.address, returnTo = current.returnTo)
        is Destination.Advanced -> AdvancedOptionsScreen(
            current = current.address?.let(ServerAddress::parse)?.let { at -> servers.firstOrNull { it.address == at } ?: ServerConfig(at) } ?: server,
            onSave = app::saveAdvanced,
            onCancel = {
                val back = current.returnTo?.let { Destination.SignInAgain(it) }
                app.go(back ?: if (servers.isEmpty()) Destination.Setup else Destination.AddServer)
            },
        )
        is Destination.Profiles -> {
            val model: ProfilesViewModel = viewModel(factory = viewModelFactory { initializer { ProfilesViewModel(container) } })
            val lastWatched by model.lastWatched.collectAsStateWithLifecycle()
            // The background stays when a profile is chosen; the next screen builds on top of it.
            Box(Modifier.fillMaxSize()) {
                Backdrop(backdrop, container.imageLoader)
                ProfilesScreen(
                    entries = pickerEntries(profiles, servers, device.profileOrder, container::serverOf),
                    lastWatched = lastWatched,
                    focusId = current.focusId,
                    then = app.wanted?.let { wanted ->
                        when (val request = wanted.request) {
                            is SystemRequest.Item -> wanted.title?.let { stringResource(R.string.profiles_then, it) }
                            is SystemRequest.Search -> stringResource(R.string.profiles_then_search, request.term)
                        }
                    },
                    imageServer = { container.serverOf(it)?.address },
                    imageLoader = container.imageLoader,
                    onChoose = app::choose,
                    onOptions = app::options,
                    onAdd = app::addProfile,
                    onDiagnostics = { app.go(Destination.Servers) },
                    onBackdrop = app::showBackdrop,
                )
            }
        }
        is Destination.Pin -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            val scope = rememberCoroutineScope()
            val choosing = current.purpose == PinPurpose.CHOOSE
            PinScreen(
                profile = profile,
                choosing = choosing,
                check = { pin -> if (current.purpose.adult) app.checkAdultPin(profile, current.purpose, pin) else container.profiles.checkPin(profile.id, pin) },
                onUnlocked = { app.unlocked(profile, current.purpose) },
                onChosen = { pin ->
                    // Hashing a PIN is slow on purpose, so not on the thread that draws.
                    scope.launch {
                        withContext(Dispatchers.Default) { container.profiles.setPin(profile.id, pin) }
                        app.backToProfiles(profile.id)
                    }
                },
                onBack = { app.leavePin(current) },
                // For an adult's PIN: the Jellyfin password of the adult who used the TV last.
                onForgot = {
                    val target = if (current.purpose.adult) app.adults().filter { it.id != profile.id }.maxByOrNull { it.lastUsedAt } else profile
                    if (target != null) app.go(Destination.ForgotPin(target.id, current.purpose, askedFor = profile.id))
                },
                hint = when (current.purpose) {
                    PinPurpose.LEAVE_KIDS -> stringResource(R.string.kids_leave)
                    PinPurpose.CLOSE_APP -> stringResource(R.string.kids_close)
                    PinPurpose.KIDS_OPTIONS -> stringResource(R.string.kids_adult_pin)
                    PinPurpose.KIDS_ON -> stringResource(R.string.kids_admin_pin)
                    else -> null
                },
            )
        }
        is Destination.ForgotPin -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            ForgotPinScreen(
                profile = profile,
                reset = { password -> app.resetPin(profile, password) },
                onDone = { app.pinReset(profile(current.askedFor) ?: profile, current.purpose) },
                onBack = { app.go(Destination.Pin(current.askedFor, current.purpose)) },
            )
        }
        is Destination.ProfileMenu -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            val owner = container.serverOf(profile)
            ProfileMenuScreen(
                profile = profile,
                onSetPin = { app.go(Destination.Pin(profile.id, PinPurpose.CHOOSE)) },
                onRemovePin = { app.removePin(profile) },
                onPicture = { app.go(Destination.ChoosePicture(profile.id)) },
                onRemove = { app.requestRemove(profile) },
                onDiagnostics = { app.go(Destination.Diagnostics(current)) },
                onBack = { app.backToProfiles(profile.id) },
                serverName = owner?.displayName,
                serverProfiles = profiles.count { container.serverOf(it)?.key == owner?.key },
                onRemoveServer = { owner?.let { app.removeServer(it.key) } },
                kids = container.settings.profile(profile.id).collectAsStateWithLifecycle().value.kids,
                onKids = { on, confirmed -> app.switchKids(profile, on, confirmed) },
            )
        }
        is Destination.ChoosePicture -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            AvatarScreen(
                profile = profile,
                kids = container.settings.profile(profile.id).collectAsStateWithLifecycle().value.kids,
                added = current.added,
                onChoose = { choice -> app.choosePicture(profile, choice) },
                onDone = { if (current.added) app.backToProfiles(profile.id) else app.go(Destination.ProfileMenu(profile.id)) },
            )
        }
        is Destination.Diagnostics -> DiagnosticsScreen(
            server = server,
            onRemoveServer = { server?.let { app.removeServer(it.key) } },
            onBack = { app.go(current.returnTo) },
            playback = container.capabilities.summary(),
            speed = device,
            onReset = app::requestReset,
            resetting = app.resetting.collectAsStateWithLifecycle().value,
        )
        is Destination.Home -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            key(profile.id) {
                HomeRoute(container, app, profile, current.focusId, targets(app, profile.id))
            }
        }
        is Destination.Page -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            key(current) { PageRoute(container, app, profile, current.scope, targets(app, profile.id)) }
        }
        is Destination.ComingSoon -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            ComingSoonRoute(container, app, profile)
        }
        is Destination.MyList -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            MyListRoute(container, app, profile, targets(app, profile.id))
        }
        is Destination.Search -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            SearchRoute(container, app, profile, current.query)
        }
        is Destination.Details -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            key(current.itemId) { DetailsRoute(container, app, profile, current) }
        }
        is Destination.Discover -> DiscoverRoute(container, app, profile(current.profileId) ?: return Gone(app), targets(app, current.profileId))
        is Destination.Outside -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            key(current.kind, current.id) { OutsideRoute(container, app, profile, current) }
        }
        is Destination.SeerrSignIn -> SeerrSignInRoute(container, app, profile(current.profileId) ?: return Gone(app), current.returnTo)
        is Destination.Person -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            key(current.personId) { PersonRoute(container, app, profile, current) }
        }
        is Destination.Genres -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            key(current) { GenresRoute(container, app, profile, current) }
        }
        is Destination.Browse -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            key(current) { BrowseRoute(container, app, profile, current) }
        }
        is Destination.MyMedia -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            key(current.folder?.id) { MyMediaRoute(container, app, profile, current.folder) }
        }
        is Destination.Update -> UpdateRoute(container.updates, BuildConfig.VERSION_NAME, onBack = { app.back(current.profileId) })
        is Destination.Settings -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            SettingsRoute(container, profile, onBack = { app.go(current.returnTo) }, onWake = app::wakeServer, onRemoveServer = app::removeServer, onDiagnostics = { app.go(Destination.Diagnostics(current)) }, openSeerr = current.seerr, onSeerrSignIn = { app.go(Destination.SeerrSignIn(profile.id, current.copy(seerr = true))) })
        }
        is Destination.Music -> MusicRoute(container, app, profile(current.profileId) ?: return Gone(app))
        is Destination.MusicLists -> MusicListRoute(container, app, profile(current.profileId) ?: return Gone(app), current.list)
        is Destination.MusicItem -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            key(current.itemId) { MusicItemRoute(container, app, profile, current) }
        }
        is Destination.NowPlaying -> NowPlayingRoute(container, app, profile(current.profileId) ?: return Gone(app))
        is Destination.Photos -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            key(current.folder?.id) { MyMediaRoute(container, app, profile, current.folder, photos = true) }
        }
        is Destination.Slideshow -> SlideshowRoute(container, app, profile(current.profileId) ?: return Gone(app), current)
        is Destination.LiveTv -> LiveTvRoute(container, app, profile(current.profileId) ?: return Gone(app))
        is Destination.Guide -> GuideRoute(container, app, profile(current.profileId) ?: return Gone(app))
        is Destination.Recordings -> RecordingsRoute(container, app, profile(current.profileId) ?: return Gone(app))
        is Destination.LivePlayer -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            key(current) { LivePlayerRoute(container, app, profile, current) }
        }
        is Destination.Player -> {
            val profile = profile(current.profileId) ?: return Gone(app)
            // Keyed, so the next episode gets a fresh player session.
            key(current.request) { PlayerRoute(container, app, profile, current.request) }
        }
    }
}

/** Where the tiles of the curated pages lead. */
private fun targets(app: AppViewModel, profileId: String) = HomeNavigationTargets(
    play = { item, fromStart -> app.play(profileId, item.playRequest(fromStart)) },
    details = { item -> app.openItem(profileId, item) },
)

/** The profile was removed meanwhile: back to the picker. */
@Composable
private fun Gone(app: AppViewModel) {
    LaunchedEffect(Unit) { app.backToProfiles(null) }
}

enum class SignInMode { SETUP, ADD_PROFILE, ADD_SERVER, EXPIRED }

/** The phone signs in at the proxy in front of a Seerr connected directly (IDEAS, connection without the plugin). */
@Composable
private fun SeerrSignInRoute(container: AppContainer, app: AppViewModel, profile: Profile, returnTo: Destination) {
    val application = LocalContext.current.applicationContext as Application
    val configs by container.seerrStore.configs.collectAsStateWithLifecycle()
    val address = container.serverOf(profile)?.let { configs[it.key]?.address }
    if (address == null) return LaunchedEffect(Unit) { app.go(returnTo) }
    val model: SignInViewModel = viewModel(
        key = "seerr-sign-in-${app.signInGeneration}",
        factory = viewModelFactory { initializer { SignInViewModel(application, container, address, addsProfile = false, seerr = true) } },
    )
    val state by model.state.collectAsStateWithLifecycle()
    val browser by model.browser.collectAsStateWithLifecycle()
    LaunchedEffect(state.flow.phase) {
        if (state.flow.phase == SignInState.Phase.SIGNED_IN) {
            delay(1_200)
            app.go(returnTo)
        }
    }
    BackHandler(enabled = !state.flow.showBrowser) { app.go(returnTo) }
    SignInScreen(
        state = state, browser = browser, expired = true, resume = null, seerr = true,
        onUseRemote = model::useRemote, onAddress = {}, onRestart = model::restart, onAdvanced = {}, onLater = { app.go(returnTo) },
    )
}

@Composable
private fun SignInRoute(container: AppContainer, app: AppViewModel, mode: SignInMode, address: ServerAddress?, returnTo: Destination? = null) {
    val application = LocalContext.current.applicationContext as Application
    val model: SignInViewModel = viewModel(
        key = "sign-in-${app.signInGeneration}",
        factory = viewModelFactory { initializer { SignInViewModel(application, container, address, addsProfile = mode != SignInMode.EXPIRED) } },
    )
    val state by model.state.collectAsStateWithLifecycle()
    val browser by model.browser.collectAsStateWithLifecycle()
    val leave = { app.returnAfterSignIn(returnTo ?: Destination.Profiles(container.profiles.lastUsed()?.id)) }
    if (mode == SignInMode.EXPIRED) {
        LaunchedEffect(state.flow.phase) {
            if (state.flow.phase == SignInState.Phase.SIGNED_IN) {
                delay(1_200)
                leave()
            }
        }
    } else {
        val done = state.profile as? ProfileSignIn.State.Done
        LaunchedEffect(done) {
            if (done != null) {
                delay(1_200)
                app.profileAdded(done.profile)
            }
        }
    }
    SignInScreen(
        state = state,
        browser = browser,
        expired = mode == SignInMode.EXPIRED,
        resume = (returnTo as? Destination.Player)?.let { ResumeHint(it.request.name, formatTime(it.request.startMs)) },
        onUseRemote = model::useRemote,
        onAddress = model::enterAddress,
        onRestart = model::restart,
        onAdvanced = { app.go(Destination.Advanced(returnTo.takeIf { mode == SignInMode.EXPIRED } ?: Destination.Profiles().takeIf { mode == SignInMode.EXPIRED }, model.serverAddress)) },
        onLater = { if (mode == SignInMode.ADD_PROFILE || mode == SignInMode.ADD_SERVER) app.leaveAdding() else app.backToProfiles(container.profiles.lastUsed()?.id) },
        addingProfile = mode == SignInMode.ADD_PROFILE,
        addingServer = mode == SignInMode.ADD_SERVER,
        onSignIn = model::signIn,
        onQuickConnect = model::startQuickConnect,
        onCloseLogin = model::closeLogin,
        onFound = model::useFound,
        onInvitation = model::openInvitation,
    )
}
