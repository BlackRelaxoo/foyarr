package io.github.blackrelaxoo.foyarr.signin

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingHttpServer
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingSession
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneBridge
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhonePageEndpoint
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.LoginScripts
import io.github.blackrelaxoo.foyarr.core.auth.signin.Problem
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInFlow
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInState
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.profiles.ProfileSignIn
import io.github.blackrelaxoo.foyarr.core.network.DiscoveredServer
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerInfo
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the sign-in screen shows. */
data class SignInUiState(
    val flow: SignInState = SignInState(),
    /** `192.168.1.20:8099`, or null without a network. */
    val lanAddress: String? = null,
    val code: String = "",
    val noNetwork: Boolean = false,
    /** "Enter with the remote" before an address is known: the TV asks for it. */
    val enteringAddress: Boolean = false,
    val addressError: Boolean = false,
    /** "Enter with the remote" after the proxy: the TV asks for the Jellyfin user and password. */
    val enteringLogin: Boolean = false,
    /** The Jellyfin sign-in after the proxy, or null for "Sign in once more". */
    val profile: ProfileSignIn.State? = null,
    /** Jellyfin servers that answered on the local network, while the address is not known yet. */
    val found: List<DiscoveredServer> = emptyList(),
    /** The address entry was opened with "I have an invitation". */
    val invitation: Boolean = false,
) {
    val qrContent: String? get() = lanAddress?.let { "http://$it/#$code" }
}

/**
 * One sign-in screen: runs the phone page server while it is open and drives [SignInFlow].
 * [knownAddress] is set when the server is known ("Sign in once more", adding a profile).
 * With [addsProfile] the phone continues with the Jellyfin sign-in once the proxy lets it through.
 */
