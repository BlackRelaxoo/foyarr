package io.github.blackrelaxoo.foyarr.home

import io.github.blackrelaxoo.foyarr.core.data.settings.SettingsRepository
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Measures the two speed targets of the brief on this device: the home screen within 1.5 s after
 * choosing a profile, and at most 5 % slow frames while a direction key is held. The last values
 * are shown in Diagnostics. A device that misses a target three times in a row gets "Reduce
 * motion" and smaller pictures without being asked (IDEAS W22); the app says so once, with a way back.
 */
class SpeedMeter(
    private val settings: SettingsRepository,
    private val clock: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    /**
     * Where the values are stored: off the main thread, because storing goes through the Keystore,
     * which is slow on TV boxes, and the frame count arrives just as a held key is let go.
     */
    private val store: (Runnable) -> Unit = { java.util.concurrent.ForkJoinPool.commonPool().execute(it) },
) {
    @Volatile private var chosenAt: Long? = null
    private val mutableSwitched = MutableStateFlow(false)

    /** Just switched on by itself; the home screen says so until [answered]. */
    val switchedToLowPower: StateFlow<Boolean> = mutableSwitched.asStateFlow()

    /** "Reduce motion" as it was before, for the way back. */
    @Volatile private var before = false

    fun profileChosen() {
        chosenAt = clock()
    }

    fun homeShown() {
        val start = chosenAt ?: return
        chosenAt = null
        val ms = clock() - start
        AppLog.i(TAG, "Home screen after ${ms} ms")
        record(missed = ms > HOME_TARGET_MS) { it.copy(homeMs = ms) }
    }

    /** [all] frames while a direction key was held, [slow] of them took more than 1.5 frame times. */
    fun frames(all: Int, slow: Int) {
        if (all < MIN_FRAMES) return
        val percent = slow * 100f / all
        record(missed = percent > SLOW_FRAMES_TARGET) { it.copy(slowFramesPercent = percent) }
    }

    /** The note was read: [keep] it, or go back to how it was. Either way it never switches by itself again. */
    fun answered(keep: Boolean) {
        mutableSwitched.value = false
        if (!keep) settings.updateDevice { it.copy(reduceMotion = before, smallImages = false) }
    }

    private fun record(missed: Boolean, change: (io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings) -> io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings) = store(Runnable {
        settings.updateDevice { change(it).copy(misses = if (missed) it.misses + 1 else 0) }
        val device = settings.device.value
        if (device.misses < MISSES_BEFORE_SWITCHING || device.reduceMotionSuggested || device.smallImages) return@Runnable
        before = device.reduceMotion
        settings.updateDevice { it.copy(reduceMotion = true, smallImages = true, reduceMotionSuggested = true, misses = 0) }
        AppLog.i(TAG, "Low-power mode switched on by itself")
        mutableSwitched.value = true
    })

    companion object {
        const val HOME_TARGET_MS = 1_500L
        const val SLOW_FRAMES_TARGET = 5f
        private const val MIN_FRAMES = 30
        private const val MISSES_BEFORE_SWITCHING = 3
        private const val TAG = "Speed"
    }
}
