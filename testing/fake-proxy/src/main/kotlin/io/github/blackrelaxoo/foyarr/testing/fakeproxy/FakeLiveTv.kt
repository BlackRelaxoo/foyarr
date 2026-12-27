package io.github.blackrelaxoo.foyarr.testing.fakeproxy

import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import mockwebserver3.MockResponse
import okhttp3.HttpUrl
import okio.Buffer

/**
 * Live TV as Jellyfin 12 answers it (`LiveTvController`, `LiveTvManager`): channels, guide,
 * recordings, timers and live streams that must be opened and closed. A tuner is taken when a
 * stream is opened and given back by the stop report with its `LiveStreamId`.
 */
class FakeLiveTv(private val serverId: String = "f0b3381645f04afb9a0e392e74b6a1b0", @Volatile var now: () -> Instant = { Instant.now() }) {
    data class Channel(val id: String, val name: String, val number: String, val radio: Boolean = false, val logo: Boolean = true)
    data class Program(
        val id: String,
        val channelId: String,
        val name: String,
        val start: Instant,
        val end: Instant,
        val episodeTitle: String? = null,
        val season: Int? = null,
        val episode: Int? = null,
        val overview: String? = null,
        val movie: Boolean = false,
        val series: Boolean = false,
        val sports: Boolean = false,
        val news: Boolean = false,
        val kids: Boolean = false,
        val live: Boolean = false,
    )

    val channels = CopyOnWriteArrayList<Channel>()
    val programs = CopyOnWriteArrayList<Program>()

    /** Timers and series timers as the app sent them, by id. */
    val timers = ConcurrentHashMap<String, JsonObject>()
    val seriesTimers = ConcurrentHashMap<String, JsonObject>()

    /** Finished recordings: items of the library. */
    val recordings = CopyOnWriteArrayList<String>()

    /** Users with Live TV, and those who may record. */
    val enabledUsers = CopyOnWriteArrayList<String>()
    val recordingUsers = CopyOnWriteArrayList<String>()
    val favorites = CopyOnWriteArrayList<String>()

    /** How many streams can be open at once; null for any number. */
    @Volatile var tuners: Int? = null

    /** Open live streams: stream id to channel id. */
    val open = ConcurrentHashMap<String, String>()

    /** The most tuners ever in use at the same time. */
    @Volatile var mostOpen = 0
    private val counter = AtomicInteger()

    /** What a channel sends; the same for every channel. */
    @Volatile var media: ByteArray = "fake-live".toByteArray()
    @Volatile var openDelayMs: Long = 0

    fun channel(id: String) = channels.firstOrNull { it.id == id.replace("-", "") }

    /** [count] channels with programmes from two hours ago until [hours] from now. */
    fun fill(count: Int = 12, hours: Int = 26) {
        val names = listOf("Kanal Eins", "Zweite Welle", "Nordlicht TV", "Sport Aktuell", "Kinderzeit", "Film Klassik", "Nachrichten 24", "Regional Süd", "Arte Nova", "Doku Welt", "Musik Eins", "Serienwelt")
        val start = now().minusSeconds(2 * 3600).let { it.minusSeconds(it.epochSecond % 1800) }
        repeat(count) { c ->
            val id = "c" + (c + 1).toString().padStart(31, '0')
            channels += Channel(id, names.getOrElse(c) { "Sender ${c + 1}" }, (c + 1).toString(), logo = c % 5 != 4)
            var at = start
            val end = now().plusSeconds(hours * 3600L)
            var n = 0
            while (at < end) {
                val minutes = LENGTHS[(c * 3 + n) % LENGTHS.size]
                val until = at.plusSeconds(minutes * 60L)
                val kind = (c + n) % 5
                programs += Program(
                    id = "e" + (c + 1).toString().padStart(15, '0') + (n + 1).toString().padStart(16, '0'),
                    channelId = id,
                    name = TITLES[kind][n % TITLES[kind].size],
                    start = at,
                    end = until,
                    episodeTitle = if (kind == 1) "Folge ${n + 1}" else null,
                    season = if (kind == 1) 1 else null,
                    episode = if (kind == 1) n + 1 else null,
                    overview = "Worum es in dieser Sendung geht, in ein paar Worten.",
                    movie = kind == 0, series = kind == 1, sports = kind == 2, news = kind == 3, kids = kind == 4, live = kind == 2,
                )
                at = until
                n++
            }
        }
    }

