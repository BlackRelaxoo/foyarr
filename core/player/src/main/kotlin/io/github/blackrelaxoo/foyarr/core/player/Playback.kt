package io.github.blackrelaxoo.foyarr.core.player

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.proxyChallenge
import io.github.blackrelaxoo.foyarr.core.data.library.PendingPosition
import io.github.blackrelaxoo.foyarr.core.data.library.PendingPositions
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.library.TrackFacts
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.settings.SegmentKind
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.mediaInfoApi
import org.jellyfin.sdk.api.client.extensions.mediaSegmentApi
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.api.client.extensions.showApi
import org.jellyfin.sdk.api.client.extensions.subtitleApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.DeviceProfile
import org.jellyfin.sdk.model.api.PersonKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import org.jellyfin.sdk.model.api.request.GetEpisodesRequest
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.PlaybackInfoDto
import org.jellyfin.sdk.model.api.PlaybackInfoResponse
import org.jellyfin.sdk.model.api.PlaybackOrder
import org.jellyfin.sdk.model.api.PlaybackProgressInfo
import org.jellyfin.sdk.model.api.PlaybackStartInfo
import org.jellyfin.sdk.model.api.PlaybackStopInfo
import org.jellyfin.sdk.model.api.RepeatMode
import org.jellyfin.sdk.model.serializer.toUUID

/** How the server delivers the film, in the order Foyarr prefers. */
enum class Delivery { DIRECT_PLAY, DIRECT_STREAM, TRANSCODE }

/** What the info overlay shows. Codecs use Jellyfin's names (`h264`, `hevc`, `eac3`). */
data class StreamInfo(
    val delivery: Delivery,
    val container: String?,
    val videoCodec: String?,
    val width: Int?,
    val height: Int?,
    val videoRange: String?,
    val audioCodec: String?,
    val audioChannels: Int?,
    /** The source file's bitrate. */
    val bitrate: Int?,
    /** When transcoding: the most the server will send, not what it actually sends. */
    val maxBitrate: Int? = null,
    /** Codecs the server encodes to when transcoding, null when it copies. */
    val targetVideoCodec: String? = null,
    val targetAudioCodec: String? = null,
    /** Jellyfin's transcode reasons, such as `VideoCodecNotSupported`. */
    val transcodeReasons: List<String> = emptyList(),
)

/** A stream ready for the player. [url] never contains a token: the Authorization header carries it. */
data class PlaybackStream(
    val itemId: String,
    val mediaSourceId: String?,
    val playSessionId: String?,
    val url: HttpUrl,
    val hls: Boolean,
    val runTimeTicks: Long?,
    val info: StreamInfo,
    val audioTracks: List<SourceTrack> = emptyList(),
    val subtitleTracks: List<SourceTrack> = emptyList(),
    /** The audio track playing (Jellyfin index). */
    val audioIndex: Int? = null,
    /** The subtitle shown (Jellyfin index), null for none. */
    val subtitleIndex: Int? = null,
    /** The most the server may send, from the quality limit; null for no limit. */
    val maxBitrate: Int? = null,
    /** A channel (Live TV): it has no beginning and no end, and no position is kept. */
    val live: Boolean = false,
    /** The tuner's stream, opened by the server for this playback; the stop report gives it back. */
    val liveStreamId: String? = null,
    /** Songs always start at the beginning, so no position is kept for them either. */
    val music: Boolean = false,
) {
    val subtitle: SourceTrack? get() = subtitleTracks.firstOrNull { it.index == subtitleIndex }

    /** The server draws the subtitle into the picture (image subtitles while transcoding). */
    val burnedIn: Boolean get() = info.delivery == Delivery.TRANSCODE && subtitle?.delivery == SubtitleDelivery.ENCODE

    // The URL contains the server host, so it is never printed.
    override fun toString() = "PlaybackStream(${info.delivery}, hls=$hls)"
}

/**
 * Choices made before playing: a version, audio and subtitle tracks (Jellyfin stream indexes,
 * [TrackChooser.OFF] for no subtitles) and a quality limit in bits per second. Null means
 * Jellyfin's default, which follows the user's language preferences.
 */
data class PlayOptions(
    val mediaSourceId: String? = null,
    val audioIndex: Int? = null,
    val subtitleIndex: Int? = null,
    val maxBitrate: Int? = null,
    /** False: always through the server's converter, never the stream as it is (Live TV's "direct stream" off). */
    val direct: Boolean = true,
)

