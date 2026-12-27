package io.github.blackrelaxoo.foyarr.core.player

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/**
 * Moves the sound against the picture (IDEAS W10): positive plays the sound later, negative
 * earlier. Changed while watching; read on the playback thread.
 */
class AudioDelay(@Volatile var ms: Int = 0) {
    companion object {
        const val LIMIT_MS = 500
        const val STEP_MS = 10

        fun coerce(ms: Int) = ms.coerceIn(-LIMIT_MS, LIMIT_MS)
    }
}

/**
 * Media3 has no way to delay sound that goes to a soundbar or receiver unchanged (its audio
 * processors only see decoded sound). So the picture moves instead: ExoPlayer shows each picture
 * when the sound's clock reaches it, and this sink reports that clock shifted by [delay]. That
 * works the same for every format, decoded or not.
 */
@OptIn(UnstableApi::class)
class AudioDelaySink(sink: AudioSink, private val delay: AudioDelay) : ForwardingAudioSink(sink) {
    /** The time of the first sound after a start or a seek; the clock never goes below it. */
    private var firstUs = AudioSink.CURRENT_POSITION_NOT_SET

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (firstUs == AudioSink.CURRENT_POSITION_NOT_SET) firstUs = presentationTimeUs
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val position = super.getCurrentPositionUs(sourceEnded)
        val shift = delay.ms * 1000L
        if (position == AudioSink.CURRENT_POSITION_NOT_SET || shift == 0L) return position
        return if (firstUs == AudioSink.CURRENT_POSITION_NOT_SET) position else (position + shift).coerceAtLeast(firstUs)
    }

    override fun flush() {
        firstUs = AudioSink.CURRENT_POSITION_NOT_SET
        super.flush()
    }

    override fun reset() {
        firstUs = AudioSink.CURRENT_POSITION_NOT_SET
        super.reset()
    }
}

/** What the sound comes out of, so each output keeps its own delay: a soundbar lags, the TV's speakers do not. */
enum class AudioOutput { BLUETOOTH, HDMI, OPTICAL, USB, HEADPHONES, SPEAKER;

    companion object {
        /** The output Android most likely plays on: a connected headphone or soundbar goes before the TV's speakers. */
        fun current(context: Context): AudioOutput {
            val devices = context.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
            return of(devices.map { it.type })
        }

        internal fun of(types: List<Int>): AudioOutput = types.mapNotNull(::kind).minOrNull() ?: SPEAKER

        @Suppress("InlinedApi") // plain numbers; older devices never report the newer ones
        private fun kind(type: Int): AudioOutput? = when (type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> BLUETOOTH
            AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> HDMI
            AudioDeviceInfo.TYPE_LINE_DIGITAL -> OPTICAL
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> USB
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG -> HEADPHONES
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> SPEAKER
            else -> null
        }
    }
}
