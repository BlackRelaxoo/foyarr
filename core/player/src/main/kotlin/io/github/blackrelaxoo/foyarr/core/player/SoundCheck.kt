package io.github.blackrelaxoo.foyarr.core.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog

/** What happens to a test sound: it plays, it played to the end, or the device could not send it. */
enum class SoundCheckEvent { PLAYING, ENDED, FAILED }

/** Plays the sound check's test sounds (IDEAS W8); a fake in tests. */
interface SoundCheckPlayer {
    /** Plays the test sound at [uri] in the bitstream [format] (`ac3`, `eac3`, `dts`, `truehd`), passed through only. */
    fun play(format: String, uri: String, events: (SoundCheckEvent) -> Unit)

    fun stop()
}

/**
 * Sends a test sound to the receiver or soundbar as a bitstream and nothing else: the audio sink
 * takes only the format under test and no decoder is offered, so the TV can never decode it
 * itself and make it audible that way. Silence then really means the receiver cannot play it.
 */
@OptIn(UnstableApi::class)
class AndroidSoundCheck(private val context: Context) : SoundCheckPlayer {
    private var player: ExoPlayer? = null

    override fun play(format: String, uri: String, events: (SoundCheckEvent) -> Unit) {
        stop()
        val reported = AudioCapabilities.getCapabilities(context, androidx.media3.common.AudioAttributes.DEFAULT, null)
        val encodings = PASSTHROUGH.firstOrNull { it.first == format }?.second.orEmpty()
            .filter { it != C.ENCODING_E_AC3_JOC && it != C.ENCODING_DTS_HD }
            .filter(reported::supportsEncoding)
        if (encodings.isEmpty()) {
            AppLog.i(TAG, "Sound check: $format is not reported by the device")
            events(SoundCheckEvent.FAILED)
            return
        }
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                BitstreamFilterSink(DefaultAudioSink.Builder(context).build(), encodings.toSet())
        }.setMediaCodecSelector { mimeType, secure, tunneling ->
            // No audio decoder: a format the sink does not take as a bitstream is not played at all.
            if (MimeTypes.isAudio(mimeType)) emptyList() else MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling)
        }
        // Ended or failed is told once; a failure after the end (or the other way round) is dropped.
        var over = false
        fun once(event: SoundCheckEvent) {
            if (over) return
            if (event != SoundCheckEvent.PLAYING) over = true
            events(event)
        }
        player = ExoPlayer.Builder(context, renderers)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), false)
            .build()
            .apply {
                addListener(
                    object : Player.Listener {
                        override fun onTracksChanged(tracks: Tracks) {
                            if (!tracks.isEmpty && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO)) {
                                AppLog.i(TAG, "Sound check: $format cannot be passed through")
                                once(SoundCheckEvent.FAILED)
                            }
                        }

                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            if (isPlaying) once(SoundCheckEvent.PLAYING)
                        }

                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_ENDED) once(SoundCheckEvent.ENDED)
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            AppLog.w(TAG, "Sound check: $format failed: ${error.errorCodeName}")
                            once(SoundCheckEvent.FAILED)
                        }
                    },
                )
                setMediaItem(MediaItem.fromUri(Uri.parse(uri)))
                prepare()
                play()
            }
    }

    override fun stop() {
        player?.release()
        player = null
    }

    private companion object {
        const val TAG = "SoundCheck"
    }
}
