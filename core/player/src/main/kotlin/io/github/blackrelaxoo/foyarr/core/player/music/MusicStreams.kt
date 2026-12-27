package io.github.blackrelaxoo.foyarr.core.player.music

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.music.Song
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.player.Delivery
import io.github.blackrelaxoo.foyarr.core.player.DeviceCapabilities
import io.github.blackrelaxoo.foyarr.core.player.DeviceProfiles
import io.github.blackrelaxoo.foyarr.core.player.PlayOptions
import io.github.blackrelaxoo.foyarr.core.player.PlaybackApi
import io.github.blackrelaxoo.foyarr.core.player.PlaybackStream
import io.github.blackrelaxoo.foyarr.core.player.StreamInfo
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

/**
 * Where songs come from. A file this TV reads itself is played as it is, so a whole album can be
 * queued at once and runs without gaps. Anything else (ALAC, WMA, APE, too high a bitrate away
 * from home …) the server converts: the player gets a placeholder address, and only when the song
 * is about to load is the server asked, so no conversion starts for songs nobody reaches.
 */
@OptIn(UnstableApi::class)
class MusicStreams(
    private val address: ServerAddress,
    private val api: PlaybackApi,
    private val capabilities: () -> DeviceCapabilities,
    /** The most the server may send now, or null. */
    private val maxBitrate: () -> Int? = { null },
) : ResolvingDataSource.Resolver {
    private val opened = ConcurrentHashMap<String, PlaybackStream>()

    /** Whether the file can be played as it is. */
    fun direct(song: Song): Boolean {
        val codec = song.codec?.lowercase() ?: return false
        val containers = song.container.orEmpty().lowercase().split(',').map { it.trim() }
        if (containers.none { it in CONTAINERS }) return false
        val limit = maxBitrate()
        if (limit != null && (song.bitrate ?: 0) > limit) return false
        if ((song.channels ?: 2) > capabilities().maxAudioChannels.coerceAtLeast(2)) return false
        return codec.startsWith("pcm_") && codec.substringAfter('_') in PCM || codec in capabilities().audioDecoders
    }

    fun mediaItem(song: Song, convert: Boolean, uid: Long): MediaItem = MediaItem.Builder()
        .setMediaId(song.id)
        .setTag(uid)
        .apply {
            if (convert) setUri("$SCHEME://${song.id}").setMimeType(MimeTypes.APPLICATION_M3U8) else setUri(fileUrl(song))
        }
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(song.name)
                .setArtist(song.artist)
                .setAlbumTitle(song.album?.name)
                .setAlbumArtist(song.albumArtist)
                .setTrackNumber(song.track)
                .setDurationMs(song.durationMs.takeIf { it > 0 })
                .setArtworkUri(song.cover?.let(::artworkUri))
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build(),
        )
        .build()

    private fun fileUrl(song: Song): String = address.resolve("Audio/${song.id}/stream").newBuilder()
        .addQueryParameter("static", "true")
        .apply { song.mediaSourceId?.let { addQueryParameter("mediaSourceId", it) } }
        .build().toString()

    /** Runs on the player's loading thread. */
    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        if (dataSpec.uri.scheme != SCHEME) return dataSpec
        val songId = dataSpec.uri.host ?: throw IOException("song without an id")
        val stream = try {
            runBlocking { api.open(songId, 0, DeviceProfiles.convertedMusic(), PlayOptions(maxBitrate = minOf(maxBitrate() ?: Int.MAX_VALUE, DeviceProfiles.CONVERTED_MUSIC_BITRATE), direct = false)) }
        } catch (e: CancellationException) {
            throw IOException(e)
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("The server did not convert the song", e)
        }
        opened[songId] = stream
        return dataSpec.withUri(Uri.parse(stream.url.toString()))
    }

    /** For the reports: what is playing and how. */
    fun report(song: Song, convert: Boolean): PlaybackStream {
        val converted = opened[song.id]
        return if (convert && converted != null) {
            converted.copy(music = true)
        } else {
            PlaybackStream(
                itemId = song.id, mediaSourceId = song.mediaSourceId, playSessionId = null, url = address.resolve("Audio/${song.id}/stream"), hls = convert,
                runTimeTicks = song.durationMs * 10_000,
                info = StreamInfo(
                    delivery = if (convert) Delivery.TRANSCODE else Delivery.DIRECT_PLAY, container = song.container, videoCodec = null, width = null, height = null,
                    videoRange = null, audioCodec = song.codec, audioChannels = song.channels, bitrate = song.bitrate,
                ),
                music = true,
            )
        }
    }

    companion object {
        private const val SCHEME = "foyarr-song"
        private const val ART = "foyarr-image"

        /** What ExoPlayer reads, in Jellyfin's names. */
        private val CONTAINERS = setOf("mp3", "flac", "ogg", "oga", "opus", "wav", "m4a", "m4b", "mp4", "mov", "aac", "mka", "matroska", "webm", "webma")
        private val PCM = setOf("s16le", "s24le", "s32le", "f32le", "u8")

        /**
         * Covers in the media session go out under an address only Foyarr understands: other apps
         * on the TV can read the session, and the server's address is none of their business.
         */
        fun artworkUri(cover: ImageRef): Uri = Uri.Builder().scheme(ART).authority(cover.itemId).appendPath(cover.type).appendPath(cover.tag).build()

        fun artwork(uri: Uri): ImageRef? {
            if (uri.scheme != ART) return null
            val parts = uri.pathSegments
            return if (parts.size == 2) ImageRef(uri.authority ?: return null, parts[0], parts[1]) else null
        }
    }
}
