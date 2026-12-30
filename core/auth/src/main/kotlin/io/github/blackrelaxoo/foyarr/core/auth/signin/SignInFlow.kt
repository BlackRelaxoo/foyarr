package io.github.blackrelaxoo.foyarr.core.auth.signin

import io.github.blackrelaxoo.foyarr.core.auth.invite.InvitationLink
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneBridge
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneScreen
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.LoginBrowser
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.ProxyLogin
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.ProxySignIn
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.StepTwoHint
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.UnsupportedReason
import io.github.blackrelaxoo.foyarr.core.network.CustomHeader
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProbeResult
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallenge
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerInfo
import io.github.blackrelaxoo.foyarr.core.network.ServerProbe
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.network.UnreachableReason
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the TV's sign-in screen shows. */
data class SignInState(
    val phase: Phase = Phase.WAITING_FOR_PHONE,
    val phoneConnected: Boolean = false,
    val stepTwoHint: StepTwoHint = StepTwoHint.EMAIL_AND_CODE,
    /** The WebView is shown full screen ("Enter with the remote" or unreadable page). */
    val showBrowser: Boolean = false,
    val problem: Problem? = null,
    val server: ServerInfo? = null,
    /** The proxy the app signed in to in this flow, or null if none asked (for Diagnostics). */
    val proxyKind: ProxyLogin.Kind? = null,
) {
    enum class Phase { WAITING_FOR_PHONE, CHECKING_SERVER, PROXY_SIGN_IN, REMOTE_KEYBOARD, VERIFYING, SIGNED_IN, PROBLEM }
}

/** Why the sign-in cannot go on, worded by the UI. */
sealed interface Problem {
    data class Unreachable(val reason: UnreachableReason) : Problem
    data class OldServer(val version: String) : Problem
    data class NotJellyfin(val httpCode: Int) : Problem

    /** Something answered at the address of a Seerr, but it is not one. */
    data object NotSeerr : Problem
    data class Unsupported(val reason: UnsupportedReason) : Problem
    data object ProxyStillBlocking : Problem
    data object InvalidAddress : Problem

    /** An invitation whose last day was [lastDay]. */
    data class InvitationExpired(val lastDay: LocalDate) : Problem

    /** Short code for the phone page, which words it in the phone's language. */
    val code: String
        get() = when (this) {
            is Unreachable -> "unreachable_${reason.name.lowercase()}"
            is OldServer -> "old_server:$version"
            is NotJellyfin -> "not_jellyfin"
            NotSeerr -> "not_seerr"
            is Unsupported -> "unsupported_${reason.code}"
            ProxyStillBlocking -> "proxy_still_blocking"
            InvalidAddress -> "invalid_address"
            is InvitationExpired -> "invitation_expired:$lastDay"
        }
}

/**
 * One sign-in, from server address to a working proxy session. Runs while the sign-in screen is
 * open. Profiles (Jellyfin user sign-in) follow afterwards through [afterProxy].
 */
