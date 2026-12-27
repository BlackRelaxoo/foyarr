package io.github.blackrelaxoo.foyarr.search

import android.content.Context
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingHttpServer
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingSession
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneBridge
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhonePageEndpoint
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneScreen
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.signin.LanAddress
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

/** The phone page's address and code while typing with the phone is on. */
data class PhoneTypingState(val lanAddress: String? = null, val code: String = "", val noNetwork: Boolean = false, val connected: Boolean = false) {
    val qrContent: String? get() = lanAddress?.let { "http://$it/#$code" }
}

/**
 * "Type with your phone" outside the sign-in: the same encrypted phone page, showing a single text
 * field whose text goes to [onText]. The server runs only while this is open.
 */
class PhoneTyping(
    private val context: Context,
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val reason: String,
    private val onText: (String) -> Unit,
    private val onSubmit: () -> Unit = {},
) {
    private val mutableState = MutableStateFlow(PhoneTypingState())
    val state: StateFlow<PhoneTypingState> = mutableState.asStateFlow()
    private val pairing = PairingSession(onCodeChanged = { code -> mutableState.update { it.copy(code = code) } })
    private var server: PairingHttpServer? = null
    private var ticker: Job? = null

    private val bridge = object : PhoneBridge {
        override fun screen(): PhoneScreen = PhoneScreen.RemoteKeyboard(reason)
        override fun onAction(action: PhoneAction) {
            when (action) {
                is PhoneAction.TypeText -> scope.launch { onText(action.text) }
                PhoneAction.Submit -> scope.launch { onSubmit() }
                else -> Unit
            }
        }
        override fun exportLog(): String = ""
    }

    fun start() {
        if (server != null || ticker?.isActive == true) return
        val lan = LanAddress.find(context)
        if (lan == null) {
            mutableState.update { it.copy(noNetwork = true, code = pairing.code) }
            return
        }
        val endpoint = PhonePageEndpoint(pairing, bridge, { name -> container.assets.read("phone/$name") }, tvName = container.deviceName)
        ticker = scope.launch {
            val started = withContext(Dispatchers.IO) {
                runCatching { PairingHttpServer(lan, endpoint).also { it.start() } }
                    .onFailure { AppLog.e(TAG, "Phone page server did not start", it) }
                    .getOrNull()
            }
            server = started
            mutableState.update { it.copy(lanAddress = started?.let { s -> "${lan.hostAddress}:${s.port}" }, code = pairing.code, noNetwork = started == null) }
            while (isActive && started != null) {
                delay(1_000)
                pairing.refreshIfExpired()
                val connected = pairing.hasPhone()
                if (connected != state.value.connected) mutableState.update { it.copy(connected = connected) }
            }
        }
    }

    fun stop() {
        ticker?.cancel()
        ticker = null
        server?.stop()
        server = null
        mutableState.value = PhoneTypingState()
    }

    private companion object {
        const val TAG = "PhoneTyping"
    }
}
