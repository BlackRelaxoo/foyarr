package io.github.blackrelaxoo.foyarr

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import io.github.blackrelaxoo.foyarr.core.auth.pairing.AssetSource
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.BrowserGoneException
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.LoginScripts
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.SilentSignIn
import io.github.blackrelaxoo.foyarr.core.auth.storage.AndroidKeystoreKey
import io.github.blackrelaxoo.foyarr.core.auth.storage.EncryptedCookieStorage
import io.github.blackrelaxoo.foyarr.core.auth.storage.EncryptedSecretStore
import io.github.blackrelaxoo.foyarr.core.auth.storage.FileBlobStore
import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.CrashReports
import io.github.blackrelaxoo.foyarr.core.data.SecretServerRepository
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.ServerRepository
import io.github.blackrelaxoo.foyarr.core.data.home.HomeCache
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.SdkJellyfinAccounts
import io.github.blackrelaxoo.foyarr.core.data.library.ImageUrls
import io.github.blackrelaxoo.foyarr.core.data.library.NextUpOptions
import io.github.blackrelaxoo.foyarr.core.data.library.PendingPositions
import io.github.blackrelaxoo.foyarr.core.data.library.PositionSync
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.library.SdkLibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.StoredPendingPositions
import io.github.blackrelaxoo.foyarr.core.data.livetv.SdkLiveTv
import io.github.blackrelaxoo.foyarr.core.data.music.SdkMusicLibrary
import io.github.blackrelaxoo.foyarr.core.data.profiles.Moment
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.profiles.ProfileRepository
import io.github.blackrelaxoo.foyarr.core.data.profiles.SecretProfileRepository
import io.github.blackrelaxoo.foyarr.core.data.remote.ServerConnection
import io.github.blackrelaxoo.foyarr.core.data.seerr.CompanionAnswer
import io.github.blackrelaxoo.foyarr.core.data.seerr.CompanionSeerr
import io.github.blackrelaxoo.foyarr.core.data.seerr.DirectSeerr
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrConfig
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrSource
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrStore
import io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings
import io.github.blackrelaxoo.foyarr.core.data.settings.SettingsRepository
import io.github.blackrelaxoo.foyarr.core.data.together.SdkSyncPlay
import io.github.blackrelaxoo.foyarr.core.data.together.SyncPlay
import io.github.blackrelaxoo.foyarr.core.data.together.TogetherAccess
import io.github.blackrelaxoo.foyarr.core.data.update.Updates
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.ClientLogUploader
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.JellyfinAuthorization
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerDiscovery
import io.github.blackrelaxoo.foyarr.core.network.ServerProbe
import io.github.blackrelaxoo.foyarr.core.network.ServerReachability
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.network.ServerSocket
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.player.AndroidDeviceCapabilities
import io.github.blackrelaxoo.foyarr.core.player.AwayQuality
import io.github.blackrelaxoo.foyarr.core.player.BitrateLimits
import io.github.blackrelaxoo.foyarr.core.player.DeviceCapabilities
import io.github.blackrelaxoo.foyarr.core.player.DeviceProfiles
import io.github.blackrelaxoo.foyarr.core.player.FoyarrPlayer
import io.github.blackrelaxoo.foyarr.core.player.JellyfinPlayback
import io.github.blackrelaxoo.foyarr.core.player.PlaybackReport
import io.github.blackrelaxoo.foyarr.core.player.music.MusicPlayer
import io.github.blackrelaxoo.foyarr.core.player.music.MusicSource
import io.github.blackrelaxoo.foyarr.core.player.music.MusicStreams
import io.github.blackrelaxoo.foyarr.core.player.together.WatchTogether
import io.github.blackrelaxoo.foyarr.home.SpeedMeter
import io.github.blackrelaxoo.foyarr.music.MusicService
import io.github.blackrelaxoo.foyarr.signin.WebViewLoginBrowser
import io.github.blackrelaxoo.foyarr.update.AppUpdates
import io.github.blackrelaxoo.foyarr.update.REPOSITORY_IS_PUBLIC
import io.github.blackrelaxoo.foyarr.update.SystemInstaller
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/**
 * Every long-lived object of the app, wired by hand. There is exactly one [OkHttpClient]; every
 * request (SDK, images, video, subtitles, WebSocket) must use [httpClient].
 */
