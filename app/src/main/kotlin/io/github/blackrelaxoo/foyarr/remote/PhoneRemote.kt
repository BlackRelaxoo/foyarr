package io.github.blackrelaxoo.foyarr.remote

import android.view.KeyEvent
import io.github.blackrelaxoo.foyarr.core.auth.pairing.AssetSource
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingHttpServer
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PairingSession
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneBridge
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhonePageEndpoint
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneScreen
import io.github.blackrelaxoo.foyarr.core.auth.pairing.RemoteKey
import io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.net.InetAddress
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

/** What plays right now, for the phone's remote; [seekTo] is called on the main thread. */
data class NowPlaying(val title: String, val playing: Boolean, val positionMs: Long, val durationMs: Long, val seekTo: (Long) -> Unit)

/** The remote's address and code, and whether a phone uses it. */
data class PhoneRemoteState(
    val open: Boolean = false,
    val lanAddress: String? = null,
    val code: String = "",
    val noNetwork: Boolean = false,
    val connected: Boolean = false,
) {
    val qrContent: String? get() = lanAddress?.let { "http://$it/#$code" }
}

/**
 * The phone as a remote control (IDEAS C1): the encrypted phone page of the sign-in with a D-pad,
 * playback keys, a seek bar and a text field. One phone at a time; a second one is refused. The
 * server runs from "Phone as remote" until someone disconnects or the app leaves the TV's screen.
 */
class PhoneRemote(
    private val scope: CoroutineScope,
    private val assets: AssetSource,
    private val tvName: String,
    private val findAddress: () -> InetAddress?,
    private val settings: () -> DeviceSettings,
    private val nowPlaying: StateFlow<NowPlaying?>,
) {
    /** Takes the keys as if they came from the TV's remote; the activity on screen, else null. */
    var keys: ((KeyEvent) -> Unit)? = null

    /** Back from the phone. Not a key: Android 16 no longer hands Back to apps as one. */
    var back: (() -> Unit)? = null

    /** Text from the phone for the field with the focus, or else a search. */
    var text: ((String) -> Unit)? = null

    private val mutableState = MutableStateFlow(PhoneRemoteState())
    val state: StateFlow<PhoneRemoteState> = mutableState.asStateFlow()
    private var pairing: PairingSession? = null
    private var server: PairingHttpServer? = null
    private var ticker: Job? = null

    /** Main thread. Opens the page for one phone. */
    fun open() {
        if (state.value.open) return
        val address = findAddress()
        if (address == null) {
            mutableState.value = PhoneRemoteState(noNetwork = true)
            return
        }
        val pairing = PairingSession(onCodeChanged = { code -> mutableState.update { it.copy(code = code) } }, phoneIdleMs = REMOTE_IDLE_MS)
        this.pairing = pairing
        mutableState.value = PhoneRemoteState(open = true, code = pairing.code)
        ticker = scope.launch {
            val started = withContext(Dispatchers.IO) {
                runCatching { PairingHttpServer(address, PhonePageEndpoint(pairing, bridge, assets, tvName)).also { it.start() } }
                    .onFailure { AppLog.e(TAG, "Phone page server did not start", it) }
                    .getOrNull()
            }
            if (started == null) {
                mutableState.value = PhoneRemoteState(noNetwork = true)
                return@launch
            }
            if (!isActive) return@launch started.stop()
            server = started
            mutableState.update { it.copy(lanAddress = "${address.hostAddress}:${started.port}") }
            try {
                while (isActive) {
                    if (!pairing.hasPhone()) pairing.refreshIfExpired()
                    val connected = pairing.hasPhone()
                    if (connected != state.value.connected) mutableState.update { it.copy(connected = connected) }
                    delay(TICK_MS)
                }
            } finally {
                started.stop()
            }
        }
    }

    /** Sends the phone away and closes the page: "Disconnect", or the app left the screen. */
    fun close() {
        if (state.value.connected) AppLog.i(TAG, "Phone remote closed")
        ticker?.cancel()
        ticker = null
        server?.stop()
        server = null
        pairing?.disconnectPhone()
        pairing = null
        mutableState.value = PhoneRemoteState()
    }

    private val bridge = object : PhoneBridge {
        override fun screen(): PhoneScreen = nowPlaying.value?.let { PhoneScreen.Remote(it.title, it.playing, it.positionMs, it.durationMs) } ?: PhoneScreen.Remote()

        override fun onAction(action: PhoneAction) {
            // Requests come on the server's threads; everything on screen belongs to the main one.
            when (action) {
                is PhoneAction.Key -> scope.launch { press(action.key) }
                is PhoneAction.Seek -> scope.launch { nowPlaying.value?.let { it.seekTo(action.positionMs.coerceIn(0, it.durationMs.coerceAtLeast(0))) } }
                is PhoneAction.TypeText -> scope.launch { text?.invoke(action.text) }
                PhoneAction.Bye -> scope.launch {
                    delay(BYE_REPLY_MS) // the phone still gets its answer
                    close()
                }
                else -> Unit
            }
        }

        override fun exportLog(): String = AppLog.export()
    }

    private fun press(key: RemoteKey) {
        val code = when (key) {
            RemoteKey.UP -> KeyEvent.KEYCODE_DPAD_UP
            RemoteKey.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
            RemoteKey.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
            RemoteKey.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
            RemoteKey.OK, RemoteKey.HOLD -> KeyEvent.KEYCODE_DPAD_CENTER
            RemoteKey.BACK -> KeyEvent.KEYCODE_BACK
            RemoteKey.MENU -> KeyEvent.KEYCODE_MENU
            RemoteKey.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            RemoteKey.REWIND -> KeyEvent.KEYCODE_MEDIA_REWIND
            RemoteKey.FORWARD -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
            // The key the player listens to, wherever the settings put it.
            RemoteKey.AUDIO -> settings().audioKey ?: DeviceSettings.KEYCODE_MEDIA_AUDIO_TRACK
            RemoteKey.SUBTITLES -> settings().subtitleKey ?: DeviceSettings.KEYCODE_CAPTIONS
        }
        if (key == RemoteKey.BACK) {
            back?.invoke()
            return
        }
        val send = keys ?: return
        val now = android.os.SystemClock.uptimeMillis()
        send(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        if (key == RemoteKey.HOLD) send(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 1))
        send(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
    }

    private companion object {
        const val TAG = "PhoneRemote"
        const val TICK_MS = 1_000L
        const val BYE_REPLY_MS = 300L

        /** A phone in a pocket during a long film keeps its place. */
        const val REMOTE_IDLE_MS = 6 * 60 * 60 * 1000L
    }
}
