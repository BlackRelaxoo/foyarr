package io.github.blackrelaxoo.foyarr.core.auth.proxylogin

import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.ProbeResult
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerProbe
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Performs a proxy sign-in in [browser] page by page:
 * 1. load the server; the proxy redirects to its sign-in page,
 * 2. let [login] decide what to ask; the phone answers; fill and submit,
 * 3. when the browser is back on the server host, copy its cookies into the app's cookie jar and
 *    confirm with a real `/System/Info/Public` request through OkHttp. Only then is it done.
 */
class ProxySignIn(
    private val address: ServerAddress,
    private val login: ProxyLogin,
    private val browser: LoginBrowser,
    private val cookieJar: HostBoundCookieJar,
    private val probe: ServerProbe,
    private val pageTimeoutMs: Long = 20_000,
) {
    sealed interface State {
        data object Loading : State
        data class Asking(val step: Int, val ask: LoginStep.Ask, val hint: StepTwoHint) : State
        data object Submitting : State
        data class RemoteKeyboard(val unreadable: Boolean) : State
        data class Unsupported(val reason: UnsupportedReason) : State
        data object Verifying : State
        data class Finished(val result: ProbeResult) : State
    }

    private val mutableState = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = mutableState.asStateFlow()
    private val answers = Channel<PhoneAction>(Channel.UNLIMITED)
    @Volatile private var remote = false
    private var lastPage: PageSnapshot? = null

    /** Answers from the phone: form values, or keyboard input in remote mode. */
    fun onPhoneAction(action: PhoneAction) {
        answers.trySend(action)
    }

    /** "Enter with the remote": the TV shows the page and the person types on the TV. */
    fun switchToRemote() {
        remote = true
        mutableState.value = State.RemoteKeyboard(unreadable = false)
    }

    fun stepTwoHint(): StepTwoHint = login.stepTwoHint(lastPage)

    /** Runs until signed in, unsupported, or cancelled. Returns the final state. */
    suspend fun run(): State {
        mutableState.value = if (remote) State.RemoteKeyboard(unreadable = false) else State.Loading
        browser.load(address.resolve(ServerProbe.INFO_PATH))
        var previous: PageSnapshot? = null
        var step = 0
        while (true) {
            if (remote) {
                remoteLoop()
            } else {
                val page = browser.awaitPage(previous, pageTimeoutMs)
                lastPage = page
                if (onServerHost()) {
                    verify()?.let { return it }
                    previous = page
                    continue
                }
                if (page == null) {
                    remote = true
                    mutableState.value = State.RemoteKeyboard(unreadable = true)
                    continue
                }
                when (val next = login.interpret(page)) {
                    is LoginStep.Auto -> {
                        AppLog.i(TAG, "Choosing a sign-in method automatically")
                        browser.apply(next.plan)
                    }
                    is LoginStep.Ask -> {
                        step++
                        mutableState.value = State.Asking(step, next, login.stepTwoHint(page))
                        if (!answer(page)) continue
                        mutableState.value = State.Submitting
                    }
                    is LoginStep.Unsupported -> {
                        AppLog.w(TAG, "Unsupported sign-in method: ${next.reason.code}")
                        mutableState.value = State.Unsupported(next.reason)
                        return state.value
                    }
                    LoginStep.Unreadable -> {
                        AppLog.w(TAG, "Sign-in page could not be read, switching to remote keyboard")
                        remote = true
                        mutableState.value = State.RemoteKeyboard(unreadable = true)
                    }
                }
                previous = page
            }
        }
    }

    /** Waits for the phone's form answer and applies it. False if remote mode was chosen meanwhile. */
    private suspend fun answer(page: PageSnapshot): Boolean {
        while (true) {
            val action = withTimeoutOrNull(POLL_MS) { answers.receive() }
            if (remote) {
                action?.let { keyboard(it) }
                return false
            }
            when (action) {
                is PhoneAction.SubmitForm -> {
                    val plan = login.plan(page, action)
                    if (plan == null) {
                        AppLog.w(TAG, "Answer did not match the page")
                        return true
                    }
                    browser.apply(plan)
                    return true
                }
                null -> Unit
                else -> Unit // other actions are not meant for this step
            }
        }
    }

    private suspend fun remoteLoop() {
        while (remote) {
            if (onServerHost()) {
                remote = false
                mutableState.value = State.Loading
                return
            }
            withTimeoutOrNull(POLL_MS) { answers.receive() }?.let { keyboard(it) }
        }
    }

    private suspend fun keyboard(action: PhoneAction) {
        when (action) {
            is PhoneAction.TypeText -> browser.typeText(action.text)
            PhoneAction.NextField -> browser.nextField()
            PhoneAction.Submit -> browser.submit()
            else -> Unit
        }
    }

    private fun onServerHost(): Boolean {
        val url = browser.currentUrl() ?: return false
        return url.host.equals(address.host, ignoreCase = true) && !url.encodedPath.startsWith("/cdn-cgi/")
    }

    /** Copies the browser's cookies and checks the server through OkHttp. */
    private suspend fun verify(): State? {
        mutableState.value = State.Verifying
        cookieJar.importFromWebView(address.baseUrl, browser.cookieHeader(address.baseUrl))
        repeat(VERIFY_ATTEMPTS) { attempt ->
            when (val result = probe.probe(address)) {
                is ProbeResult.ProxySignInRequired -> if (attempt < VERIFY_ATTEMPTS - 1) delay(VERIFY_RETRY_MS) else {
                    AppLog.w(TAG, "Back on the server, but the proxy still asks for a sign-in")
                    mutableState.value = State.Finished(result)
                    return state.value
                }
                else -> {
                    AppLog.i(TAG, "Proxy sign-in finished: ${result::class.simpleName}")
                    mutableState.value = State.Finished(result)
                    return state.value
                }
            }
        }
        return null
    }

    private companion object {
        const val TAG = "ProxySignIn"
        const val POLL_MS = 500L
        const val VERIFY_ATTEMPTS = 3
        const val VERIFY_RETRY_MS = 700L
    }
}
