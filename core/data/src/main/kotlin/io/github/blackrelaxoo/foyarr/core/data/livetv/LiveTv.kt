package io.github.blackrelaxoo.foyarr.core.data.livetv

import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.proxyChallenge
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.library.epochMs
import io.github.blackrelaxoo.foyarr.core.data.library.hex
import io.github.blackrelaxoo.foyarr.core.data.library.toMediaItem
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.liveTvApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.api.client.extensions.userDataApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ChannelType
import org.jellyfin.sdk.model.api.GetProgramsDto
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.RecordingStatus
import org.jellyfin.sdk.model.api.SeriesTimerInfoDto
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.TimerInfoDto
import org.jellyfin.sdk.model.api.request.GetLiveTvChannelsRequest
import org.jellyfin.sdk.model.api.request.GetRecommendedProgramsRequest
import org.jellyfin.sdk.model.api.request.GetRecordingsRequest
import org.jellyfin.sdk.model.serializer.toUUID

/** A TV or radio channel. Times everywhere in this file are epoch milliseconds. */
data class Channel(
    val id: String,
    val name: String,
    val number: String? = null,
    val logo: ImageRef? = null,
    val favorite: Boolean = false,
    val radio: Boolean = false,
    val now: Program? = null,
)

/** What the guide's filters look for. */
enum class ProgramKind { FILM, SERIES, SPORT, NEWS, KIDS }

