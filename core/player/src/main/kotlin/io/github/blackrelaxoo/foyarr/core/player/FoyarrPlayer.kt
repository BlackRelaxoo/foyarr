package io.github.blackrelaxoo.foyarr.core.player

import android.content.Context
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import io.github.blackrelaxoo.foyarr.core.data.settings.AdvancedPlayback
import io.github.blackrelaxoo.foyarr.core.data.settings.BufferSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.text.TextOutput
import okhttp3.OkHttpClient

/** Moves subtitles in time: positive shows them later, negative earlier. Read on the playback thread. */
class SubtitleDelay {
    @Volatile var ms: Long = 0
}

/** Creates ExoPlayer on the app's single [OkHttpClient], so video gets the same cookies, headers and proxy checks. */
object FoyarrPlayer {
    const val SEEK_MS = 10_000L

    /** Prefix of the ids of subtitle files Foyarr adds; the rest is Jellyfin's stream index. */
    const val EXTERNAL_ID = "jf-"

    /**
     * [cache]: the start of the next episode, fetched ahead by [NextPreload]. The player only
     * reads from it; whatever is not there comes from the server as usual. [advanced]: the
     * "Advanced playback" settings for decoders, sound and buffer; automatic by default.
     */
    @OptIn(UnstableApi::class)
    fun create(
        context: Context,
        httpClient: OkHttpClient,
        subtitleDelay: SubtitleDelay = SubtitleDelay(),
        cache: NextCache? = null,
        advanced: AdvancedPlayback = AdvancedPlayback(),
        audioDelay: AudioDelay = AudioDelay(),
    ): ExoPlayer {
        val upstream = OkHttpDataSource.Factory(httpClient)
        val dataSource: DataSource.Factory = cache?.cache?.let {
            CacheDataSource.Factory()
                .setCache(it)
                .setUpstreamDataSourceFactory(upstream)
                .setCacheWriteDataSinkFactory(null)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } ?: upstream
        val renderers = TunedRenderersFactory(context, subtitleDelay, advanced, audioDelay)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector(codecSelector(advanced))
        return ExoPlayer.Builder(context, renderers)
            .setLoadControl(loadControl(advanced.buffer))
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(SEEK_MS)
            .setSeekForwardIncrementMs(SEEK_MS)
            .build()
    }

    /**
     * For music: loads through the same client, keeps the network awake while the TV's screen is
     * off, and starts songs the server converts with [resolve], which turns their address into
     * the real one at the moment they are needed.
     */
    @OptIn(UnstableApi::class)
    fun createForMusic(context: Context, httpClient: OkHttpClient, advanced: AdvancedPlayback, resolve: ResolvingDataSource.Resolver): ExoPlayer =
        ExoPlayer.Builder(context, TunedRenderersFactory(context, SubtitleDelay(), advanced, AudioDelay()).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(ResolvingDataSource.Factory(OkHttpDataSource.Factory(httpClient), resolve)))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