class SignInFlow(
    private val scope: CoroutineScope,
    private val session: MutableServerSession,
    private val cookieJar: HostBoundCookieJar,
    private val probe: ServerProbe,
    private val browserFactory: () -> LoginBrowser,
    /** Known server (sign in once more) or null (first setup: the phone asks for it). */
    knownAddress: ServerAddress? = null,
    private val customHeaders: (ServerAddress) -> List<CustomHeader> = { emptyList() },
    /** Called once the proxy (if any) lets the app through to Jellyfin. */
    private val onServerReady: (ServerAddress, ServerInfo) -> Unit = { _, _ -> },
    /** What the phone shows after the proxy step, for example the Jellyfin login (phase 2). */
    private val afterProxy: PhoneBridge? = null,
    private val today: () -> LocalDate = LocalDate::now,
    /** Only through the proxy in front of a Seerr at [knownAddress]; the phone cannot name another address then. */
    private val seerr: Boolean = false,
) : PhoneBridge {

    private val mutableState = MutableStateFlow(SignInState())
    val state: StateFlow<SignInState> = mutableState.asStateFlow()

    @Volatile var address: ServerAddress? = knownAddress
        private set
    @Volatile private var proxySignIn: ProxySignIn? = null
    @Volatile private var phoneScreen: PhoneScreen = if (knownAddress == null) PhoneScreen.ServerAddress() else PhoneScreen.Working()
    @Volatile private var proxyDone = false
    @Volatile private var remoteRequested = false
    private var job: Job? = null

    /** Starts checking a known server right away (the "sign in once more" case). */
    fun start() {
        address?.let(::check)
    }

    fun cancel() {
        job?.cancel()
    }

    fun onPhoneConnected(connected: Boolean) = mutableState.update { it.copy(phoneConnected = connected) }

    /**
     * "Enter with the remote": the sign-in page is shown full screen on the TV. Before the proxy
     * page is open (no address yet) this is remembered and applied as soon as it opens.
     */
    fun useRemote() {
        remoteRequested = true
        proxySignIn?.switchToRemote()
    }

    /**
     * The server address, typed on the phone or with the remote, or an invitation link (I1) that
     * carries it. False if it is neither, or the invitation expired.
     */
    fun enterAddress(value: String): Boolean {
        if (seerr) {
            address?.takeIf { state.value.phase == SignInState.Phase.PROBLEM }?.let(::check)
            return true
        }
        val invitation = InvitationLink.parse(value)
        if (invitation != null && invitation.expired(today())) {
            val problem = Problem.InvitationExpired(invitation.expires!!)
            phoneScreen = PhoneScreen.ServerAddress(error = problem.code, value = "")
            mutableState.update { it.copy(phase = SignInState.Phase.PROBLEM, problem = problem) }
            return false
        }
        if (invitation != null) AppLog.i(TAG, "Invitation accepted (proxy hint: ${invitation.proxy.code})")
        val parsed = invitation?.address ?: ServerAddress.parse(value)
        if (parsed == null) {
            phoneScreen = PhoneScreen.ServerAddress(error = Problem.InvalidAddress.code, value = value)
            mutableState.update { it.copy(phase = SignInState.Phase.PROBLEM, problem = Problem.InvalidAddress) }
            return false
        }
        if (state.value.phase in setOf(SignInState.Phase.WAITING_FOR_PHONE, SignInState.Phase.PROBLEM)) check(parsed)
        return true
    }

    // --- PhoneBridge -----------------------------------------------------------------------------

    override fun screen(): PhoneScreen = if (proxyDone && afterProxy != null) afterProxy.screen() else phoneScreen

    override fun onAction(action: PhoneAction) {
        mutableState.update { it.copy(phoneConnected = true) }
        if (proxyDone && afterProxy != null) return afterProxy.onAction(action)
        when (action) {
            is PhoneAction.ServerAddress -> enterAddress(action.value)
            else -> proxySignIn?.onPhoneAction(action)
        }
    }

    override fun exportLog(): String = AppLog.export()

    // --- Flow ------------------------------------------------------------------------------------

    private fun check(target: ServerAddress) {
        address = target
        AppLog.registerSecret(target.host)
        session.set(ServerSession(target, customHeaders = customHeaders(target)))
        phoneScreen = PhoneScreen.Working("checking_server")
        mutableState.update { it.copy(phase = SignInState.Phase.CHECKING_SERVER, problem = null) }
        job?.cancel()
        job = scope.launch {
            when (val result = probe.probe(target)) {
                is ProbeResult.Jellyfin -> ready(result.address, result.info)
                is ProbeResult.ProxySignInRequired -> signInToProxy(result.address, result.challenge)
                else -> problem(problemFor(result))
            }
        }
    }

    private suspend fun signInToProxy(target: ServerAddress, challenge: ProxyChallenge) {
        if (challenge is ProxyChallenge.OtherProxy && challenge.kind == ProxyChallenge.OtherProxy.Kind.BASIC_AUTH) {
            return problem(Problem.Unsupported(UnsupportedReason.BASIC_AUTH))
        }
        if (challenge is ProxyChallenge.NetBird) {
            refusal(challenge, headerSent = customHeaders(target).isNotEmpty())?.let { return problem(Problem.Unsupported(it)) }
        }
        val login = ProxyLogin.forChallenge(challenge)
        AppLog.i(TAG, "Proxy sign-in with ${login.kind}")
        // A TV without a working web view throws here, Android's own errors included.
        val browser = try {
            browserFactory()
        } catch (e: Throwable) {
            AppLog.e(TAG, "No sign-in browser", e)
            return problem(Problem.Unreachable(UnreachableReason.OTHER))
        }
        val signIn = ProxySignIn(target, login, browser, cookieJar, probe)
        proxySignIn = signIn
        if (remoteRequested) signIn.switchToRemote()
        mutableState.update { it.copy(phase = SignInState.Phase.PROXY_SIGN_IN, stepTwoHint = login.stepTwoHint(null), proxyKind = login.kind) }
        val watcher = scope.launch { signIn.state.collect { mirror(it, signIn) } }
        val final = try {
            signIn.run()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e(TAG, "The sign-in browser failed", e)
            null
        } finally {
            watcher.cancel()
        }
        proxySignIn = null
        when (final) {
            null -> problem(Problem.Unreachable(UnreachableReason.OTHER))
            is ProxySignIn.State.Finished -> when (val result = final.result) {
                is ProbeResult.Jellyfin -> ready(result.address, result.info)
                is ProbeResult.ProxySignInRequired -> problem(Problem.ProxyStillBlocking)
                else -> problem(problemFor(result))
            }
            is ProxySignIn.State.Unsupported -> problem(Problem.Unsupported(final.reason))
            else -> Unit
        }
    }

    /** What NetBird already said without a page to answer. */
    private fun refusal(challenge: ProxyChallenge.NetBird, headerSent: Boolean): UnsupportedReason? = when (challenge.kind) {
        ProxyChallenge.NetBird.Kind.REDIRECT -> null
        ProxyChallenge.NetBird.Kind.LOGIN_PAGE -> when {
            challenge.methods != setOf(ProxyChallenge.NetBird.Method.HEADER) -> null
            // NetBird looks for a header of another name.
            headerSent -> UnsupportedReason.NETBIRD_HEADER_WRONG
            else -> UnsupportedReason.NETBIRD_HEADER
        }
        ProxyChallenge.NetBird.Kind.HEADER_REJECTED -> if (headerSent) UnsupportedReason.NETBIRD_HEADER_WRONG else UnsupportedReason.NETBIRD_AUTHORIZATION
        ProxyChallenge.NetBird.Kind.TOO_MANY_ATTEMPTS -> UnsupportedReason.NETBIRD_TOO_MANY
        ProxyChallenge.NetBird.Kind.ACCESS_DENIED -> UnsupportedReason.NETBIRD_DENIED
        ProxyChallenge.NetBird.Kind.NOT_FOUND -> UnsupportedReason.NETBIRD_NOT_FOUND
        ProxyChallenge.NetBird.Kind.FORBIDDEN -> UnsupportedReason.NETBIRD_FORBIDDEN
    }

    private fun mirror(state: ProxySignIn.State, signIn: ProxySignIn) {
        phoneScreen = when (state) {
            ProxySignIn.State.Loading, ProxySignIn.State.Submitting -> PhoneScreen.Working("proxy")
            ProxySignIn.State.Verifying -> PhoneScreen.Working("verifying")
            is ProxySignIn.State.Asking -> PhoneScreen.Form(
                step = state.step,
                purpose = state.ask.purpose,
                title = state.ask.title,
                fields = state.ask.fields,
                buttons = state.ask.buttons,
                error = state.ask.error,
            )
            is ProxySignIn.State.RemoteKeyboard -> PhoneScreen.RemoteKeyboard(if (state.unreadable) "unreadable" else "remote")
            is ProxySignIn.State.Unsupported -> PhoneScreen.Unsupported(state.reason.code)
            is ProxySignIn.State.Finished -> PhoneScreen.Working("verifying")
        }
        mutableState.update {
            it.copy(
                phase = when (state) {
                    is ProxySignIn.State.RemoteKeyboard -> SignInState.Phase.REMOTE_KEYBOARD
                    ProxySignIn.State.Verifying, is ProxySignIn.State.Finished -> SignInState.Phase.VERIFYING
                    else -> SignInState.Phase.PROXY_SIGN_IN
                },
                showBrowser = state is ProxySignIn.State.RemoteKeyboard,
                stepTwoHint = signIn.stepTwoHint(),
            )
        }
    }

    private fun ready(target: ServerAddress, info: ServerInfo) {
        address = target
        session.set(ServerSession(target, customHeaders = customHeaders(target)))
        phoneScreen = PhoneScreen.Done()
        proxyDone = true
        mutableState.update { it.copy(phase = SignInState.Phase.SIGNED_IN, showBrowser = false, server = info, problem = null) }
        AppLog.i(TAG, "Server ready, ${if (seerr) "Seerr" else "Jellyfin"} ${info.version}")
        onServerReady(target, info)
    }

    private fun problem(problem: Problem) {
        AppLog.w(TAG, "Sign-in problem: ${problem.code}")
        phoneScreen = when (problem) {
            is Problem.Unsupported -> PhoneScreen.Unsupported(problem.reason.code)
            else -> PhoneScreen.ServerAddress(error = problem.code, value = address?.toString())
        }
        mutableState.update { it.copy(phase = SignInState.Phase.PROBLEM, problem = problem, showBrowser = false) }
    }

    private fun problemFor(result: ProbeResult): Problem = when (result) {
        is ProbeResult.Unreachable -> Problem.Unreachable(result.reason)
        is ProbeResult.UnsupportedVersion -> Problem.OldServer(result.version)
        is ProbeResult.NotJellyfin -> if (seerr) Problem.NotSeerr else Problem.NotJellyfin(result.httpCode)
        is ProbeResult.ProxySignInRequired -> Problem.ProxyStillBlocking
        is ProbeResult.Jellyfin -> error("not a problem")
    }

    private companion object {
        const val TAG = "SignIn"
    }
}