    fun handle(method: String, url: HttpUrl, userId: String, body: () -> String, item: (String) -> JsonElement?): MockResponse? {
        val path = url.encodedPath
        if (path == "/LiveTv/Info") {
            return json(buildJsonObject { putJsonArray("Services") {}; put("IsEnabled", enabledUsers.isNotEmpty()); putJsonArray("EnabledUsers") { enabledUsers.forEach { add(JsonPrimitive(it)) } } })
        }
        if (!path.startsWith("/LiveTv/")) return null
        if (userId !in enabledUsers) return status(403)
        if (method != "GET" && path != "/LiveTv/Programs" && userId !in recordingUsers) return status(403)
        fun flag(name: String) = url.queryParameterNames.firstOrNull { it.equals(name, true) }?.let(url::queryParameter)?.toBooleanStrictOrNull()
        fun text(name: String) = url.queryParameterNames.firstOrNull { it.equals(name, true) }?.let(url::queryParameter)
        val id = path.substringAfterLast('/')
        return when {
            path == "/LiveTv/Channels" -> json(result(channels.map { channelJson(it, withProgram = flag("addCurrentProgram") != false) }))
            path == "/LiveTv/Programs" && method == "POST" -> {
                val dto = parse(body())
                val wanted = dto["ChannelIds"]?.jsonArray?.map { (it as JsonPrimitive).content.replace("-", "") }.orEmpty()
                val minEnd = (dto["MinEndDate"] as? JsonPrimitive)?.contentOrNull?.let(::date)
                val maxStart = (dto["MaxStartDate"] as? JsonPrimitive)?.contentOrNull?.let(::date)
                json(result(programs.filter { it.channelId in wanted && (minEnd == null || it.end >= minEnd) && (maxStart == null || it.start <= maxStart) }.sortedBy { it.start }.map(::programJson)))
            }
            path == "/LiveTv/Programs/Recommended" -> {
                val at = now()
                val limit = text("limit")?.toInt() ?: 100
                json(
                    result(
                        programs.asSequence()
                            .filter { flag("isAiring") != true || (it.start <= at && it.end > at) }
                            .filter { flag("hasAired") != false || it.end > at }
                            .filter { p -> listOf("isMovie" to p.movie, "isSeries" to p.series, "isSports" to p.sports, "isNews" to p.news, "isKids" to p.kids).all { (name, value) -> flag(name) == null || flag(name) == value } }
                            .sortedBy { it.start }.take(limit).map(::programJson).toList(),
                    ),
                )
            }
            path == "/LiveTv/Recordings" -> json(result(recordings.mapNotNull(item)))
            path == "/LiveTv/Timers/Defaults" -> {
                val program = programs.firstOrNull { it.id == text("programId")?.replace("-", "") } ?: return status(404)
                json(defaults(program))
            }
            path == "/LiveTv/Timers" && method == "GET" -> json(result(timers.values.toList()))
            path == "/LiveTv/Timers" -> {
                val dto = parse(body())
                val timer = "t${counter.incrementAndGet()}"
                timers[timer] = JsonObject(dto + mapOf("Id" to JsonPrimitive(timer), "Status" to JsonPrimitive(if (date(dto.text("StartDate")!!) <= now()) "InProgress" else "New")))
                status(204)
            }
            path == "/LiveTv/SeriesTimers" && method == "GET" -> json(result(seriesTimers.values.toList()))
            path == "/LiveTv/SeriesTimers" -> {
                val dto = parse(body())
                val series = "s${counter.incrementAndGet()}"
                seriesTimers[series] = JsonObject(dto + mapOf("Id" to JsonPrimitive(series)))
                // Jellyfin plans every episode the guide knows.
                val name = dto.text("Name")
                programs.filter { it.series && it.name == name && it.end > now() && (dto.text("RecordAnyChannel") == "true" || it.channelId == dto.text("ChannelId")?.replace("-", "")) }.forEach { program ->
                    val timer = "t${counter.incrementAndGet()}"
                    timers[timer] = JsonObject(defaults(program) + mapOf("Id" to JsonPrimitive(timer), "Status" to JsonPrimitive("New"), "SeriesTimerId" to JsonPrimitive(series)))
                }
                status(204)
            }
            path.startsWith("/LiveTv/SeriesTimers/") && method == "POST" -> {
                if (!seriesTimers.containsKey(id)) return status(404)
                seriesTimers[id] = parse(body())
                status(204)
            }
            path.startsWith("/LiveTv/SeriesTimers/") && method == "DELETE" -> {
                seriesTimers.remove(id) ?: return status(404)
                timers.entries.removeIf { it.value.text("SeriesTimerId") == id }
                status(204)
            }
            path.startsWith("/LiveTv/Timers/") && method == "DELETE" -> if (timers.remove(id) != null) status(204) else status(404)
            else -> status(404)
        }
    }

