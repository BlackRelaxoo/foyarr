package io.github.blackrelaxoo.foyarr.core.data.profiles

import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneBridge
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneScreen
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.AccountResult
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinAccounts
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.SignedInUser
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Adds a profile through the phone page, or with the remote on the TV, once the proxy lets the
 * app through: Jellyfin user name and password, or Quick Connect. The password goes straight to Jellyfin and is never stored; only
 * the token is kept, in [profiles].
 *
 * Used as the `afterProxy` bridge of the sign-in flow. Call [start] when the server is reachable.
 */
class ProfileSignIn(
    private val scope: CoroutineScope,
    private val profiles: ProfileRepository,
    private val quickConnectPollMs: Long = 2_000,
    private val quickConnectTimeoutMs: Long = 10 * 60_000,
) : PhoneBridge {

    sealed interface State {
        /** Waiting for the server (proxy sign-in still running). */
        data object NotStarted : State

        /**
         * The Jellyfin sign-in waits for the phone or the remote. [error] is the last problem
         * (`jellyfin_login`, `quick_connect`, `quick_connect_expired`, `unreachable_other`).
         */
        data class WaitingForPhone(val error: String? = null, val quickConnect: Boolean = false) : State
        data object SigningIn : State
        data class QuickConnect(val code: String) : State
        data class Done(val profile: Profile) : State

        /** The proxy session ended while signing in: the screen has to start over. */
        data object ProxyExpired : State
    }

    private val mutableState = MutableStateFlow<State>(State.NotStarted)
    val state: StateFlow<State> = mutableState.asStateFlow()

    @Volatile private var accounts: JellyfinAccounts? = null
    @Volatile private var serverName: String? = null
    @Volatile private var quickConnectAvailable = false
    @Volatile private var screen: PhoneScreen = PhoneScreen.Working("checking_server")
    private var job: Job? = null

    fun start(accounts: JellyfinAccounts, serverName: String?) {
        this.accounts = accounts
        this.serverName = serverName
        job?.cancel()
        job = scope.launch {
            quickConnectAvailable = accounts.quickConnectEnabled()
            showLogin(null)
        }
    }

    override fun screen(): PhoneScreen = screen

    /** User name and password typed with the remote: the same as from the phone. */
    fun signIn(user: String, password: String) = onAction(PhoneAction.JellyfinLogin(user, password))

    /** Quick Connect chosen with the remote: the code shows on the TV and on the phone. */
    fun startQuickConnect() = onAction(PhoneAction.StartQuickConnect)

    override fun exportLog(): String = AppLog.export()

    @Synchronized
    override fun onAction(action: PhoneAction) {
        val accounts = accounts ?: return
        if (state.value is State.Done || state.value is State.SigningIn) return
        when (action) {
            is PhoneAction.JellyfinLogin -> {
                if (action.user.isBlank()) return showLogin("jellyfin_login")
                setWorking()
                job?.cancel()
                job = scope.launch { finish(accounts.signIn(action.user.trim(), action.password)) }
            }
            PhoneAction.StartQuickConnect -> {
                setWorking()
                job?.cancel()
                job = scope.launch { quickConnect(accounts) }
            }
            else -> Unit
        }
    }

    private suspend fun quickConnect(accounts: JellyfinAccounts) {
        val start = when (val result = accounts.startQuickConnect()) {
            is AccountResult.Success -> result.value
            else -> return fail(result, "quick_connect")
        }
        // The TV shows the code before the phone does, so both always agree.
        mutableState.value = State.QuickConnect(start.code)
        screen = PhoneScreen.QuickConnect(start.code)
        val waited = System.nanoTime()
        while ((System.nanoTime() - waited) / 1_000_000 < quickConnectTimeoutMs) {
            delay(quickConnectPollMs)
            when (val approved = accounts.quickConnectApproved(start.secret)) {
                is AccountResult.Success -> if (approved.value) {
                    setWorking()
                    return finish(accounts.finishQuickConnect(start.secret))
                }
                else -> return fail(approved, "quick_connect")
            }
        }
        showLogin("quick_connect_expired")
    }

    private fun finish(result: AccountResult<SignedInUser>) {
        if (result !is AccountResult.Success) return fail(result, "jellyfin_login")
        val user = result.value
        val profile = profiles.save(Profile(id = user.id, serverId = user.serverId, name = user.name, imageTag = user.imageTag), user.token)
        profiles.markUsed(profile.id)
        AppLog.i(TAG, "Profile added")
        screen = PhoneScreen.Done()
        mutableState.value = State.Done(profile)
    }

    private fun fail(result: AccountResult<*>, wrongCode: String) {
        when (result) {
            AccountResult.WrongCredentials -> showLogin(wrongCode)
            AccountResult.ProxyExpired -> {
                screen = PhoneScreen.Error("proxy_expired")
                mutableState.value = State.ProxyExpired
            }
            else -> showLogin("unreachable_other")
        }
    }

    private fun setWorking() {
        screen = PhoneScreen.Working("verifying")
        mutableState.value = State.SigningIn
    }

    private fun showLogin(error: String?) {
        screen = PhoneScreen.JellyfinLogin(serverName = serverName, error = error, quickConnect = quickConnectAvailable)
        mutableState.value = State.WaitingForPhone(error, quickConnectAvailable)
    }

    private companion object {
        const val TAG = "ProfileSignIn"
    }
}
