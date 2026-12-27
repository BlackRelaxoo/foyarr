package io.github.blackrelaxoo.foyarr.core.player

import android.media.AudioDeviceInfo
import androidx.media3.exoplayer.audio.AudioSink
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Test

/** The audio delay (W10) moves the clock the picture follows, whatever the sound's format. */
class AudioDelayTest {
    private var position = AudioSink.CURRENT_POSITION_NOT_SET
    private val inner = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AudioSink::class.java)) { _, method, _ ->
        when (method.name) {
            "getCurrentPositionUs" -> position
            "handleBuffer" -> true
            else -> null
        }
    } as AudioSink
    private val delay = AudioDelay()
    private val sink = AudioDelaySink(inner, delay)

    private fun sound(us: Long) = sink.handleBuffer(ByteBuffer.allocate(4), us, 1)

    @Test
    fun `later sound lets the picture run ahead, earlier sound holds it back, live`() {
        assertEquals(AudioSink.CURRENT_POSITION_NOT_SET, sink.getCurrentPositionUs(false))
        sound(1_000_000_000)
        position = 1_002_000_000
        assertEquals(1_002_000_000, sink.getCurrentPositionUs(false))
        delay.ms = 120
        assertEquals(1_002_120_000, sink.getCurrentPositionUs(false))
        delay.ms = -200
        assertEquals(1_001_800_000, sink.getCurrentPositionUs(false))
    }

    @Test
    fun `the clock never runs before the first sound, also after a seek`() {
        delay.ms = -300
        sound(1_000_000_000)
        position = 1_000_100_000
        assertEquals(1_000_000_000, sink.getCurrentPositionUs(false))
        position = 1_000_400_000
        assertEquals(1_000_100_000, sink.getCurrentPositionUs(false))
        sink.flush()
        sound(5_000_000_000)
        position = 5_000_000_000
        assertEquals(5_000_000_000, sink.getCurrentPositionUs(false))
    }

    @Test
    fun `limits and outputs - a soundbar goes before the TV's own speakers`() {
        assertEquals(500, AudioDelay.coerce(510))
        assertEquals(-500, AudioDelay.coerce(-900))
        assertEquals(AudioOutput.HDMI, AudioOutput.of(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_HDMI_ARC)))
        assertEquals(AudioOutput.BLUETOOTH, AudioOutput.of(listOf(AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)))
        assertEquals(AudioOutput.SPEAKER, AudioOutput.of(emptyList()))
    }
}