/** A subtitle a provider of the server offers for download (W12). */
data class RemoteSubtitle(
    val id: String,
    val name: String,
    val provider: String,
    val format: String?,
    val downloads: Int?,
    /** Made for exactly this file. */
    val exact: Boolean = false,
    val forced: Boolean = false,
    val hearingImpaired: Boolean = false,
    /** Translated by a machine. */
    val machine: Boolean = false,
)

/** One intro or trailer played before a film in cinema mode. */
data class IntroItem(val id: String, val name: String)

/** The server offered nothing this device can play. */
class PlaybackUnavailableException(val reason: String) : Exception("No playable stream: $reason")

/** The playback calls Foyarr makes, behind an interface so the player logic can be tested. */
interface PlaybackApi {
    /** Asks the server how to play [itemId] on this device. */
    suspend fun open(itemId: String, startPositionMs: Long, profile: DeviceProfile, options: PlayOptions = PlayOptions()): PlaybackStream

    /** Reports return true when the server got them. */
    suspend fun reportStart(stream: PlaybackStream, positionMs: Long, paused: Boolean): Boolean
    suspend fun reportProgress(stream: PlaybackStream, positionMs: Long, paused: Boolean): Boolean
    suspend fun reportStopped(stream: PlaybackStream, positionMs: Long): Boolean

    /** Nothing can reach the server now (proxy expired): keep [positionMs] on the device. */
    fun keepLocally(stream: PlaybackStream, positionMs: Long) = Unit

    /** Gives back the tuner of a live stream that never played. */
    suspend fun closeLive(stream: PlaybackStream) = Unit

    /** Series, chapters, trickplay and artwork of [itemId]; [PlaybackExtras.NONE] when unknown. */
    suspend fun extras(itemId: String): PlaybackExtras = PlaybackExtras.NONE

    /** Media segments (intro, credits …); empty on servers without them. */
    suspend fun segments(itemId: String): List<Segment> = emptyList()

    /** The episode after [itemId] in [seriesId], null at the end of the series. */
    suspend fun nextEpisode(itemId: String, seriesId: String): NextEpisode? = null

    /** The episode before [itemId] in [seriesId], null at the start of the series. */
    suspend fun previousEpisode(itemId: String, seriesId: String): NextEpisode? = null

    /** Everything that follows [itemId] when it is an episode, in order; empty for anything else. */
    suspend fun episodesAfter(itemId: String, limit: Int = 100): List<String> = emptyList()

    /** The trickplay sheet [sheet] of [width] pixels, without any token. */
    fun trickplayUrl(itemId: String, mediaSourceId: String, width: Int, sheet: Int): HttpUrl? = null

    /** True when the server is in the local network (home), false when away or unknown. */
    suspend fun onHomeNetwork(): Boolean = false

    /**
     * Cinema mode: what the server's intro plugin wants played before the film [itemId], in
     * order; empty for anything but a film, without a plugin, or when the server does not answer.
     */
    suspend fun intros(itemId: String): List<IntroItem> = emptyList()

    /**
     * Whether "Find subtitles" (W12) can work: the server has a subtitle provider (such as the
     * OpenSubtitles plugin) and this user may manage subtitles.
     */
    suspend fun canFindSubtitles(): Boolean = false

    /** Subtitles the server's providers offer for [itemId] in [language] (three letters), best first; null when it failed. */
    suspend fun findSubtitles(itemId: String, language: String): List<RemoteSubtitle>? = null

    /** The server downloads the found subtitle [subtitleId] next to the film. */
    suspend fun downloadSubtitle(itemId: String, subtitleId: String): Boolean = false
}

/** Picks the stream from a PlaybackInfo answer: direct play, then direct stream, then HLS transcode. */
object StreamChooser {
    private val TOKEN_PARAMETERS = setOf("api_key", "apikey")

