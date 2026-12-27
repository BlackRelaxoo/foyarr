package io.github.blackrelaxoo.foyarr.core.player

import io.github.blackrelaxoo.foyarr.core.data.settings.TrackChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/** Everything the server said before the first picture: the stream, the extras and the choices made. */
data class ResolvedStream(
    val stream: PlaybackStream,
    val extras: PlaybackExtras,
    val options: PlayOptions,
    val onHomeNetwork: Boolean,
)

/**
 * Asks the server how to play a title: device profile, home or away (for the quality limit),
 * PlaybackInfo, and the series' remembered tracks, which may need a second PlaybackInfo. Used by
 * [PlaybackSession] and, ahead of time, by [NextPreload].
 */
class StreamResolver(
    private val api: PlaybackApi,
    private val capabilities: () -> DeviceCapabilities,
    private val bitrateLimits: () -> BitrateLimits,
    private val subtitleSupport: () -> SubtitleSupport,
    private val trackChoice: (seriesId: String) -> TrackChoice?,
) {
    suspend fun resolve(itemId: String, startMs: Long, options: PlayOptions): ResolvedStream = coroutineScope {
        // A Result, so a failure here can never cancel the caller's scope before it is awaited.
        val extras = async(Dispatchers.IO) { runCatching { api.extras(itemId) } }
        val profile = withContext(Dispatchers.Default) { subtitleSupport().let { DeviceProfiles.build(capabilities(), it.pgs, it.ass) } }
        val onHomeNetwork = withContext(Dispatchers.IO) { api.onHomeNetwork() }
        var chosen = options.copy(maxBitrate = options.maxBitrate ?: bitrateLimits().start(onHomeNetwork))
        var stream = withContext(Dispatchers.IO) { api.open(itemId, startMs, profile, chosen) }
        val loaded = extras.await().getOrThrow()
        val remembered = loaded.seriesId?.takeIf { options.audioIndex == null && options.subtitleIndex == null }?.let(trackChoice)
        if (remembered != null) {
            val audio = TrackChooser.audio(remembered, stream.audioTracks)?.takeIf { it != stream.audioIndex }
            val subtitle = TrackChooser.subtitle(remembered, stream.subtitleTracks)?.takeIf { it != (stream.subtitleIndex ?: TrackChooser.OFF) }
            if (audio != null || subtitle != null) {
                chosen = chosen.copy(audioIndex = audio ?: stream.audioIndex, subtitleIndex = subtitle ?: stream.subtitleIndex ?: TrackChooser.OFF)
                stream = withContext(Dispatchers.IO) { api.open(itemId, startMs, profile, chosen) }
            }
        }
        ResolvedStream(stream, loaded, chosen, onHomeNetwork)
    }
}