class SignInViewModel(
    application: Application,
    private val container: AppContainer,
    private val knownAddress: ServerAddress?,
    private val addsProfile: Boolean,
    /** The proxy in front of the Seerr at [knownAddress]; the Jellyfin server in use stays the one in use. */
    private val seerr: Boolean = false,
) : AndroidViewModel(application) {

    private val mutableState = MutableStateFlow(SignInUiState())
    val state: StateFlow<SignInUiState> = mutableState.asStateFlow()

    /** The WebView, once a proxy page is opened; shown full screen when needed. */
    private val mutableBrowser = MutableStateFlow<WebViewLoginBrowser?>(null)
    val browser: StateFlow<WebViewLoginBrowser?> = mutableBrowser.asStateFlow()

    private val scripts = LoginScripts(container.assets)
    private val pairing = PairingSession(onCodeChanged = { code -> mutableState.update { it.copy(code = code) } })
    private var server: PairingHttpServer? = null
    private var flowWatcher: Job? = null
    private var profileWatcher: Job? = null
    private var profileSignIn: ProfileSignIn? = null
    private var flow: SignInFlow = newFlow()
    private var ticker: Job? = null

    /** "Enter with the remote" was chosen: the Jellyfin sign-in then also opens on the TV. */
    private var remoteChosen = false

    /** The phone page always talks to the current flow, also after "Try again". */
    private val bridge = object : PhoneBridge {
        override fun screen() = flow.screen()
        override fun onAction(action: PhoneAction) = flow.onAction(action)
        override fun exportLog() = flow.exportLog()
    }

    init {
        startPhonePage()
        flow.start()
        if (knownAddress == null) discover()
    }

    /** Asks the local network for Jellyfin servers once; nothing changes if none answers within 3 s. */
    private fun discover() {
        viewModelScope.launch {
            val checking = mutableSetOf<String>()
            val checked = mutableListOf<DiscoveredServer>()
            runCatching {
                container.discovery.discover().collect { servers ->
                    // Each answer is checked before it is offered: its own address, that host on
                    // 8096, the sender's IP on 8096; the first that answers is the one shown and used.
                    servers.filter { checking.add(it.id) }.forEach { server ->
                        launch {
                            val usable = container.discovery.check(server) { container.discoveryProbe.probe(it) }
                            if (usable == null) {
                                AppLog.i(TAG, "A server answered on the network but none of its ${server.candidates.size} addresses can be reached")
                                return@launch
                            }
                            if (usable.address != server.candidates.first()) AppLog.i(TAG, "Found server reachable at another address than its answer named")
                            checked += usable
                            mutableState.update { it.copy(found = checked.toList()) }
                        }
                    }
                }
            }.onFailure { AppLog.w(TAG, "Server discovery failed: ${it.javaClass.simpleName}") }
        }
    }

    /** "Found on your Wi-Fi": one press fills in the address and checks it. */
    fun useFound(server: DiscoveredServer) {
        flow.enterAddress(server.address.toString())
    }

    private fun newFlow(): SignInFlow {
        val profile = if (addsProfile) ProfileSignIn(CoroutineScope(viewModelScope.coroutineContext + Dispatchers.IO), container.profiles) else null
        profileSignIn = profile
        profileWatcher?.cancel()
        profileWatcher = profile?.let { p ->
            viewModelScope.launch {
                p.state.collect { profileState ->
                    // Whoever chose the remote for the proxy has no phone at hand for Jellyfin either.
                    val login = profileState is ProfileSignIn.State.WaitingForPhone && remoteChosen
                    mutableState.update { it.copy(profile = profileState, enteringLogin = it.enteringLogin || login) }
                    // The proxy ended while the phone was on the Jellyfin sign-in: start over.
                    if (profileState == ProfileSignIn.State.ProxyExpired) restart()
                }
            }
        }
        val created = SignInFlow(
            scope = viewModelScope,
            session = if (seerr) MutableServerSession() else container.session,
            cookieJar = container.cookieJar,
            probe = if (seerr) container.seerrProbe else container.probe,
            browserFactory = {
                mutableBrowser.value?.destroy()
                mutableBrowser.value = null
                WebViewLoginBrowser(getApplication(), scripts).also { mutableBrowser.value = it }
            },
            knownAddress = knownAddress,
            customHeaders = { address -> container.servers.servers.value.firstOrNull { it.address == address }?.customHeaders.orEmpty() },
            onServerReady = if (seerr) { _, _ -> } else ::serverReady,
            afterProxy = profile,
            seerr = seerr,
        )
        flowWatcher?.cancel()
        flowWatcher = viewModelScope.launch { created.state.collect { flowState -> mutableState.update { it.copy(flow = flowState, enteringAddress = it.enteringAddress && flowState.phase == SignInState.Phase.WAITING_FOR_PHONE) } } }
        return created
    }

    private fun startPhonePage() {
        val lan = LanAddress.find(getApplication())
        if (lan == null) {
            mutableState.update { it.copy(noNetwork = true, code = pairing.code) }
            return
        }
        val endpoint = PhonePageEndpoint(pairing, bridge, { name -> container.assets.read("phone/$name") }, tvName = container.deviceName)
        viewModelScope.launch {
            val started = withContext(Dispatchers.IO) {
                runCatching { PairingHttpServer(lan, endpoint).also { it.start() } }
                    .onFailure { AppLog.e(TAG, "Phone page server did not start", it) }
                    .getOrNull()
            }
            server = started
            mutableState.update { it.copy(lanAddress = started?.let { s -> "${lan.hostAddress}:${s.port}" }, code = pairing.code, noNetwork = started == null) }
        }
        ticker = viewModelScope.launch {
            while (isActive) {
                delay(1_000)
                pairing.refreshIfExpired()
                flow.onPhoneConnected(pairing.hasPhone())
            }
        }
    }

    /**
     * "Enter with the remote": the address if it is not known yet, then the proxy page full screen,
     * then the Jellyfin sign-in on the TV. Past the proxy (signed in already, or no proxy at all)
     * only the Jellyfin sign-in is left, so it opens at once (device test of 0.2.0-alpha.1: the
     * button did nothing while adding a profile).
     */
    fun useRemote() {
        remoteChosen = true
        if (profileSignIn != null && state.value.profile is ProfileSignIn.State.WaitingForPhone) {
            mutableState.update { it.copy(enteringLogin = true) }
            return
        }
        flow.useRemote()
        if (flow.address == null) mutableState.update { it.copy(enteringAddress = true, addressError = false) }
    }

    /** User name and password typed with the remote. */
    fun signIn(user: String, password: String) {
        profileSignIn?.signIn(user, password)
    }

    /** Quick Connect from the TV's sign-in: the code shows there. */
    fun startQuickConnect() {
        profileSignIn?.startQuickConnect()
    }

    /** Back from the TV's Jellyfin sign-in: the code for the phone shows again. */
    fun closeLogin() {
        remoteChosen = false
        mutableState.update { it.copy(enteringLogin = false) }
    }

    /** The server this sign-in is at, for "Advanced"; null while no address was entered. */
    val serverAddress: String? get() = flow.address?.toString()

    fun enterAddress(text: String) {
        val accepted = flow.enterAddress(text)
        mutableState.update { it.copy(enteringAddress = !accepted, addressError = !accepted && it.flow.problem !is Problem.InvitationExpired) }
    }

    /** "I have an invitation": the link (or the address in it) typed with the remote; the phone page takes it too. */
    fun openInvitation() {
        mutableState.update { it.copy(enteringAddress = true, addressError = false, invitation = true) }
    }

    /** Back from the address entry or the full-screen page, and "Try again": start over. */
    fun restart() {
        flow.cancel()
        mutableBrowser.value?.destroy()
        mutableBrowser.value = null
        flow = newFlow()
        remoteChosen = false
        mutableState.update { it.copy(enteringAddress = false, addressError = false, enteringLogin = false, invitation = false) }
        flow.start()
    }

    private fun serverReady(address: ServerAddress, info: ServerInfo) {
        val previous = container.servers.servers.value.firstOrNull { it.address == address }
            ?: container.servers.servers.value.firstOrNull { it.id == info.id }
        val proxy = flow.state.value.proxyKind?.name ?: previous?.proxy
        // Saved (or updated) as the server in use; its profiles and proxy session are its own.
        container.servers.save(
            ServerConfig(address, previous?.customHeaders.orEmpty(), info.name, info.version, proxy, id = info.id, lastOnlineAt = System.currentTimeMillis()),
        )
        profileSignIn?.start(container.accounts(address), info.name)
    }

    override fun onCleared() {
        ticker?.cancel()
        flow.cancel()
        server?.stop()
        mutableBrowser.value?.destroy()
    }

    private companion object {
        const val TAG = "SignInScreen"
    }
}