    fun choose(itemId: String, response: PlaybackInfoResponse, address: ServerAddress, options: PlayOptions = PlayOptions()): PlaybackStream {
        val mediaSourceId = options.mediaSourceId
        response.errorCode?.let { throw PlaybackUnavailableException(it.serialName) }
        val source = response.mediaSources.firstOrNull { mediaSourceId != null && it.id == mediaSourceId }
            ?: response.mediaSources.firstOrNull() ?: throw PlaybackUnavailableException("no media source")
        val transcodingUrl = source.transcodingUrl
        val (delivery, url) = when {
            source.supportsDirectPlay -> Delivery.DIRECT_PLAY to staticUrl(address, itemId, source, response.playSessionId, withContainer = false)
            source.supportsDirectStream -> Delivery.DIRECT_STREAM to staticUrl(address, itemId, source, response.playSessionId, withContainer = true)
            source.supportsTranscoding && transcodingUrl != null -> Delivery.TRANSCODE to serverUrl(address, transcodingUrl)
            else -> throw PlaybackUnavailableException("no direct play and no transcoding")
        }
        val hls = delivery == Delivery.TRANSCODE &&
            (source.transcodingSubProtocol == MediaStreamProtocol.HLS || url.encodedPath.endsWith(".m3u8"))
        val streams = source.mediaStreams.orEmpty()
        val audio = streams.filter { it.type == MediaStreamType.AUDIO }.map { it.toSourceTrack(address) }
        val subtitles = streams.filter { it.type == MediaStreamType.SUBTITLE }.map { it.toSourceTrack(address) }
        val audioIndex = options.audioIndex ?: source.defaultAudioStreamIndex ?: audio.firstOrNull { it.isDefault }?.index ?: audio.firstOrNull()?.index
        val subtitleIndex = when (val chosen = options.subtitleIndex) {
            null -> source.defaultSubtitleStreamIndex?.takeIf { it >= 0 }
            TrackChooser.OFF -> null
            else -> chosen
        }?.takeIf { index -> subtitles.any { it.index == index } }
        return PlaybackStream(
            itemId = itemId,
            mediaSourceId = source.id,
            playSessionId = response.playSessionId,
            url = url,
            hls = hls,
            runTimeTicks = source.runTimeTicks,
            info = info(source, delivery, url, audioIndex),
            audioTracks = audio,
            subtitleTracks = subtitles,
            audioIndex = audioIndex,
            subtitleIndex = subtitleIndex,
            maxBitrate = options.maxBitrate,
            live = source.isInfiniteStream,
            liveStreamId = source.liveStreamId,
        )
    }

    private fun MediaStream.toSourceTrack(address: ServerAddress) = SourceTrack(
        index = index,
        title = displayTitle?.takeIf { it.isNotBlank() } ?: title ?: language ?: codec.orEmpty(),
        language = language?.takeIf { it.isNotBlank() && !it.equals("und", true) },
        codec = codec,
        channels = channels,
        isDefault = isDefault,
        forced = isForced,
        external = isExternal,
        text = isTextSubtitleStream,
        delivery = when (deliveryMethod) {
            SubtitleDeliveryMethod.EMBED -> SubtitleDelivery.EMBED
            SubtitleDeliveryMethod.EXTERNAL -> SubtitleDelivery.EXTERNAL
            SubtitleDeliveryMethod.ENCODE -> SubtitleDelivery.ENCODE
            SubtitleDeliveryMethod.HLS -> SubtitleDelivery.HLS
            else -> null
        },
        deliveryUrl = deliveryUrl?.takeIf { deliveryMethod == SubtitleDeliveryMethod.EXTERNAL && isExternalUrl != true }
            ?.let { runCatching { serverUrl(address, it) }.getOrNull() },
        facts = TrackFacts.of(this),
    )

    private fun staticUrl(address: ServerAddress, itemId: String, source: MediaSourceInfo, playSessionId: String?, withContainer: Boolean): HttpUrl {
        val path = if (withContainer && source.container != null) "Videos/$itemId/stream.${source.container!!.substringBefore(',')}" else "Videos/$itemId/stream"
        return address.resolve(path).newBuilder()
            .addQueryParameter("static", "true")
            .apply {
                source.id?.let { addQueryParameter("mediaSourceId", it) }
                playSessionId?.let { addQueryParameter("playSessionId", it) }
                source.liveStreamId?.let { addQueryParameter("liveStreamId", it) }
                source.eTag?.let { addQueryParameter("Tag", it) }
            }
            .build()
    }

    /** The server's relative URL under the address (which may have a path), without any token. */
    private fun serverUrl(address: ServerAddress, relative: String): HttpUrl {
        val url = (address.baseUrl.toString().trimEnd('/') + "/" + relative.trimStart('/')).toHttpUrlOrNull()
            ?: throw PlaybackUnavailableException("unusable transcoding URL")
        val builder = url.newBuilder()
        url.queryParameterNames.filter { it.lowercase() in TOKEN_PARAMETERS }.forEach { builder.removeAllQueryParameters(it) }
        return builder.build()
    }

