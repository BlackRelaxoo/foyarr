package io.github.blackrelaxoo.foyarr.home

import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrMotion
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.player.Delivery
import io.github.blackrelaxoo.foyarr.core.player.DeviceProfiles
import io.github.blackrelaxoo.foyarr.core.player.FoyarrPlayer
import io.github.blackrelaxoo.foyarr.core.player.PlayOptions
import io.github.blackrelaxoo.foyarr.core.player.PlaybackStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** How long the focus rests on a title before its trailer starts (IDEAS N5). */
const val TRAILER_REST_MS = 2_000L

/** The silent trailer for the curated pages, or null: switched off, or a TV too weak for it. */
@Composable
fun silentTrailer(container: AppContainer, profile: Profile): (@Composable (MediaItem) -> Unit)? {
    val device by container.settings.device.collectAsStateWithLifecycle()
    if (!device.silentTrailers || container.weak(device)) return null
    val trailers = remember(profile.id) { SilentTrailers(container, profile) }
    val context = LocalContext.current
    return { item -> SilentTrailer(item, trailers::find) { FoyarrPlayer.create(context, container.httpClient) } }
}

/** Finds trailers that cost the server no work: files on the server this TV plays as they are. */
class SilentTrailers(private val container: AppContainer, private val profile: Profile) {
    suspend fun find(item: MediaItem): PlaybackStream? = withContext(Dispatchers.IO) {
        if (item.outside != null) return@withContext null
        val title = if (item.kind == ItemKind.EPISODE) item.seriesId ?: return@withContext null else item.id
        try {
            val trailer = container.library(profile)?.localTrailer(title) ?: return@withContext null
            val api = container.playback(profile) ?: return@withContext null
            val limit = container.bitrateLimits().start(api.onHomeNetwork())
            api.open(trailer.id, 0, DeviceProfiles.build(container.capabilities), PlayOptions(maxBitrate = limit))
                .takeIf { it.info.delivery == Delivery.DIRECT_PLAY }
        } catch (e: CancellationException) {
            throw e
        } catch (_: ProxyExpiredException) {
            null // The app asks to sign in once more.
        } catch (e: Exception) {
            AppLog.w("Trailer", "No silent trailer: ${e::class.simpleName}")
            null
        }
    }
}

/**
 * Plays the trailer of [item] once, without sound, over the background picture. The picture stays
 * until the first frame is there and comes back at the end. Leaving the title or the app stops it.
 */
@OptIn(UnstableApi::class)
@Composable
fun SilentTrailer(item: MediaItem, find: suspend (MediaItem) -> PlaybackStream?, createPlayer: () -> ExoPlayer) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val playing = remember { MutableStateFlow(false) }
    var surface by remember { mutableStateOf<TextureView?>(null) }
    var stream by remember { mutableStateOf<PlaybackStream?>(null) }
    var over by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(TRAILER_REST_MS)
        stream = find(item)
    }
    val shown by playing.collectAsState()
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(FoyarrMotion.BACKGROUND_CROSSFADE_MS), label = "trailer")
    val found = stream ?: return
    if (over && alpha == 0f) return
    Box(Modifier.fillMaxSize().clipToBounds().graphicsLayer { this.alpha = alpha }.testTag("silent-trailer")) {
        AndroidView({ TextureView(it).also { view -> surface = view } }, Modifier.fillMaxSize())
    }
    val view = surface ?: return
    LaunchedEffect(found, view) {
        // Started again only while the app is on screen; a trailer is not resumed.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (over) return@repeatOnLifecycle
            val player = createPlayer()
            try {
                // No sound at all, and no audio focus: music that is playing goes on.
                player.setAudioAttributes(AudioAttributes.DEFAULT, false)
                player.volume = 0f
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
                player.addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() { playing.value = true }
                    override fun onVideoSizeChanged(size: VideoSize) = view.fill(size)
                    override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) over = true }
                    override fun onPlayerError(error: PlaybackException) { over = true }
                })
                player.setVideoTextureView(view)
                player.setMediaItem(FoyarrPlayer.mediaItem(found))
                player.prepare()
                player.play()
                snapshotFlow { over }.first { it }
            } finally {
                playing.value = false
                over = true
                player.release()
            }
        }
    }
}

/** Fills the view and cuts off what is too much, like the background picture. */
private fun TextureView.fill(size: VideoSize) {
    if (size.width == 0 || size.height == 0 || width == 0 || height == 0) return
    val video = size.width * size.pixelWidthHeightRatio / size.height
    val own = width.toFloat() / height
    setTransform(
        android.graphics.Matrix().apply {
            if (video > own) setScale(video / own, 1f, width / 2f, height / 2f) else setScale(1f, own / video, width / 2f, 0f)
        },
    )
}