class AppContainer(
    context: Context,
    secretStore: SecretStore? = null,
    /** Finds Jellyfin servers on the local network; tests point it at fake servers. */
    val discovery: ServerDiscovery = ServerDiscovery(),
) {
    private val appContext = context.applicationContext

    /** Encrypted with a key in the Android Keystore; tests pass an in-memory store instead. */
    // The key is looked up once: every lookup is a round trip to the Keystore.
    private val secretsKey by lazy { AndroidKeystoreKey.getOrCreate("foyarr-secrets") }

    val secrets: SecretStore = secretStore ?: EncryptedSecretStore(
        key = { secretsKey },
        blobs = FileBlobStore(File(appContext.noBackupFilesDir, "secrets")),
        // Encrypting and writing never happen on the thread that draws the screen.
        writer = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "secrets") },
    )

    val servers: ServerRepository = SecretServerRepository(secrets)

    val session = MutableServerSession(servers.server.value?.let { ServerSession(it.address, customHeaders = it.customHeaders) })

    val cookieJar = HostBoundCookieJar(session, EncryptedCookieStorage(secrets))

    val proxyMonitor = ProxySessionMonitor()

    /** Whether the server in use answers, learnt from every request of [httpClient]. */
    val reachability = ServerReachability(session).also { r -> session.onServerChanged = r::serverChanged }

    /** Counts up each time the server in use answers again after it could not be reached. */
    val serverBack: StateFlow<Int> get() = reachability.back

    val deviceName: String = Settings.Global.getString(appContext.contentResolver, Settings.Global.DEVICE_NAME)
        ?.takeIf { it.isNotBlank() } ?: Build.MODEL

    val identity = ClientIdentity(
        clientName = "Foyarr",
        clientVersion = BuildConfig.VERSION_NAME,
        deviceName = deviceName,
        deviceId = secrets.getString(DEVICE_ID) ?: UUID.randomUUID().toString().also { secrets.putString(DEVICE_ID, it) },
    )

    val httpClient: OkHttpClient = FoyarrHttpClient.create(
        sessions = session,
        cookieJar = cookieJar,
        identity = identity,
        monitor = proxyMonitor,
        userAgent = "Foyarr/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE}; ${Build.MODEL})",
        reachability = reachability,
    )

    val probe = ServerProbe(httpClient)

    /** Checks addresses found on the network; short timeouts, so one that cannot be reached is dropped quickly. */
    val discoveryProbe = ServerProbe(httpClient.newBuilder().connectTimeout(2, TimeUnit.SECONDS).callTimeout(4, TimeUnit.SECONDS).build())

    /** Jellyfin SDK clients, built on [httpClient]. */
    val apis = JellyfinApiFactory(httpClient, identity)

    val profiles: ProfileRepository = SecretProfileRepository(secrets, clock = { Moment.now(appContext) })

    /** Playback positions the server has not received yet (it could not be reached). */
    val pendingPositions: PendingPositions = StoredPendingPositions(secrets)

    /** Settings of this TV and of each profile. */
    val settings = SettingsRepository(secrets)

    /** The last home screen of each profile, shown at once on the next visit. */
    val homeCache = HomeCache(secrets)

    /** Top 10 and "Popular with you all" from the profiles of the same server on this TV. */
    val household = io.github.blackrelaxoo.foyarr.core.data.home.HouseholdSource(
        others = { profile -> profiles.profiles.value.filter { it.serverId == profile.serverId && it.id != profile.id }.map { it to library(it) } },
    )

    /** The speed targets of the home screen, measured on this device. */
    val speed = SpeedMeter(settings)

    /** Image addresses for the current server, in the size they are shown. */
    fun images(): ImageUrls? = servers.server.value?.address?.let { ImageUrls(it, small = { settings.device.value.smallImages }) }

    /** Too weak for a video behind the menus (N5): Android says so, or the TV missed the speed targets. */
    fun weak(device: DeviceSettings): Boolean = lowRam || device.reduceMotion || device.smallImages || (device.slowFramesPercent ?: 0f) > SpeedMeter.SLOW_FRAMES_TARGET

    private val lowRam: Boolean by lazy { (appContext.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice }

    /** The quality a tight connection away from home allowed last (W7), so the next episode starts with it. */
    val awayQuality = AwayQuality()

    fun bitrateLimits(): BitrateLimits = settings.device.value.let { BitrateLimits(it.homeBitrate, it.awayBitrate, awayQuality.now().takeIf { _ -> it.adaptAway }) }

    /** Stores when each saved server answered last; when the app goes to the background, and when one stops answering. */
    fun saveLastOnline() {
        servers.servers.value.forEach { server ->
            val last = reachability.lastOnlineAt(server.address.host)
            if (last > server.lastOnlineAt) servers.update(server.key) { it.copy(lastOnlineAt = last) }
        }
    }

    /** The server [profile] belongs to. */
    fun serverOf(profile: Profile): ServerConfig? = servers.forProfile(profile.serverId)

    /** The proxy session (no Jellyfin token) of the server in use. */
    fun serverSession(server: ServerConfig = servers.server.value ?: error("no server")) =
        ServerSession(server.address, customHeaders = server.customHeaders)

    /** A title or a search the TV's own search sent; the app takes it and sets it back to null. */
    val systemRequests = kotlinx.coroutines.flow.MutableStateFlow<io.github.blackrelaxoo.foyarr.search.SystemRequest?>(null)

    /** The profile signed in on the TV now, null on the picker. */
    val activeProfile = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    var activeProfileId: String? by activeProfile::value

    /** Whether the app is on the TV's screen. */
    val onScreen = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Whether there is a queue of music, playing or paused, also in the background. */
    private val mutableMusicActive = kotlinx.coroutines.flow.MutableStateFlow(false)
    val musicActive: StateFlow<Boolean> = mutableMusicActive

    fun accounts(address: ServerAddress) = SdkJellyfinAccounts(apis, address)

    fun library(profile: Profile): SdkLibraryRepository? {
        val address = serverOf(profile)?.address ?: return null
        val token = profiles.token(profile.id) ?: return null
        return SdkLibraryRepository(apis, address, profile.id, token, nextUp = { settings.profile(profile.id).value.let { NextUpOptions(it.nextUpDays, it.nextUpRewatching) } }, liveTv = { hasLiveTv(profile) })
    }

    fun musicLibrary(profile: Profile): SdkMusicLibrary? {
        val address = serverOf(profile)?.address ?: return null
        val token = profiles.token(profile.id) ?: return null
        return SdkMusicLibrary(apis, address, profile.id, token)
    }

    /** Tests replace it. */
    var createMusicPlayer: (MusicSource) -> androidx.media3.common.Player = { source ->
        FoyarrPlayer.createForMusic(appContext, httpClient, settings.device.value.advanced, source.streams)
    }

    /** Nobody waits for work in the background: what goes wrong there is logged and ends only that work, not the app. */
    private val safetyNet = CoroutineExceptionHandler { _, error -> AppLog.e("Background", "Work in the background failed", error) }

    /** The queue and the player of the music, for the whole app. Main thread only. */
    private val musicLazy = lazy {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + safetyNet)
        MusicPlayer(
            createPlayer = { source -> createMusicPlayer(source) },
            scope = scope,
            reportScope = backgroundScope,
        ).also { player ->
            scope.launch { MusicService.follow(appContext, player) }
            scope.launch { player.state.collect { mutableMusicActive.value = it.active } }
        }
    }

    val music by musicLazy

    fun stopMusic() = whenMusic { it.stop() }
    fun pauseMusic() = whenMusic { it.pause() }
    fun musicSignedInAgain() = whenMusic { it.signedInAgain() }

    private fun whenMusic(action: (MusicPlayer) -> Unit) {
        if (musicLazy.isInitialized()) action(music)
    }

    /** Where the music of [profile] comes from; null when it is signed out. */
    fun musicSource(profile: Profile): MusicSource? {
        val address = serverOf(profile)?.address ?: return null
        val playback = playback(profile) ?: return null
        val home = kotlinx.coroutines.flow.MutableStateFlow(false)
        backgroundScope.launch { home.value = playback.onHomeNetwork() }
        val streams = MusicStreams(address, playback, { capabilities.tuned(settings.device.value.advanced) }, maxBitrate = { bitrateLimits().start(home.value) })
        return MusicSource(profile.id, playback, streams)
    }

    /** What the server has besides films and series: Live TV, music and photos, asked on visits of the home screen. */
    suspend fun checkSections(profile: Profile) {
        checkLiveTv(profile)
        checkTogether(profile)
        val found = try {
            musicLibrary(profile)?.available()
        } catch (_: ProxyExpiredException) {
            null // the app asks to sign in once more by itself
        } ?: return
        val now = settings.profile(profile.id).value
        if (found.music != now.music || found.photos != now.photos) settings.updateProfile(profile.id) { it.copy(music = found.music, photos = found.photos) }
    }

    fun liveTv(profile: Profile): SdkLiveTv? {
        val address = serverOf(profile)?.address ?: return null
        val token = profiles.token(profile.id) ?: return null
        return SdkLiveTv(apis, address, profile.id, token)
    }

    /** Channels carry no age rating, so a kids' profile has no Live TV. */
    fun hasLiveTv(profile: Profile): Boolean = settings.profile(profile.id).value.let { it.liveTv && !it.kids }

    /** Whether the server has Live TV for [profile], asked quietly on visits of the home screen and remembered. */
    private suspend fun checkLiveTv(profile: Profile) {
        val found = try {
            liveTv(profile)?.available()
        } catch (_: ProxyExpiredException) {
            null // the app asks to sign in once more by itself
        }
        if (found != null && found != settings.profile(profile.id).value.liveTv) settings.updateProfile(profile.id) { it.copy(liveTv = found) }
    }

    fun syncPlay(profile: Profile): SyncPlay? {
        val address = serverOf(profile)?.address ?: return null
        val token = profiles.token(profile.id) ?: return null
        return SdkSyncPlay(apis, address, token)
    }

    /** What [profile] may do with groups. In a kids' profile somebody else would choose what plays, so it has none. */
    fun mayTogether(profile: Profile): TogetherAccess = settings.profile(profile.id).value.let { if (it.kids) TogetherAccess.NONE else it.together }

    private suspend fun checkTogether(profile: Profile) {
        val found = try {
            syncPlay(profile)?.access()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null // asked again on the next visit
        } ?: return
        if (found != settings.profile(profile.id).value.together) settings.updateProfile(profile.id) { it.copy(together = found) }
    }

    /** The start of the next episode, fetched ahead (W4); one cache for the whole app. */
    private val nextCacheLazy = lazy { io.github.blackrelaxoo.foyarr.core.player.NextCache(appContext) }
    val nextCache by nextCacheLazy

    /**
     * After a server was removed: the sign-in page's cookies (the proxy and the identity provider
     * would otherwise sign in again without asking), every cached image and every preloaded
     * episode. Images are cached by address, not by server, so all of them go; they load again.
     */
    suspend fun forgetServerTraces() {
        runCatching { clearWebLogins() }.onFailure { AppLog.w("App", "Sign-in page cookies not cleared: ${it.javaClass.simpleName}") }
        withContext(Dispatchers.IO) {
            imageLoader.memoryCache?.clear()
            runCatching { imageLoader.diskCache?.clear() }
            if (nextCacheLazy.isInitialized()) runCatching { nextCache.clear() }
        }
    }

    /** Clears the cookies, data and cached pictures of the WebView used by proxy sign-in; tests replace it. */
    var clearWebLogins: () -> Unit = { WebViewLoginBrowser.forgetEverything(appContext) }

    /** "Reset app": Android deletes all of the app's data and closes it, like a fresh install; tests replace it. */
    var wipeAppData: () -> Unit = {
        (appContext.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).clearApplicationUserData()
    }

    /** Per server: the plugin, or the Seerr connected directly; per profile: news about its requests (IDEAS C5, S1 to S6). */
    val seerrStore = SeerrStore(secrets)

    /** Checks a Seerr behind a proxy of its own during the phone sign-in for it. */
    val seerrProbe = ServerProbe.ofSeerr(httpClient)

    private class SeerrWay(val of: List<Any?>, val source: SeerrSource?)

    private val seerrWays = java.util.concurrent.ConcurrentHashMap<String, SeerrWay>()
    private val pluginAsked = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * The way to Seerr for [profile]: the plugin on its server first, then a Seerr connected directly.
     * Null without either, and always for a kids' profile. The same one until something about it changes.
     */
    fun seerr(profile: Profile): SeerrSource? {
        if (settings.profile(profile.id).value.kids) return null
        val server = serverOf(profile) ?: return null
        val plugin = seerrStore.plugins.value[server.key]?.can.orEmpty()
        val config = seerrStore.configs.value[server.key]
        val token = profiles.token(profile.id)
        val of = listOf(server.address, plugin, config, token)
        return seerrWays.compute(profile.id) { _, known ->
            known?.takeIf { it.of == of } ?: SeerrWay(
                of,
                when {
                    plugin.isNotEmpty() && token != null -> CompanionSeerr(
                        client = httpClient,
                        address = server.address,
                        authorization = JellyfinAuthorization.headerValue(identity, token),
                        can = plugin,
                        language = listOf(locale().language, locale().country).filter { it.isNotEmpty() }.joinToString("-"),
                        region = locale().country.ifEmpty { null },
                        onTrouble = { askPluginAgain(profile) },
                    )
                    config != null -> directSeerr(config, profile)
                    else -> null
                },
            )
        }?.source
    }

    fun directSeerr(config: SeerrConfig, profile: Profile) = DirectSeerr(
        client = httpClient,
        config = config,
        jellyfinUserId = profile.id,
        language = locale().language,
        region = locale().country.ifEmpty { null },
        library = library(profile),
        signIn = { silentSignIn(it) },
    )

    private fun locale() = appContext.resources.configuration.locales[0]

    /** Asks [profile]'s server for the plugin Foyarr Companion. Without an answer, what was known stays. */
    suspend fun checkPlugin(profile: Profile) {
        if (settings.profile(profile.id).value.kids) return
        val server = serverOf(profile) ?: return
        val token = profiles.token(profile.id) ?: return
        pluginAsked[server.key] = SystemClock.elapsedRealtime()
        when (val answer = CompanionSeerr.find(httpClient, server.address, JellyfinAuthorization.headerValue(identity, token))) {
            is CompanionAnswer.There -> seerrStore.savePlugin(server.key, answer.plugin)
            CompanionAnswer.NotThere -> seerrStore.savePlugin(server.key, null)
            CompanionAnswer.Unknown -> Unit
        }
    }

    /** The plugin could not do something: maybe it can do less now. Not more than twice a minute. */
    private fun askPluginAgain(profile: Profile) {
        val key = serverOf(profile)?.key ?: return
        val last = pluginAsked[key]
        if (last != null && SystemClock.elapsedRealtime() - last < PLUGIN_AGAIN_MS) return
        backgroundScope.launch { checkPlugin(profile) }
    }

    /** Signs a second host in with the session the proxy already knows from the TV's sign-in; tests replace it. */
    var silentSignIn: suspend (HttpUrl) -> Boolean = { url ->
        // A TV without a working web view, or one that loses it, simply is not signed in.
        val browser = withContext(Dispatchers.Main) { runCatching { WebViewLoginBrowser(appContext, LoginScripts(assets)) }.getOrNull() }
        try {
            browser != null && SilentSignIn(cookieJar).signIn(browser, url)
        } catch (_: BrowserGoneException) {
            false
        } finally {
            withContext(NonCancellable + Dispatchers.Main) { browser?.destroy() }
        }
    }

    private fun sameDomain(a: ServerAddress, b: ServerAddress): Boolean =
        a.host.equals(b.host, ignoreCase = true) || a.baseUrl.topPrivateDomain()?.let { it == b.baseUrl.topPrivateDomain() } == true

    fun playback(profile: Profile): JellyfinPlayback? {
        val address = serverOf(profile)?.address ?: return null
        val token = profiles.token(profile.id) ?: return null
        return JellyfinPlayback(apis, address, profile.id, token, pendingPositions, sound = volume::level)
    }

    /**
     * Sends positions kept on the device for [profile], quietly in the background. Called when a
     * profile is chosen, after "Sign in once more", when the network comes back and when the home
     * screen refreshes. Positions that cannot be sent yet stay kept.
     */
    fun syncPositions(profile: Profile) {
        if (pendingPositions.all(profile.id).isEmpty()) return
        val library = library(profile) ?: return
        backgroundScope.launch {
            try {
                PositionSync(pendingPositions, profile.id, library).flush()
            } catch (_: ProxyExpiredException) {
                // The app shows "Sign in once more"; the positions go out after it.
            }
        }
    }

    /** Work that must finish even when its screen closes, such as the stop report of a playback. */
    val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + safetyNet)

    private val trends = io.github.blackrelaxoo.foyarr.core.data.home.TrendsSource(secrets, backgroundScope)

    /** The Top 10 from real trends (S6), only with Seerr. A kids' profile never asks it and keeps the server's own. */
    suspend fun trends(profile: Profile, library: SdkLibraryRepository, category: io.github.blackrelaxoo.foyarr.core.data.home.Category): List<String> {
        val seerr = seerr(profile) ?: return emptyList()
        return trends.of(profile.id, category, seerr, library)
    }

    fun forgetTrends(profileId: String) = trends.remove(profileId)

    /** New versions of the app itself (A2); never in a debug build. */
    val updates by lazy { createUpdates() }

    /** Replaced in tests, which have a release server of their own. */
    var createUpdates: () -> AppUpdates = {
        AppUpdates(
            enabled = REPOSITORY_IS_PUBLIC && !BuildConfig.DEBUG,
            updates = Updates(httpClient, BuildConfig.VERSION_NAME),
            settings = settings,
            folder = File(appContext.cacheDir, "update"),
            installer = SystemInstaller(appContext),
            scope = backgroundScope,
        )
    }

    /** What this device decodes and shows. Read once; the TV does not change while the app runs. */
    val capabilities: DeviceCapabilities by lazy {
        AndroidDeviceCapabilities.read(appContext).also { AppLog.i("Playback", "Device: ${it.summary()}") }
    }

    /** Documents for the own Jellyfin server's log folder: the capabilities report and crash reports. */
    val clientLogs = ClientLogUploader(httpClient, identity)

    /** App version, device and Android: the head of every report, nothing personal. */
    fun about(): String = "App: Foyarr ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
        "Device: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
        "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    /** Crashes are written down at once and sent on the next start, only when switched on. */
    val crashReports = CrashReports(File(appContext.filesDir, "crashes"), ::about).also { it.install() }

    /** Sends [text] to the server of [profile], signed in as that profile. Null: not signed in. */
    suspend fun sendDocument(profile: Profile, text: String): ClientLogUploader.Result? {
        val address = serverOf(profile)?.address ?: return null
        val token = profiles.token(profile.id) ?: return null
        return clientLogs.upload(address, token, text)
    }

    /** "Report playback capabilities": what this TV decodes and the device profile as sent. */
    fun playbackReport(): String {
        val device = settings.device.value
        val tuned = capabilities.tuned(device.advanced)
        return PlaybackReport.text(about(), tuned, DeviceProfiles.build(tuned, pgsDirect = device.pgsDirect, assDirect = device.assDirect))
    }

    /** Images (Coil) use the same client as everything else. */
    val imageLoader: coil3.ImageLoader = coil3.ImageLoader.Builder(appContext)
        .components { add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { httpClient })) }
        .build()

    /** Files from the APK's assets, for the phone page and the login scripts. */
    val assets = AssetSource { name ->
        try {
            appContext.assets.open(name).use { it.readBytes() }
        } catch (_: java.io.IOException) {
            null
        }
    }

    private val volume = io.github.blackrelaxoo.foyarr.remote.TvVolume(appContext)

    /** The main thread, for what goes on when the screen that began it is gone. */
    val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + safetyNet)

    /** The group this TV watches with; the connection of [remote] brings its messages. */
    val together = WatchTogether(
        scope = uiScope,
        background = backgroundScope,
        clock = android.os.SystemClock::elapsedRealtime,
    )

    /** The Jellyfin dashboard and other Jellyfin apps as a remote control. */
    val remote = io.github.blackrelaxoo.foyarr.remote.RemoteControl(
        container = this,
        connection = ServerConnection(ServerSocket(httpClient, identity), serverBack),
        volume = volume,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + safetyNet),
    )

    /** What plays now, for the phone's remote; null while nothing does. */
    val nowPlaying = kotlinx.coroutines.flow.MutableStateFlow<io.github.blackrelaxoo.foyarr.remote.NowPlaying?>(null)

    /** The phone as a remote control (IDEAS C1). */
    val phoneRemote = io.github.blackrelaxoo.foyarr.remote.PhoneRemote(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + safetyNet),
        assets = { name -> assets.read("phone/$name") },
        tvName = deviceName,
        findAddress = { io.github.blackrelaxoo.foyarr.signin.LanAddress.find(appContext) },
        settings = { settings.device.value },
        nowPlaying = nowPlaying,
    )

    init {
        // Every saved server keeps its own proxy session: its host gets its cookies and headers.
        // Unconfined: the network layer knows a server the moment it is saved.
        backgroundScope.launch(Dispatchers.Unconfined, start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            combine(servers.servers, seerrStore.configs) { list, seerr ->
                list.map { ServerSession(it.address, customHeaders = it.customHeaders) } + list.mapNotNull { server ->
                    // Seerr's own proxy headers; without any, behind the same proxy, Jellyfin's, but only on the same domain.
                    seerr[server.key]?.let { ServerSession(it.address, customHeaders = it.headers.ifEmpty { server.customHeaders.takeIf { _ -> sameDomain(it.address, server.address) }.orEmpty() }) }
                }
            }.collect(session::setSaved)
        }
        // "Last online" survives a restart; a server that stopped answering is noted at once.
        servers.servers.value.forEach { reachability.remember(it.address.host, it.lastOnlineAt) }
        reachability.serverChanged()
        backgroundScope.launch {
            reachability.status.collect { status -> if (!status.reachable) saveLastOnline() }
        }
        // A server saved before milestone 3 learns its Jellyfin id from its profiles.
        servers.servers.value.singleOrNull { it.id == null }?.let { old ->
            profiles.profiles.value.firstOrNull()?.serverId?.takeIf { it.isNotEmpty() }?.let { id -> servers.update(old.key) { it.copy(id = id) } }
        }
        // Crash reports of an earlier run, to the server of the last profile, if switched on.
        backgroundScope.launch {
            val device = settings.device.value
            crashReports.sendPending(device.crashReports, device.crashReportLog) { text ->
                val profile = profiles.lastUsed() ?: return@sendPending false
                sendDocument(profile, text) is ClientLogUploader.Result.Sent
            }
        }
        // The network came back: send what was kept while it was gone.
        runCatching {
            appContext.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        val id = activeProfileId ?: return
                        profiles.profiles.value.firstOrNull { it.id == id }?.let(::syncPositions)
                    }
                },
            )
        }
        // The log is redacted before it is stored; logcat only in debug builds.
        if (BuildConfig.DEBUG) AppLog.sink = AppLog.Sink { entry -> Log.println(priority(entry.level), "Foyarr/${entry.tag}", entry.message) }
    }

    private fun priority(level: AppLog.Level) = when (level) {
        AppLog.Level.DEBUG -> Log.DEBUG
        AppLog.Level.INFO -> Log.INFO
        AppLog.Level.WARN -> Log.WARN
        AppLog.Level.ERROR -> Log.ERROR
    }

    private companion object {
        const val DEVICE_ID = "device_id"
        const val PLUGIN_AGAIN_MS = 30_000L
    }
}