    private fun info(source: MediaSourceInfo, delivery: Delivery, url: HttpUrl, audioIndex: Int?): StreamInfo {
        val streams = source.mediaStreams.orEmpty()
        val video = streams.firstOrNull { it.type == MediaStreamType.VIDEO }
        val audio = streams.firstOrNull { it.type == MediaStreamType.AUDIO && it.index == audioIndex }
            ?: streams.firstOrNull { it.type == MediaStreamType.AUDIO }
        val transcoding = delivery == Delivery.TRANSCODE
        fun param(name: String) = if (transcoding) url.queryParameterNames.firstOrNull { it.equals(name, true) }?.let(url::queryParameter) else null
        val targetBitrate = listOfNotNull(param("VideoBitrate")?.toIntOrNull(), param("AudioBitrate")?.toIntOrNull()).sum().takeIf { it > 0 }
        return StreamInfo(
            delivery = delivery,
            container = if (transcoding) param("SegmentContainer") ?: "ts" else source.container,
            videoCodec = video?.codec,
            width = video?.width,
            height = video?.height,
            videoRange = video?.videoRangeType?.serialName?.takeIf { it != "Unknown" },
            audioCodec = audio?.codec,
            audioChannels = audio?.channels,
            bitrate = source.bitrate,
            maxBitrate = targetBitrate,
            targetVideoCodec = param("VideoCodec")?.substringBefore(',')?.takeIf { video?.codec != null && !it.equals(video.codec, true) },
            targetAudioCodec = param("AudioCodec")?.substringBefore(',')?.takeIf { audio?.codec != null && !it.equals(audio.codec, true) },
            transcodeReasons = param("TranscodeReasons")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
        )
    }
}

/** The TV's volume in percent, null where the TV or a receiver decides and the app cannot know. */
data class SoundLevel(val percent: Int?, val muted: Boolean = false) {
    companion object {
        val UNKNOWN = SoundLevel(null)
    }
}

/**
 * [PlaybackApi] through the Jellyfin SDK, for one profile. A progress or stop report that does not
 * reach the server is kept in [pending] and sent later by `PositionSync`; one that arrives removes
 * the kept position again.
 */
