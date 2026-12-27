package io.github.blackrelaxoo.foyarr.music

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.FoyarrApplication
import io.github.blackrelaxoo.foyarr.MainActivity
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.player.music.MusicStreams
import io.github.blackrelaxoo.foyarr.core.player.music.MusicPlayer
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the music alive when the app leaves the screen and gives the TV its media session: the
 * remote's play and pause keys, the "Now playing" card of the TV's home screen, voice commands.
 * The player itself belongs to the app ([AppContainer.music]); this only holds the session on it.
 *
 * How long it plays: Android keeps a foreground service of the kind "media playback" as long as it
 * plays. Paused, the service leaves the foreground after some minutes and the system may end it.
 */
@OptIn(UnstableApi::class)
class MusicService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        running = this
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        session?.let { return it }
        val container = (application as? FoyarrApplication)?.container ?: return null
        val player = container.music.player ?: return null
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return MediaSession.Builder(this, player)
            .setId("music")
            .setSessionActivity(open)
            .setBitmapLoader(CacheBitmapLoader(Covers(this, container)))
            .build()
            .also { session = it }
    }

    override fun onDestroy() {
        running = null
        session?.release()
        session = null
        super.onDestroy()
    }

    companion object {
        private var controller: ListenableFuture<MediaController>? = null
        private var running: MusicService? = null

        /** Starts the session with the first song and ends it with the queue; once per app, on the main thread. */
        suspend fun follow(context: Context, music: MusicPlayer) {
            // Tests run without the application class; their music has no session.
            if (context.applicationContext !is FoyarrApplication) return
            music.state.map { music.player.takeIf { _ -> it.active } }.distinctUntilChanged { old, new -> old === new }.collect { player ->
                if (player == null) {
                    controller?.let(MediaController::releaseFuture)
                    controller = null
                    running?.end()
                } else {
                    // Another profile's music: a new player under the same session.
                    running?.session?.player = player
                    // Connecting is what starts the service; it stays while it plays.
                    if (controller == null) controller = MediaController.Builder(context, SessionToken(context, ComponentName(context, MusicService::class.java))).buildAsync()
                }
            }
        }
    }

    private fun end() {
        session?.release()
        session = null
        stopSelf()
    }
}

/** The covers of the media session, through the app's one HTTP client like every other picture. */
@OptIn(UnstableApi::class)
private class Covers(private val context: Context, private val container: AppContainer) : BitmapLoader {
    private val scope: CoroutineScope get() = container.backgroundScope

    override fun supportsMimeType(mimeType: String): Boolean = mimeType.startsWith("image/")

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = SettableFuture.create<Bitmap>().apply {
        val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size)
        if (bitmap == null) setException(IOException("not a picture")) else set(bitmap)
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        val url = MusicStreams.artwork(uri)?.let { container.images()?.url(it, SIZE, SIZE) }
        if (url == null) {
            future.setException(IOException("no cover"))
            return future
        }
        scope.launch {
            val result = container.imageLoader.execute(ImageRequest.Builder(context).data(url).allowHardware(false).build())
            if (result is SuccessResult) {
                future.set(result.image.toBitmap())
            } else {
                AppLog.i("Music", "No cover for the media session")
                future.setException(IOException("cover not loaded"))
            }
        }
        return future
    }

    private companion object {
        const val SIZE = 480
    }
}
