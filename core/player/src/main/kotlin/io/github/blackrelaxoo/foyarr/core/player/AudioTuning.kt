package io.github.blackrelaxoo.foyarr.core.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * Night mode: a compressor on the decoded sound. Quiet passages (dialogue) get louder, loud ones
 * (explosions, music) get quieter, so nobody has to ride the volume at night. Works on 16-bit PCM
 * with any number of channels, on every Android version; with a bitstream to a receiver there is
 * nothing to work on, so night mode turns passthrough off ([DeviceCapabilities.tuned]).
 */
@OptIn(UnstableApi::class)
class NightModeAudioProcessor : BaseAudioProcessor() {
    private var envelope = 0f
    private var attack = 0f
    private var release = 0f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioFormat.NOT_SET
        attack = smoothing(ATTACK_MS, inputAudioFormat.sampleRate)
        release = smoothing(RELEASE_MS, inputAudioFormat.sampleRate)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val channels = inputAudioFormat.channelCount
        val bytes = inputBuffer.remaining()
        val output = replaceOutputBuffer(bytes).order(ByteOrder.nativeOrder())
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val frame = ShortArray(channels)
        repeat(bytes / (2 * channels)) {
            var peak = 0f
            for (c in 0 until channels) {
                frame[c] = input.getShort()
                peak = maxOf(peak, abs(frame[c].toFloat()) / FULL_SCALE)
            }
            envelope = if (peak > envelope) attack * envelope + (1 - attack) * peak else release * envelope + (1 - release) * peak
            val gain = gain(envelope)
            for (c in 0 until channels) {
                val sample = (frame[c] * gain).coerceIn(-LIMIT, LIMIT)
                output.putShort(sample.toInt().toShort())
            }
        }
        // A part frame (never seen in practice) passes unchanged.
        while (input.hasRemaining()) output.put(input.get())
        output.flip()
    }

    override fun onFlush() {
        envelope = 0f
    }

    override fun onReset() {
        envelope = 0f
    }

    companion object {
        private const val FULL_SCALE = 32768f
        private const val LIMIT = 32000f
        private const val ATTACK_MS = 5f
        private const val RELEASE_MS = 250f

        /** Above this level (about -24 dBFS) the sound is compressed 4:1. */
        const val THRESHOLD = 0.063f
        const val RATIO = 4f

        /** Make-up gain (about +9 dB), so dialogue below the threshold comes up. */
        const val MAKE_UP = 2.8f

        /** The gain for a level: [MAKE_UP] below the threshold, less and less above it. */
        fun gain(level: Float): Float {
            if (level <= THRESHOLD) return MAKE_UP
            val compressed = THRESHOLD * (level / THRESHOLD).pow(1 / RATIO)
            return MAKE_UP * compressed / level
        }

        private fun smoothing(ms: Float, sampleRate: Int) = exp(-1000f / (ms * sampleRate)).toFloat()
    }
}

/**
 * "Stereo" audio output: every channel layout mixed down to two channels (centre and surrounds at
 * -3 dB, LFE left out, scaled so loud scenes do not clip).
 */
@OptIn(UnstableApi::class)
object StereoDownmix {
    private const val SIDE = 0.707f

    /** Left and right weights of each input channel, in Android's channel order. */
    fun weights(channels: Int): List<Pair<Float, Float>> = when (channels) {
        1 -> listOf(SIDE to SIDE)
        2 -> listOf(1f to 0f, 0f to 1f)
        3 -> listOf(1f to 0f, 0f to 1f, SIDE to SIDE)
        4 -> listOf(1f to 0f, 0f to 1f, SIDE to 0f, 0f to SIDE)
        5 -> listOf(1f to 0f, 0f to 1f, SIDE to SIDE, SIDE to 0f, 0f to SIDE)
        6 -> listOf(1f to 0f, 0f to 1f, SIDE to SIDE, 0f to 0f, SIDE to 0f, 0f to SIDE)
        7 -> listOf(1f to 0f, 0f to 1f, SIDE to SIDE, 0f to 0f, SIDE to SIDE, SIDE to 0f, 0f to SIDE)
        else -> listOf(1f to 0f, 0f to 1f, SIDE to SIDE, 0f to 0f, SIDE to 0f, 0f to SIDE, SIDE to 0f, 0f to SIDE) +
            List((channels - 8).coerceAtLeast(0)) { 0f to 0f }
    }

    fun matrix(channels: Int): ChannelMixingMatrix {
        val weights = weights(channels)
        // Scaled so the loudest output channel sums to 1 at most.
        val scale = if (channels <= 2) 1f else 1f / maxOf(weights.sumOf { it.first.toDouble() }, weights.sumOf { it.second.toDouble() }).toFloat()
        val coefficients = FloatArray(channels * 2)
        weights.forEachIndexed { input, (left, right) ->
            coefficients[input * 2] = left * scale
            coefficients[input * 2 + 1] = right * scale
        }
        return ChannelMixingMatrix(channels, 2, coefficients)
    }

    fun processor(): ChannelMixingAudioProcessor = ChannelMixingAudioProcessor().apply {
        for (channels in 1..MAX_CHANNELS) putChannelMixingMatrix(matrix(channels))
    }

    const val MAX_CHANNELS = 8
}