class JellyfinPlayback(
    apis: JellyfinApiFactory,
    private val address: ServerAddress,
    private val userId: String,
    token: String,
    private val pending: PendingPositions? = null,
    /** How loud this TV is, for the slider in other apps. */
    private val sound: () -> SoundLevel = { SoundLevel.UNKNOWN },
    private val clock: () -> Long = System::currentTimeMillis,
) : PlaybackApi {
    private val api = apis.create(address, token)

    override suspend fun open(itemId: String, startPositionMs: Long, profile: DeviceProfile, options: PlayOptions): PlaybackStream {
        val response = try {
            api.mediaInfoApi.getPostedPlaybackInfo(
                itemId = itemId.toUUID(),
                data = PlaybackInfoDto(
                    userId = userId.toUUID(),
                    maxStreamingBitrate = options.maxBitrate ?: DeviceProfiles.MAX_STREAMING_BITRATE,
                    startTimeTicks = startPositionMs * TICKS_PER_MS,
                    deviceProfile = profile,
                    enableDirectPlay = options.direct,
                    enableDirectStream = options.direct,
                    enableTranscoding = true,
                    allowVideoStreamCopy = true,
                    allowAudioStreamCopy = true,
                    autoOpenLiveStream = true,
                    mediaSourceId = options.mediaSourceId,
                    audioStreamIndex = options.audioIndex,
                    subtitleStreamIndex = options.subtitleIndex,
                ),
            ).content
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.proxyChallenge()) throw ProxyExpiredException()
            throw e
        }
        val stream = try {
            StreamChooser.choose(itemId, response, address, options)
        } catch (e: PlaybackUnavailableException) {
            // The server opened a tuner for something this device cannot play.
            response.mediaSources.mapNotNull { it.liveStreamId }.forEach { id -> report("close") { api.mediaInfoApi.closeLiveStream(id) } }
            throw e
        }
        AppLog.i(TAG, "Stream chosen: ${stream.info.delivery}, ${stream.info.videoCodec} ${stream.info.width}x${stream.info.height}" +
            (stream.info.transcodeReasons.takeIf { it.isNotEmpty() }?.let { ", reasons ${it.joinToString(",")}" } ?: ""))
        return stream
    }

    override suspend fun closeLive(stream: PlaybackStream) {
        val id = stream.liveStreamId ?: return
        report("close") { api.mediaInfoApi.closeLiveStream(id) }
    }

    override suspend fun reportStart(stream: PlaybackStream, positionMs: Long, paused: Boolean) = report("start") {
        val sound = sound()
        api.sessionApi.reportPlaybackStart(
            PlaybackStartInfo(
                canSeek = !stream.live,
                itemId = stream.itemId.toUUID(),
                liveStreamId = stream.liveStreamId,
                mediaSourceId = stream.mediaSourceId,
                playSessionId = stream.playSessionId,
                isPaused = paused,
                isMuted = sound.muted,
                volumeLevel = sound.percent,
                positionTicks = positionMs * TICKS_PER_MS,
                playMethod = stream.info.delivery.playMethod(),
                repeatMode = RepeatMode.REPEAT_NONE,
                playbackOrder = PlaybackOrder.DEFAULT,
                audioStreamIndex = stream.audioIndex,
                subtitleStreamIndex = stream.subtitleIndex ?: TrackChooser.OFF,
            ),
        )
    }

    override suspend fun reportProgress(stream: PlaybackStream, positionMs: Long, paused: Boolean) = report("progress", stream, positionMs) {
        val sound = sound()
        api.sessionApi.reportPlaybackProgress(
            PlaybackProgressInfo(
                canSeek = !stream.live,
                itemId = stream.itemId.toUUID(),
                liveStreamId = stream.liveStreamId,
                mediaSourceId = stream.mediaSourceId,
                playSessionId = stream.playSessionId,
                isPaused = paused,
                isMuted = sound.muted,
                volumeLevel = sound.percent,
                positionTicks = positionMs * TICKS_PER_MS,
                playMethod = stream.info.delivery.playMethod(),
                repeatMode = RepeatMode.REPEAT_NONE,
                playbackOrder = PlaybackOrder.DEFAULT,
                audioStreamIndex = stream.audioIndex,
                subtitleStreamIndex = stream.subtitleIndex ?: TrackChooser.OFF,
            ),
        )
    }

    override suspend fun reportStopped(stream: PlaybackStream, positionMs: Long) = report("stop", stream, positionMs) {
        api.sessionApi.reportPlaybackStopped(
            PlaybackStopInfo(
                itemId = stream.itemId.toUUID(),
                liveStreamId = stream.liveStreamId,
                mediaSourceId = stream.mediaSourceId,
                playSessionId = stream.playSessionId,
                positionTicks = positionMs * TICKS_PER_MS,
                failed = false,
            ),
        )
    }

    override suspend fun extras(itemId: String): PlaybackExtras = quietly("item", PlaybackExtras.NONE) {
        val dto = api.libraryApi.getItem(itemId = itemId.toUUID(), userId = userId.toUUID()).content
        val video = dto.mediaStreams.orEmpty().firstOrNull { it.type == MediaStreamType.VIDEO }
        PlaybackExtras(
            name = dto.name,
            seriesId = dto.seriesId?.toString()?.replace("-", ""),
            seriesName = dto.seriesName,
            season = dto.parentIndexNumber,
            episode = dto.indexNumber,
            chapters = dto.chapters.orEmpty().map { ChapterMark(it.name?.takeIf { name -> name.isNotBlank() }, it.startPositionTicks / TICKS_PER_MS) },
            trickplay = dto.trickplay.orEmpty().mapNotNull { (sourceId, widths) ->
                // The smallest width above 240 pixels: sharp enough, quick to load.
                val info = widths.orEmpty().values.sortedBy { it.width }.let { list -> list.firstOrNull { it.width >= 240 } ?: list.lastOrNull() } ?: return@mapNotNull null
                sourceId.replace("-", "") to TrickplayInfo(info.width, info.height, info.tileWidth, info.tileHeight, info.thumbnailCount, info.interval)
            }.toMap(),
            frameRate = (video?.realFrameRate ?: video?.averageFrameRate)?.takeIf { it > 0f },
            artwork = artwork(dto),
            logo = dto.imageTags?.get(ImageType.LOGO)?.let { ImageRef(dto.key, "Logo", it) }
                ?: dto.parentLogoItemId?.let { parent -> dto.parentLogoImageTag?.let { ImageRef(parent.toString().replace("-", ""), "Logo", it) } },
            overview = dto.overview?.takeIf { it.isNotBlank() },
            officialRating = dto.officialRating?.takeIf { it.isNotBlank() },
            communityRating = dto.communityRating?.takeIf { it > 0f },
            movie = dto.type == org.jellyfin.sdk.model.api.BaseItemKind.MOVIE,
            cast = dto.people.orEmpty().filter { it.type == PersonKind.ACTOR || it.type == PersonKind.GUEST_STAR }
                .mapNotNull { person -> person.name?.let { CastMember(it, person.role?.takeIf(String::isNotBlank)) } }.distinctBy { it.name },
            music = dto.people.orEmpty().filter { it.type == PersonKind.COMPOSER }.mapNotNull { it.name }.distinct(),
            directors = dto.people.orEmpty().filter { it.type == PersonKind.DIRECTOR }.mapNotNull { it.name }.distinct(),
        )
    }

    override suspend fun segments(itemId: String): List<Segment> = quietly("segments", emptyList()) {
        api.mediaSegmentApi.getItemSegments(itemId.toUUID()).content.items.mapNotNull { segment ->
            val kind = when (segment.type) {
                MediaSegmentType.INTRO -> SegmentKind.INTRO
                MediaSegmentType.RECAP -> SegmentKind.RECAP
                MediaSegmentType.PREVIEW -> SegmentKind.PREVIEW
                MediaSegmentType.OUTRO -> SegmentKind.OUTRO
                MediaSegmentType.COMMERCIAL -> SegmentKind.COMMERCIAL
                else -> return@mapNotNull null
            }
            Segment(kind, segment.startTicks / TICKS_PER_MS, segment.endTicks / TICKS_PER_MS).takeIf { it.endMs > it.startMs }
        }.sortedBy { it.startMs }
    }

    override suspend fun nextEpisode(itemId: String, seriesId: String): NextEpisode? = quietly("next episode", null) {
        val episodes = api.showApi.getEpisodes(
            GetEpisodesRequest(
                seriesId = seriesId.toUUID(), userId = userId.toUUID(), startItemId = itemId.toUUID(), limit = 2, isMissing = false,
                enableImages = true, imageTypeLimit = 1, enableImageTypes = listOf(ImageType.PRIMARY, ImageType.THUMB),
            ),
        ).content.items
        episodes.getOrNull(1)?.takeIf { it.key != itemId.replace("-", "") }?.asEpisode()
    }

    override suspend fun previousEpisode(itemId: String, seriesId: String): NextEpisode? = quietly("previous episode", null) {
        // The one before, this one and the one after, whichever of them exist.
        val around = api.showApi.getEpisodes(
            GetEpisodesRequest(
                seriesId = seriesId.toUUID(), userId = userId.toUUID(), adjacentTo = itemId.toUUID(), isMissing = false,
                enableImages = true, imageTypeLimit = 1, enableImageTypes = listOf(ImageType.PRIMARY, ImageType.THUMB),
            ),
        ).content.items
        around.getOrNull(around.indexOfFirst { it.key == itemId.replace("-", "") } - 1)?.asEpisode()
    }

    override suspend fun episodesAfter(itemId: String, limit: Int): List<String> = quietly("following episodes", emptyList()) {
        val series = extras(itemId).seriesId ?: return@quietly emptyList()
        api.showApi.getEpisodes(
            GetEpisodesRequest(seriesId = series.toUUID(), userId = userId.toUUID(), startItemId = itemId.toUUID(), limit = limit + 1, isMissing = false, enableImages = false),
        ).content.items.map { it.key }.filter { it != itemId.replace("-", "") }
    }

    private val BaseItemDto.key: String get() = id.toString().replace("-", "")

    private fun BaseItemDto.asEpisode() = NextEpisode(
        itemId = key,
        name = name.orEmpty(),
        season = parentIndexNumber,
        episode = indexNumber,
        image = imageTags?.get(ImageType.PRIMARY)?.let { ImageRef(key, "Primary", it) },
    )

    override fun trickplayUrl(itemId: String, mediaSourceId: String, width: Int, sheet: Int): HttpUrl =
        address.resolve("Videos/$itemId/Trickplay/$width/$sheet.jpg").newBuilder().addQueryParameter("mediaSourceId", mediaSourceId).build()

    override suspend fun intros(itemId: String): List<IntroItem> = quietly("intros", emptyList()) {
        val item = api.libraryApi.getItem(itemId = itemId.toUUID(), userId = userId.toUUID()).content
        if (item.type != org.jellyfin.sdk.model.api.BaseItemKind.MOVIE) return@quietly emptyList()
        api.libraryApi.getIntros(itemId = itemId.toUUID(), userId = userId.toUUID()).content.items
            .map { IntroItem(it.id.toString().replace("-", ""), it.name.orEmpty()) }
    }

    override suspend fun canFindSubtitles(): Boolean = quietly("subtitle providers", false) {
        val policy = api.userApi.getCurrentUser().content.policy
        if (policy == null || !(policy.isAdministrator || policy.enableSubtitleManagement)) return@quietly false
        api.libraryApi.getLibraryOptionsInfo(libraryContentType = CollectionType.MOVIES, isNewLibrary = false).content.subtitleFetchers.isNotEmpty()
    }

    override suspend fun findSubtitles(itemId: String, language: String): List<RemoteSubtitle>? = quietly("subtitle search", null) {
        api.subtitleApi.searchRemoteSubtitles(itemId = itemId.toUUID(), language = language, isPerfectMatch = null).content.mapNotNull { found ->
            RemoteSubtitle(
                id = found.id ?: return@mapNotNull null,
                name = found.name.orEmpty(),
                provider = found.providerName.orEmpty(),
                format = found.format,
                downloads = found.downloadCount,
                exact = found.isHashMatch == true,
                forced = found.forced == true,
                hearingImpaired = found.hearingImpaired == true,
                machine = found.aiTranslated == true || found.machineTranslated == true,
            )
        }.sortedWith(compareByDescending<RemoteSubtitle> { it.exact }.thenBy { it.machine }.thenBy { it.forced }.thenByDescending { it.downloads ?: 0 })
    }

    override suspend fun downloadSubtitle(itemId: String, subtitleId: String): Boolean = quietly("subtitle download", false) {
        api.subtitleApi.downloadRemoteSubtitles(itemId = itemId.toUUID(), subtitleId = subtitleId)
        true
    }

    override suspend fun onHomeNetwork(): Boolean = NetworkLocation.isLocal(address.baseUrl.host)

    private fun artwork(dto: BaseItemDto): ImageRef? {
        val id = dto.id.toString().replace("-", "")
        dto.backdropImageTags?.firstOrNull()?.let { return ImageRef(id, "Backdrop", it) }
        val parent = dto.parentBackdropItemId?.toString()?.replace("-", "")
        val parentTag = dto.parentBackdropImageTags?.firstOrNull()
        if (parent != null && parentTag != null) return ImageRef(parent, "Backdrop", parentTag)
        return dto.imageTags?.get(ImageType.PRIMARY)?.let { ImageRef(id, "Primary", it) }
    }

    /** Extras never stop playback: a failure is logged without details and gives [fallback]. */
    private suspend fun <T> quietly(what: String, fallback: T, block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.proxyChallenge()) throw ProxyExpiredException()
        AppLog.w(TAG, "Playback $what failed: ${e::class.simpleName}")
        fallback
    }

    override fun keepLocally(stream: PlaybackStream, positionMs: Long) {
        if (stream.live || stream.music) return
        pending?.keep(userId, PendingPosition(stream.itemId, positionMs * TICKS_PER_MS, stream.runTimeTicks ?: 0, clock()))
    }

    /**
     * Reports never stop playback; a failed one is logged (without URL or host) and the next one
     * tries again. With a [stream], the position is kept on the device until a report arrives.
     */
    private suspend fun report(kind: String, stream: PlaybackStream? = null, positionMs: Long = 0, block: suspend () -> Unit): Boolean {
        val sent = try {
            block()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, if (e.proxyChallenge()) "Playback $kind report: proxy sign-in expired" else "Playback $kind report failed: ${e::class.simpleName}")
            false
        }
        if (stream != null && !stream.live && !stream.music) if (sent) pending?.remove(userId, stream.itemId) else keepLocally(stream, positionMs)
        return sent
    }

    private fun Delivery.playMethod() = when (this) {
        Delivery.DIRECT_PLAY -> PlayMethod.DIRECT_PLAY
        Delivery.DIRECT_STREAM -> PlayMethod.DIRECT_STREAM
        Delivery.TRANSCODE -> PlayMethod.TRANSCODE
    }

    private companion object {
        const val TAG = "Playback"
    }
}

const val TICKS_PER_MS = 10_000L