    /** `POST /Items/{channel}/PlaybackInfo` with `AutoOpenLiveStream`: takes a tuner and answers the opened source. */
    fun playbackInfo(channelId: String, body: String): String {
        val channel = channel(channelId)!!
        if (openDelayMs > 0) Thread.sleep(openDelayMs)
        val dto = parse(body)
        if (tuners?.let { open.size >= it } == true) return """{"MediaSources":[],"ErrorCode":"RateLimitExceeded"}"""
        val stream = "live_${counter.incrementAndGet()}"
        open[stream] = channel.id
        mostOpen = maxOf(mostOpen, open.size)
        val direct = dto.text("EnableDirectPlay") != "false"
        val session = "ps$stream"
        val source = buildJsonObject {
            put("Protocol", "Http"); put("Id", "m${channel.id.drop(1)}"); put("Type", "Default"); put("Container", "ts"); put("Name", channel.name)
            put("IsRemote", true); put("SupportsTranscoding", true); put("SupportsDirectStream", false); put("SupportsDirectPlay", direct)
            put("IsInfiniteStream", true); put("RequiresOpening", true); put("RequiresClosing", true); put("LiveStreamId", stream)
            put("RequiresLooping", false); put("SupportsProbing", true); put("ReadAtNativeFramerate", false); put("IgnoreDts", true); put("IgnoreIndex", false); put("GenPtsInput", true)
            put("Bitrate", 6_000_000); put("DefaultAudioStreamIndex", 1); put("HasSegments", false); put("UseMostCompatibleTranscodingProfile", false)
            if (!direct) put("TranscodingUrl", "/videos/${channel.id}/live.m3u8?MediaSourceId=m${channel.id.drop(1)}&VideoCodec=h264&AudioCodec=aac&SegmentContainer=ts&PlaySessionId=$session&LiveStreamId=$stream&TranscodeReasons=DirectPlayError&api_key=leaked-token-in-url")
            put("TranscodingSubProtocol", if (direct) "http" else "hls")
            putJsonArray("MediaAttachments") {}; putJsonArray("Formats") {}
            putJsonArray("MediaStreams") {
                if (!channel.radio) add(streamJson("Video", 0, "h264", mapOf("Width" to JsonPrimitive(1280), "Height" to JsonPrimitive(720))))
                add(streamJson("Audio", 1, "aac", mapOf("Language" to JsonPrimitive("deu"), "Channels" to JsonPrimitive(2))))
                add(streamJson("Audio", 2, "aac", mapOf("Language" to JsonPrimitive("eng"), "Channels" to JsonPrimitive(2))))
            }
        }
        return buildJsonObject { putJsonArray("MediaSources") { add(source) }; put("PlaySessionId", session) }.toString()
    }

    /** `/Videos/{channel}/stream`: only while the stream is open, like Jellyfin. */
    fun stream(url: HttpUrl): MockResponse {
        val id = url.queryParameterNames.firstOrNull { it.equals("liveStreamId", true) }?.let(url::queryParameter)
        if (id == null || !open.containsKey(id)) return status(404)
        return MockResponse.Builder().code(200).addHeader("Content-Type", "video/mp2t").body(Buffer().write(media)).build()
    }

    /** The stop report, or `POST /LiveStreams/Close`, gives the tuner back. */
    fun close(liveStreamId: String?) {
        if (liveStreamId != null) open.remove(liveStreamId)
    }

    fun channelJson(channel: Channel, withProgram: Boolean = false): JsonObject = buildJsonObject {
        put("Name", channel.name); put("ServerId", serverId); put("Id", channel.id); put("Type", "LiveTvChannel"); put("IsFolder", false)
        put("Number", channel.number); put("ChannelNumber", channel.number); put("ChannelType", if (channel.radio) "Radio" else "TV"); put("MediaType", if (channel.radio) "Audio" else "Video")
        putJsonObject("ImageTags") { if (channel.logo) put("Primary", "ch${channel.number}") }
        putJsonArray("BackdropImageTags") {}
        putJsonObject("UserData") { put("PlaybackPositionTicks", 0); put("PlayCount", 0); put("IsFavorite", channel.id in favorites); put("Played", false); put("Key", channel.id); put("ItemId", channel.id) }
        val at = now()
        if (withProgram) programs.firstOrNull { it.channelId == channel.id && it.start <= at && it.end > at }?.let { put("CurrentProgram", programJson(it)) }
    }