    /** The stream, plus the subtitle files the server delivers separately (they load through the same client). */
    @OptIn(UnstableApi::class)
    fun mediaItem(stream: PlaybackStream): MediaItem = MediaItem.Builder()
        .setUri(stream.url.toString())
        .setMediaId(stream.itemId)
        .apply { if (stream.hls) setMimeType(MimeTypes.APPLICATION_M3U8) else setCustomCacheKey(cacheKey(stream)) }
        .setSubtitleConfigurations(
            stream.subtitleTracks.mapNotNull { track ->
                val url = track.deliveryUrl ?: return@mapNotNull null
                val mime = subtitleMime(url.encodedPath.substringAfterLast('.', "")) ?: subtitleMime(track.codec.orEmpty()) ?: return@mapNotNull null
                MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(url.toString()))
                    .setId("$EXTERNAL_ID${track.index}")
                    .setMimeType(mime)
                    .setLanguage(track.language)
                    .setLabel(track.title)
                    .build()
            },
        )
        .build()

    /**
     * Which decoders, in which order: software first when asked (for chips that show errors), and
     * no Dolby Vision decoder when Dolby Vision is switched off, so profile 8 files play their
     * HDR10 base layer on the HEVC decoder.
     */
    @OptIn(UnstableApi::class)
    fun codecSelector(advanced: AdvancedPlayback) = MediaCodecSelector { mimeType, secure, tunneling ->
        val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling)
        when {
            mimeType == MimeTypes.VIDEO_DOLBY_VISION && HdrFormat.DOLBY_VISION.name in advanced.hdrOff -> emptyList()
            advanced.softwareDecoders -> all.sortedBy { it.hardwareAccelerated }
            else -> all
        }
    }

    /**
     * How far ahead to load. Automatic is Media3's default (50 s, sized by the stream). The buffer
     * lies in the app's own memory, [memory] bytes in all, so it never gets more than [bufferLimit].
     */
    @OptIn(UnstableApi::class)
    fun loadControl(size: BufferSize, memory: Long = Runtime.getRuntime().maxMemory()): DefaultLoadControl {
        val limit = bufferLimit(memory)
        return when (size) {
            BufferSize.AUTO -> if (limit < DefaultLoadControl.DEFAULT_MUXED_BUFFER_SIZE) buffer(DefaultLoadControl.DEFAULT_MIN_BUFFER_MS, DefaultLoadControl.DEFAULT_MAX_BUFFER_MS, limit) else DefaultLoadControl()
            BufferSize.LARGE -> buffer(minMs = 50_000, maxMs = 120_000, bytes = minOf(100 * MB, limit))
            BufferSize.VERY_LARGE -> buffer(minMs = 120_000, maxMs = 300_000, bytes = minOf(250 * MB, limit))
        }
    }

    /** What is left for the film after the pictures (a quarter) and the app itself; at least enough to play. */
    fun bufferLimit(memory: Long): Int = (memory / 4 * 3 - 64L * MB).coerceIn(24L * MB, 1024L * MB).toInt()

    @OptIn(UnstableApi::class)
    private fun buffer(minMs: Int, maxMs: Int, bytes: Int) = DefaultLoadControl.Builder()
        .setBufferDurationsMs(minMs, maxMs, DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS, DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS)
        .setTargetBufferBytes(bytes)
        .setPrioritizeTimeOverSizeThresholds(false)
        .build()

    private const val MB = 1024 * 1024

    /** Names a stream in the cache without its URL, which holds the server's address. */
    fun cacheKey(stream: PlaybackStream) = "foyarr:${stream.itemId}:${stream.mediaSourceId}:${stream.playSessionId}"

    fun subtitleMime(codec: String): String? = when (codec.lowercase()) {
        "srt", "subrip" -> MimeTypes.APPLICATION_SUBRIP
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        "vtt", "webvtt" -> MimeTypes.TEXT_VTT
        "ttml" -> MimeTypes.APPLICATION_TTML
        else -> null
    }
}

/**
 * Wraps every text renderer so it renders at the position shifted by [delay], and builds the
 * sound output for "Advanced playback": formats switched off are decoded instead of passed
 * through, stereo mixes down, night mode compresses. The audio delay (W10) sits around all of it.
 */
@OptIn(UnstableApi::class)
private class TunedRenderersFactory(
    context: Context,
    private val delay: SubtitleDelay,
    private val advanced: AdvancedPlayback,
    private val audioDelay: AudioDelay,
) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink? =
        tunedSink(context, enableFloatOutput, enableAudioTrackPlaybackParams)?.let { AudioDelaySink(it, audioDelay) }

    private fun tunedSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink? {
        if (advanced.automatic) return super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams)
        val decodeOnly = advanced.stereo || advanced.nightMode
        val processors = listOfNotNull(
            NightModeAudioProcessor().takeIf { advanced.nightMode },
            StereoDownmix.processor().takeIf { advanced.stereo },
        )
        val sink = if (processors.isEmpty()) {
            super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams) ?: return null
        } else {
            DefaultAudioSink.Builder(context)
                // 16-bit, so night mode and the downmix can work on the samples.
                .setEnableFloatOutput(false)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(processors.toTypedArray())
                .build()
        }
        return BitstreamFilterSink(sink, bitstreamAllowed(advanced))
    }

    override fun buildTextRenderers(context: Context, output: TextOutput, outputLooper: Looper, extensionRendererMode: Int, out: ArrayList<Renderer>) {
        val built = ArrayList<Renderer>()
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, built)
        built.forEach { out += DelayedRenderer(it, delay) }
    }
}

/**
 * The bitstream encodings that may go to the receiver with these settings: none for stereo and
 * night mode, otherwise every one not decoded on the TV ("TV decodes") or converted by the server.
 */
@OptIn(UnstableApi::class)
internal fun bitstreamAllowed(advanced: AdvancedPlayback): Set<Int> =
    if (advanced.stereo || advanced.nightMode) {
        emptySet()
    } else {
        BitstreamFilterSink.encodings(PASSTHROUGH.map { it.first } - advanced.passthroughOff - advanced.serverConverts)
    }

/** Jellyfin's bitstream format names and the Android encodings each stands for. */
internal val PASSTHROUGH = listOf(
    "ac3" to listOf(C.ENCODING_AC3),
    "eac3" to listOf(C.ENCODING_E_AC3, C.ENCODING_E_AC3_JOC),
    "dts" to listOf(C.ENCODING_DTS, C.ENCODING_DTS_HD),
    "truehd" to listOf(C.ENCODING_DOLBY_TRUEHD),
)

@OptIn(UnstableApi::class)
private class DelayedRenderer(renderer: Renderer, private val delay: SubtitleDelay) : ForwardingRenderer(renderer) {
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) = super.render(positionUs - delay.ms * 1000, elapsedRealtimeUs)
}