/** One programme in the guide. */
data class Program(
    val id: String,
    val channelId: String,
    val channelName: String? = null,
    val title: String,
    val episodeTitle: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val overview: String? = null,
    val startMs: Long,
    val endMs: Long,
    val image: ImageRef? = null,
    val kinds: Set<ProgramKind> = emptySet(),
    val year: Int? = null,
    val live: Boolean = false,
    val premiere: Boolean = false,
    val repeat: Boolean = false,
    /** The recording planned (or running) for it, and the series recording it belongs to. */
    val timerId: String? = null,
    val seriesTimerId: String? = null,
) {
    fun airing(nowMs: Long): Boolean = nowMs in startMs until endMs
    fun progress(nowMs: Long): Float = if (endMs > startMs) ((nowMs - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f) else 0f
    val recorded: Boolean get() = timerId != null
}

/** A planned or running recording. */
data class PlannedRecording(
    val id: String,
    val title: String,
    val channelName: String?,
    val startMs: Long,
    val endMs: Long,
    val running: Boolean,
    /** Two recordings at once are more than the tuners can do. */
    val conflict: Boolean,
    val seriesTimerId: String?,
    val image: ImageRef? = null,
)

/** The choices Jellyfin offers when recording; the series ones do nothing for a single programme. */
data class RecordingOptions(
    val startEarlyMinutes: Int = 0,
    val stopLateMinutes: Int = 0,
    val newOnly: Boolean = true,
    val anyChannel: Boolean = false,
    val anyTime: Boolean = true,
    val skipInLibrary: Boolean = true,
    /** Keep only the newest so many recordings; 0 keeps all. */
    val keepUpTo: Int = 0,
)

data class SeriesRecording(val id: String, val title: String, val channelName: String?, val options: RecordingOptions, val image: ImageRef? = null)

/** One profile's Live TV. Null means the server did not answer; an expired proxy session throws. */
interface LiveTv {
    /** Whether this user has Live TV on this server; null when the server did not answer. */
    suspend fun available(): Boolean?

    /** Whether this user may record (Jellyfin's "Allow Live TV recording management"). */
    suspend fun mayRecord(): Boolean

    /** All channels in Jellyfin's order, each with what is on now. */
    suspend fun channels(): List<Channel>?

    /** The guide of [channelIds] between two times, by start. */
    suspend fun guide(channelIds: List<String>, fromMs: Long, toMs: Long): List<Program>?

    /** What is on now, what the user watches most first. */
    suspend fun onNow(): List<Program>?

    /** What starts next; [kind] for films, sport and so on. */
    suspend fun comingUp(kind: ProgramKind? = null): List<Program>?

    /** Finished recordings, newest first. */
    suspend fun recordings(): List<MediaItem>?
    suspend fun planned(): List<PlannedRecording>?
    suspend fun series(): List<SeriesRecording>?

    /** Jellyfin's defaults for recording [programId]. */
    suspend fun defaults(programId: String): RecordingOptions?
    suspend fun record(programId: String, options: RecordingOptions? = null): Boolean
    suspend fun recordSeries(programId: String, options: RecordingOptions? = null): Boolean
    suspend fun changeSeries(id: String, options: RecordingOptions): Boolean

    /** Cancels a planned recording, or stops a running one. */
    suspend fun cancel(id: String): Boolean
    suspend fun cancelSeries(id: String): Boolean
    suspend fun setFavorite(channelId: String, favorite: Boolean): Boolean
}

class SdkLiveTv(apis: JellyfinApiFactory, address: ServerAddress, private val userId: String, token: String, private val clock: () -> Long = System::currentTimeMillis) : LiveTv {
    private val api = apis.create(address, token)
    private val user = userId.toUUID()

    override suspend fun available(): Boolean? = try {
        val info = api.liveTvApi.getLiveTvInfo().content
        info.isEnabled && info.enabledUsers.any { it.replace("-", "").equals(userId.replace("-", ""), ignoreCase = true) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: InvalidStatusException) {
        // 401 or 403: this user may not use Live TV. Anything else is no answer.
        if (e.proxyChallenge()) throw ProxyExpiredException()
        if (e.status == 401 || e.status == 403) false else null
    } catch (e: Exception) {
        if (e.proxyChallenge()) throw ProxyExpiredException()
        null
    }

    override suspend fun mayRecord(): Boolean = call { api.userApi.getCurrentUser().content.policy?.enableLiveTvManagement == true } == true

    override suspend fun channels(): List<Channel>? = call {
        api.liveTvApi.getLiveTvChannels(
            GetLiveTvChannelsRequest(userId = user, enableUserData = true, addCurrentProgram = true, fields = PROGRAM_FIELDS),
        ).content.items.map { dto ->
            val id = dto.id.hex()
            Channel(
                id = id,
                name = dto.name.orEmpty(),
                number = dto.channelNumber ?: dto.number,
                logo = dto.imageTags?.get(ImageType.PRIMARY)?.let { ImageRef(id, "Primary", it) },
                favorite = dto.userData?.isFavorite == true,
                radio = dto.channelType == ChannelType.RADIO,
                now = dto.currentProgram?.toProgram(),
            )
        }
    }

    override suspend fun guide(channelIds: List<String>, fromMs: Long, toMs: Long): List<Program>? = call {
        if (channelIds.isEmpty()) return@call emptyList()
        api.liveTvApi.getPrograms(
            GetProgramsDto(
                channelIds = channelIds.map { it.toUUID() },
                userId = user,
                // Everything that overlaps: ends after the beginning, starts before the end.
                minEndDate = fromMs.dateTime(),
                maxStartDate = toMs.dateTime(),
                sortBy = listOf(ItemSortBy.START_DATE),
                sortOrder = listOf(SortOrder.ASCENDING),
                enableTotalRecordCount = false,
                enableUserData = false,
                imageTypeLimit = 1,
                fields = PROGRAM_FIELDS,
            ),
        ).content.items.mapNotNull { it.toProgram() }.filter { it.endMs > fromMs && it.startMs < toMs }
    }

    override suspend fun onNow(): List<Program>? = recommended(airing = true, kind = null)

    override suspend fun comingUp(kind: ProgramKind?): List<Program>? = recommended(airing = false, kind = kind)?.sortedBy { it.startMs }

    private suspend fun recommended(airing: Boolean, kind: ProgramKind?): List<Program>? = call {
        api.liveTvApi.getRecommendedPrograms(
            GetRecommendedProgramsRequest(
                userId = user,
                limit = ROW_LIMIT,
                isAiring = if (airing) true else null,
                hasAired = if (airing) null else false,
                isMovie = (kind == ProgramKind.FILM).takeIf { it },
                isSeries = (kind == ProgramKind.SERIES).takeIf { it },
                isSports = (kind == ProgramKind.SPORT).takeIf { it },
                isNews = (kind == ProgramKind.NEWS).takeIf { it },
                isKids = (kind == ProgramKind.KIDS).takeIf { it },
                enableTotalRecordCount = false,
                fields = PROGRAM_FIELDS,
            ),
        ).content.items.mapNotNull { it.toProgram() }.filter { airing || it.startMs > clock() }
    }

    override suspend fun recordings(): List<MediaItem>? = call {
        api.liveTvApi.getRecordings(GetRecordingsRequest(userId = user, enableUserData = true, limit = RECORDINGS_LIMIT, fields = PROGRAM_FIELDS)).content.items
            .map { it.toMediaItem() }
    }

    override suspend fun planned(): List<PlannedRecording>? = call {
        api.liveTvApi.getTimers().content.items
            .filter { it.status != RecordingStatus.COMPLETED && it.status != RecordingStatus.CANCELLED && it.status != RecordingStatus.ERROR }
            .mapNotNull { timer ->
                PlannedRecording(
                    id = timer.id ?: return@mapNotNull null,
                    title = timer.name.orEmpty(),
                    channelName = timer.channelName,
                    startMs = timer.startDate?.epochMs() ?: return@mapNotNull null,
                    endMs = timer.endDate?.epochMs() ?: return@mapNotNull null,
                    running = timer.status == RecordingStatus.IN_PROGRESS,
                    conflict = timer.status == RecordingStatus.CONFLICTED_NOT_OK,
                    seriesTimerId = timer.seriesTimerId,
                    image = timer.programInfo?.toProgram()?.image,
                )
            }.sortedBy { it.startMs }
    }

    override suspend fun series(): List<SeriesRecording>? = call {
        api.liveTvApi.getSeriesTimers().content.items.mapNotNull { timer ->
            SeriesRecording(timer.id ?: return@mapNotNull null, timer.name.orEmpty(), timer.channelName, timer.options())
        }.sortedBy { it.title.lowercase() }
    }

    override suspend fun defaults(programId: String): RecordingOptions? = call { api.liveTvApi.getDefaultTimer(programId).content.options() }

    override suspend fun record(programId: String, options: RecordingOptions?): Boolean = call {
        val timer = api.liveTvApi.getDefaultTimer(programId).content.with(options)
        api.liveTvApi.createTimer(
            TimerInfoDto(
                type = "Timer",
                serverId = timer.serverId,
                channelId = timer.channelId,
                externalChannelId = timer.externalChannelId,
                channelName = timer.channelName,
                programId = timer.programId,
                externalProgramId = timer.externalProgramId,
                name = timer.name,
                overview = timer.overview,
                startDate = timer.startDate,
                endDate = timer.endDate,
                serviceName = timer.serviceName,
                priority = timer.priority,
                prePaddingSeconds = timer.prePaddingSeconds,
                postPaddingSeconds = timer.postPaddingSeconds,
                isPrePaddingRequired = timer.isPrePaddingRequired,
                isPostPaddingRequired = timer.isPostPaddingRequired,
                keepUntil = timer.keepUntil,
            ),
        )
        true
    } == true

    override suspend fun recordSeries(programId: String, options: RecordingOptions?): Boolean = call {
        api.liveTvApi.createSeriesTimer(api.liveTvApi.getDefaultTimer(programId).content.with(options))
        true
    } == true

    override suspend fun changeSeries(id: String, options: RecordingOptions): Boolean = call {
        // The server wants the whole recording back, so what Foyarr does not show stays as it was.
        val timer = api.liveTvApi.getSeriesTimers().content.items.firstOrNull { it.id == id } ?: return@call false
        api.liveTvApi.updateSeriesTimer(timerId = id, data = timer.with(options))
        true
    } == true

    override suspend fun cancel(id: String): Boolean = call { api.liveTvApi.cancelTimer(id); true } == true

    override suspend fun cancelSeries(id: String): Boolean = call { api.liveTvApi.cancelSeriesTimer(id); true } == true

    override suspend fun setFavorite(channelId: String, favorite: Boolean): Boolean = call {
        if (favorite) api.userDataApi.markFavoriteItem(itemId = channelId.toUUID(), userId = user) else api.userDataApi.unmarkFavoriteItem(itemId = channelId.toUUID(), userId = user)
        true
    } == true

    private fun SeriesTimerInfoDto.options() = RecordingOptions(
        startEarlyMinutes = (prePaddingSeconds ?: 0) / 60,
        stopLateMinutes = (postPaddingSeconds ?: 0) / 60,
        newOnly = recordNewOnly == true,
        anyChannel = recordAnyChannel == true,
        anyTime = recordAnyTime == true,
        skipInLibrary = skipEpisodesInLibrary == true,
        keepUpTo = keepUpTo ?: 0,
    )

    private fun SeriesTimerInfoDto.with(options: RecordingOptions?) = if (options == null) this else copy(
        prePaddingSeconds = options.startEarlyMinutes * 60,
        postPaddingSeconds = options.stopLateMinutes * 60,
        recordNewOnly = options.newOnly,
        recordAnyChannel = options.anyChannel,
        recordAnyTime = options.anyTime,
        skipEpisodesInLibrary = options.skipInLibrary,
        keepUpTo = options.keepUpTo,
    )

    private fun Long.dateTime(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())

    private suspend fun <T> call(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.proxyChallenge()) throw ProxyExpiredException()
        AppLog.w(TAG, "Live TV request failed", e)
        null
    }

    private companion object {
        const val TAG = "LiveTv"
        const val ROW_LIMIT = 24
        const val RECORDINGS_LIMIT = 200
        val PROGRAM_FIELDS = listOf(ItemFields.OVERVIEW, ItemFields.CHANNEL_INFO)
    }
}

internal fun BaseItemDto.toProgram(): Program? {
    val start = startDate?.epochMs() ?: return null
    val end = endDate?.epochMs() ?: return null
    val id = id.hex()
    val image = imageTags?.let { tags -> listOf(ImageType.THUMB, ImageType.PRIMARY).firstNotNullOfOrNull { type -> tags[type]?.let { ImageRef(id, type.serialName, it) } } }
        ?: backdropImageTags?.firstOrNull()?.let { ImageRef(id, "Backdrop/0", it) }
    return Program(
        id = id,
        channelId = channelId?.hex() ?: return null,
        channelName = channelName,
        title = name.orEmpty(),
        episodeTitle = episodeTitle,
        season = parentIndexNumber,
        episode = indexNumber,
        overview = overview,
        startMs = start,
        endMs = end,
        image = image,
        kinds = buildSet {
            if (isMovie == true) add(ProgramKind.FILM)
            if (isSeries == true) add(ProgramKind.SERIES)
            if (isSports == true) add(ProgramKind.SPORT)
            if (isNews == true) add(ProgramKind.NEWS)
            if (isKids == true) add(ProgramKind.KIDS)
        },
        year = productionYear,
        live = isLive == true,
        premiere = isPremiere == true,
        repeat = isRepeat == true,
        timerId = timerId?.ifBlank { null },
        seriesTimerId = seriesTimerId?.ifBlank { null },
    )
}

/** For the home row "On now": the channel to open, with the programme's name, picture and how far it is. */
internal fun Program.asChannelItem(nowMs: Long) = MediaItem(
    id = channelId,
    name = title,
    kind = ItemKind.CHANNEL,
    seriesName = channelName,
    overview = overview,
    runTimeTicks = (endMs - startMs) * 10_000,
    positionTicks = (nowMs - startMs).coerceAtLeast(0) * 10_000,
    wide = image,
)