    private fun programJson(program: Program): JsonObject = buildJsonObject {
        put("Name", program.name); put("ServerId", serverId); put("Id", program.id); put("Type", "LiveTvProgram"); put("IsFolder", false); put("MediaType", "Unknown")
        put("ChannelId", program.channelId); put("ChannelName", channel(program.channelId)?.name); put("StartDate", program.start.toString()); put("EndDate", program.end.toString())
        program.episodeTitle?.let { put("EpisodeTitle", it) }
        program.season?.let { put("ParentIndexNumber", it) }
        program.episode?.let { put("IndexNumber", it) }
        program.overview?.let { put("Overview", it) }
        put("RunTimeTicks", (program.end.epochSecond - program.start.epochSecond) * 10_000_000)
        // Like Jellyfin, only what is true.
        if (program.movie) put("IsMovie", true)
        if (program.series) put("IsSeries", true)
        if (program.sports) put("IsSports", true)
        if (program.news) put("IsNews", true)
        if (program.kids) put("IsKids", true)
        if (program.live) put("IsLive", true)
        val timer = timers.entries.firstOrNull { it.value.text("ProgramId")?.replace("-", "") == program.id }
        timer?.let { put("TimerId", it.key); it.value.text("SeriesTimerId")?.let { series -> put("SeriesTimerId", series) } }
        putJsonObject("ImageTags") { put("Primary", "pr${program.id.takeLast(4)}") }
        putJsonArray("BackdropImageTags") {}
    }

    private fun defaults(program: Program): JsonObject = buildJsonObject {
        put("Type", "SeriesTimer"); put("ServerId", serverId); put("ChannelId", program.channelId); put("ChannelName", channel(program.channelId)?.name)
        put("ExternalChannelId", "x${program.channelId}"); put("ProgramId", program.id); put("ExternalProgramId", "x${program.id}"); put("Name", program.name)
        put("StartDate", program.start.toString()); put("EndDate", program.end.toString()); put("ServiceName", "Emby"); put("Priority", 0)
        put("PrePaddingSeconds", 60); put("PostPaddingSeconds", 120); put("IsPrePaddingRequired", false); put("IsPostPaddingRequired", false); put("KeepUntil", "UntilDeleted")
        put("RecordAnyTime", true); put("SkipEpisodesInLibrary", true); put("RecordAnyChannel", false); put("KeepUpTo", 0); put("RecordNewOnly", true)
        putJsonArray("Days") { listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday").forEach { add(JsonPrimitive(it)) } }
        put("DayPattern", "Daily")
    }

    private fun streamJson(type: String, index: Int, codec: String, more: Map<String, JsonElement>) = JsonObject(
        mapOf("Type" to JsonPrimitive(type), "Index" to JsonPrimitive(index), "Codec" to JsonPrimitive(codec), "VideoRange" to JsonPrimitive(if (type == "Video") "SDR" else "Unknown"), "VideoRangeType" to JsonPrimitive(if (type == "Video") "SDR" else "Unknown"), "AudioSpatialFormat" to JsonPrimitive("None"), "IsDefault" to JsonPrimitive(index < 2), "Level" to JsonPrimitive(0)) +
            listOf("IsInterlaced", "IsForced", "IsHearingImpaired", "IsOriginal", "IsExternal", "IsTextSubtitleStream", "SupportsExternalStream").associateWith { JsonPrimitive(false) } + more,
    )

    private fun result(items: List<JsonElement>) = buildJsonObject { put("Items", JsonArray(items)); put("TotalRecordCount", items.size); put("StartIndex", 0) }
    private fun json(value: JsonElement) = MockResponse.Builder().code(200).addHeader("Content-Type", "application/json; charset=utf-8").body(value.toString()).build()
    private fun status(code: Int) = MockResponse.Builder().code(code).build()
    private fun parse(text: String): JsonObject = runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrDefault(JsonObject(emptyMap()))
    private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull
    private fun date(text: String): Instant = Instant.parse(if (text.endsWith("Z")) text else text.substringBefore('+') + "Z")

    private companion object {
        val LENGTHS = listOf(30, 60, 45, 90, 15, 120, 30, 75)
        val TITLES = listOf(
            listOf("Der lange Sommer", "Nacht am Hafen", "Das Haus im Moor"),
            listOf("Stille See", "Die Kommissarin"),
            listOf("Handball live", "Sportschau"),
            listOf("Nachrichten", "Wetter und Verkehr"),
            listOf("Die kleine Eule", "Tierklinik"),
        )
    }
}
