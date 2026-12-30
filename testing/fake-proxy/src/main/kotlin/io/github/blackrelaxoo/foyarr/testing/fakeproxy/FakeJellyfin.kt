package io.github.blackrelaxoo.foyarr.testing.fakeproxy

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest

/**
 * Enough of a Jellyfin 12 server for the app's flows: public info, sign-in by password and Quick
 * Connect, sign-out, libraries with films, series, seasons, episodes, collections and people,
 * per-user data (positions, played, favourites, last played), item queries with filters and
 * sorting, details, similar items, trailers and extras, media segments, trickplay, subtitles,
 * PlaybackInfo, streams and playback reports. Like Jellyfin 12, it rejects tokens in URLs.
 *
 * Everything is in memory and per instance. [generate] fills it with a library of any size.
 */
class FakeJellyfin(var version: String = "12.4.0") {
    /** The WebSocket: remote control from the dashboard and other apps. */
    val remote = FakeRemote()

    /** SyncPlay groups. */
    val syncPlay: FakeSyncPlay = FakeSyncPlay(
        remote,
        nameOf = { id -> users.firstOrNull { it.id == id }?.name ?: id },
        visible = { user, item -> shownTo(user).any { it.id == item } || music?.tracks.orEmpty().any { it.id == item } },
        lengthTicks = { id -> items.firstOrNull { it.id == id }?.runTimeTicks ?: 0 },
    )

    data class User(
        val id: String,
        val name: String,
        val password: String,
        val hasImage: Boolean = false,
        /** May change the own settings and picture (Jellyfin's policy "EnableUserPreferenceAccess"). */
        val ownSettings: Boolean = true,
        val audioLanguage: String = "",
        val subtitleLanguage: String = "",
        val subtitleMode: String = "Default",
        val admin: Boolean = false,
        /** May search and download subtitles (Jellyfin's policy "Allow subtitle management"). */
        val subtitles: Boolean = false,
        /** Jellyfin's parental control: titles rated for older people, and those without a rating, do not exist for this user. */
        val maxAge: Int? = null,
    )

    data class Library(val id: String, val name: String, val collectionType: String?)
    data class Credit(val personId: String, val name: String, val type: String, val role: String? = null)
    data class Track(
        val type: String,
        val codec: String,
        val language: String? = null,
        val title: String? = null,
        val channels: Int? = null,
        val isDefault: Boolean = false,
        val isForced: Boolean = false,
        val external: Boolean = false,
    )
    data class Segment(val type: String, val startTicks: Long, val endTicks: Long)
    data class Chapter(val name: String, val startTicks: Long)
    data class Version(val id: String, val name: String, val width: Int, val height: Int, val videoCodec: String, val videoRange: String = "SDR")

    /** One item of the library. Films and episodes are videos; series, seasons and collections are folders. */
    data class Item(
        val id: String,
        val name: String,
        val type: String = "Movie",
        val runTimeTicks: Long = 0,
        val videoCodec: String = "h264",
        val width: Int = 1920,
        val height: Int = 1080,
        val videoRange: String = "SDR",
        val bitrate: Int = 8_000_000,
        val year: Int? = null,
        val dateCreated: Instant = Instant.parse("2026-01-01T00:00:00Z"),
        val genres: List<String> = emptyList(),
        val tags: List<String> = emptyList(),
        val communityRating: Float? = null,
        val criticRating: Float? = null,
        val officialRating: String? = null,
        val overview: String? = null,
        val people: List<Credit> = emptyList(),
        val libraryId: String? = null,
        val seriesId: String? = null,
        val seasonId: String? = null,
        val seasonNumber: Int? = null,
        val episodeNumber: Int? = null,
        val seriesStatus: String? = null,
        /** Items in a collection (box set). */
        val children: List<String> = emptyList(),
        val images: Set<String> = setOf("Primary", "Backdrop", "Logo", "Thumb"),
        val audio: List<Track> = listOf(Track("Audio", "aac", "eng", channels = 2, isDefault = true)),
        val subtitles: List<Track> = emptyList(),
        val chapters: List<Chapter> = emptyList(),
        val segments: List<Segment> = emptyList(),
        val trickplay: Boolean = false,
        val localTrailers: List<String> = emptyList(),
        val extras: List<String> = emptyList(),
        val versions: List<Version> = emptyList(),
        /** "Trailer", "BehindTheScenes", … for items that are extras of another item. */
        val extraType: String? = null,
        /** An episode Jellyfin knows of but has no file for. */
        val missing: Boolean = false,
        /** Release date; without it, 1 June of [year]. */
        val premiere: Instant? = null,
        /** Production countries ("South Korea"). */
        val countries: List<String> = emptyList(),
        /** TMDB's number, in Jellyfin's ProviderIds. */
        val tmdb: Int? = null,
        /** Trailers on the web (name to address), Jellyfin's RemoteTrailers. */
        val onlineTrailers: List<Pair<String, String>> = emptyList(),
        /** Users who may delete this item (Jellyfin's CanDelete). */
        val deletableBy: Set<String> = emptySet(),
        /** Playlists: the owner's user id and who else may add to it. */
        val owner: String? = null,
        val editors: Set<String> = emptySet(),
        /** Photos and photo albums: the album they are in; null directly in the library. */
        val albumId: String? = null,
    ) {
        val isVideo: Boolean get() = type == "Movie" || type == "Episode" || type == "Video" || type == "Trailer"
        val isFolder: Boolean get() = !isVideo && type != "Photo"
    }

    data class UserData(
        val positionTicks: Long = 0,
        val played: Boolean = false,
        val playCount: Int = 0,
        val favorite: Boolean = false,
        val lastPlayed: Instant? = null,
        /** Thumbs up or down; Jellyfin stores it as a rating of 10 or 1. */
        val likes: Boolean? = null,
        /** The subtitle reported last; Jellyfin starts with it next time ("RememberSubtitleSelections", on by default). */
        val subtitleIndex: Int? = null,
    )

    /** One "started playing" entry of the activity log. */
    data class PlaybackLog(val itemId: String, val userId: String, val date: Instant)

    /** Jellyfin's activity log of playback starts (admins only). */
    val activityLog: MutableList<PlaybackLog> = CopyOnWriteArrayList()

    /** Open sessions as Jellyfin's `/Sessions` lists them: user id and the JSON of the session. */
    val sessions: MutableList<Pair<String, String>> = CopyOnWriteArrayList()

    /** Live TV; null on a server without tuners. */
    @Volatile var liveTv: FakeLiveTv? = null

    /** Music; null on a server without a music library. */
    @Volatile var music: FakeMusic? = null

    data class Report(val kind: String, val userId: String, val body: String)

    val serverId = "f0b3381645f04afb9a0e392e74b6a1b0"
    val users = CopyOnWriteArrayList(
        listOf(
            User("4a1c1f5e8b2d4c7e9f0a1b2c3d4e5f60", "demo", ""),
            User("7b2d2e6f9c3e4d8fa01b2c3d4e5f6071", "alex", "secret", hasImage = true),
        ),
    )
    val libraries = CopyOnWriteArrayList(
        listOf(
            Library(FILMS_LIBRARY, "Filme", "movies"),
            Library(SERIES_LIBRARY, "Serien", "tvshows"),
        ),
    )

    /** Every item. [films] is the same list, kept for the tests of milestone 1. */
    val items: MutableList<Item> = CopyOnWriteArrayList(
        listOf(
            Item("a1000000000000000000000000000001", "Perihel", runTimeTicks = 37_800_000_000, year = 2025, genres = listOf("Science Fiction"), libraryId = FILMS_LIBRARY, communityRating = 7.9f),
            Item("a1000000000000000000000000000002", "Nordlicht", runTimeTicks = 54_000_000_000, videoCodec = "hevc", width = 3840, height = 2160, year = 2023, genres = listOf("Drama"), libraryId = FILMS_LIBRARY, communityRating = 7.1f),
        ),
    )
    val films: MutableList<Item> get() = items

    private val tokens = ConcurrentHashMap<String, String>() // token -> userId
    private val userData = ConcurrentHashMap<String, UserData>() // userId/itemId
    private val quickConnect = ConcurrentHashMap<String, Pair<String, String?>>() // secret -> (code, approved userId)
    val reports = CopyOnWriteArrayList<Report>()

    /** Real media files by item name, for playback on a device; other items stream a few placeholder bytes. */
    val media = ConcurrentHashMap<String, ByteArray>()

    /**
     * What an intro plugin (Cinema mode, Local intros) would return for a film, by item id:
     * `GET /Items/{id}/Intros` gives these items. Without a plugin Jellyfin answers an empty list.
     */
    val intros = ConcurrentHashMap<String, List<String>>()

    /** HLS files by name (`main.m3u8`, `seg0.ts`), served for every transcoded item, for playback on a device. */
    val hls = ConcurrentHashMap<String, ByteArray>()

    /** Birth dates of people by id, as "1970-05-01". */
    val birthDates = ConcurrentHashMap<String, String>()

    /** Subtitle files by "itemId/streamIndex"; others get a small generated SRT. */
    val subtitleFiles = ConcurrentHashMap<String, String>()

    /** Last stream URLs requested, path and query, to check that no token is in them. */
    val streamRequests = CopyOnWriteArrayList<String>()

    /** Every API request path, in order, for tests that count requests. */
    val requests = CopyOnWriteArrayList<String>()

    /** Documents apps uploaded to `/ClientLog/Document`, in order. */
    val documents = CopyOnWriteArrayList<String>()

    /** "Allow client log upload" in the dashboard; off: 403, like Jellyfin. */
    @Volatile var allowClientLogs: Boolean = true

    /** Pictures by item id, for screenshots; the others are one empty pixel. */
    @Volatile var pictures: (String) -> ByteArray? = { null }
    /** Pictures users chose themselves, with how often they did; by user id. */
    val userPictures = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, ByteArray>>()

    /** The Logo of an item as a picture; without one the server has none (404). */
    @Volatile var logos: (String) -> ByteArray? = { null }

    /** Every answer waits this long (a slow server). */
    @Volatile var delayMs: Long = 0

    /** Subtitle providers of the server (a plugin); none by default, as in a fresh Jellyfin. */
    val subtitleProviders = CopyOnWriteArrayList<String>()

    /** What the providers find: language to (id, name, exact match, downloads). */
    data class RemoteSubtitle(val id: String, val name: String, val exact: Boolean = false, val downloads: Int = 0, val machine: Boolean = false)
    val remoteSubtitles = ConcurrentHashMap<String, List<RemoteSubtitle>>()

    /** False: a server older than Jellyfin 12, which cannot name the collections of a title. */
    @Volatile var knowsCollectionsOfItem: Boolean = true

    /** Answers 503 to everything except images (a server that went away). */
    @Volatile var unreachable: Boolean = false

    /** The plugin Foyarr Companion, if it is installed. */
    @Volatile var companion: FakeCompanion? = null

    /** Paths that answer 500 (one kind of request broken on the server). */
    @Volatile var failingPaths: Set<String> = emptySet()

    /** The clock for "last played" dates. */
    @Volatile var now: () -> Instant = { Instant.now() }

    fun user(name: String) = users.first { it.name == name }
    fun item(name: String) = items.first { it.name == name }

    /** Only where they are asked for in a list; always for a single item. */
    private fun providerIds(item: Item): Map<String, JsonObject> =
        if (item.tmdb == null) emptyMap() else mapOf("ProviderIds" to buildJsonObject { put("Imdb", "tt${item.tmdb}"); put("Tmdb", item.tmdb.toString()) })
    fun itemById(id: String) = shown.firstOrNull { it.id == id.replace("-", "") }

    private val musicAnswer = ThreadLocal<MockResponse>()

    /** Who sent the request this thread answers. */
    private val asking = ThreadLocal<String?>()

    /** The items the asking user may see. */
    private val shown: List<Item> get() = shownTo(asking.get())

    private fun shownTo(userId: String?): List<Item> {
        val max = users.firstOrNull { it.id == userId }?.maxAge ?: return items
        fun allowed(item: Item) = item.type == "BoxSet" || item.officialRating?.let(::ratingAge)?.let { it <= max } == true
        return items.filter { item -> allowed(item) && (item.seriesId?.let { id -> items.firstOrNull { it.id == id } }?.let(::allowed) ?: true) }
    }

    fun data(userName: String, itemName: String): UserData = userData["${user(userName).id}/${item(itemName).id}"] ?: UserData()

    fun setData(userName: String, itemName: String, change: (UserData) -> UserData) {
        val key = "${user(userName).id}/${item(itemName).id}"
        userData[key] = change(userData[key] ?: UserData())
    }

    /** Sets a resume position, as if the user had watched before. */
    fun setPosition(userName: String, filmName: String, ticks: Long, at: Instant = now()) =
        setData(userName, filmName) { it.copy(positionTicks = ticks, lastPlayed = at) }

    fun position(userName: String, filmName: String): Long = data(userName, filmName).positionTicks

    /** Approves a pending Quick Connect code for [userName], as the person would in another Jellyfin app. */
    fun approveQuickConnect(code: String, userName: String) {
        val entry = quickConnect.entries.first { it.value.first == code }
        entry.setValue(code to user(userName).id)
    }

    fun isTokenValid(token: String) = tokens.containsKey(token)

    /** A valid access token for [userName], as after a sign-in. */
    fun issueToken(userName: String): String = UUID.randomUUID().toString().replace("-", "").also { tokens[it] = user(userName).id }

    /** A library "Fotos" with two albums of [each] photos, and two photos beside them. */
    fun addPhotos(each: Int = 4) {
        libraries += Library(PHOTO_LIBRARY, "Fotos", "homevideos")
        listOf("Lake in Summer", "City at Night").forEachIndexed { a, name ->
            val album = Item(newId("9"), name, "PhotoAlbum", libraryId = PHOTO_LIBRARY, images = setOf("Primary"))
            items += album
            repeat(each) { n ->
                items += Item(newId("8"), "$name ${n + 1}", "Photo", libraryId = PHOTO_LIBRARY, albumId = album.id, images = setOf("Primary"), premiere = Instant.parse("202${4 + a}-07-0${n + 1}T10:00:00Z"))
            }
        }
        repeat(2) { n -> items += Item(newId("8"), "Garden ${n + 1}", "Photo", libraryId = PHOTO_LIBRARY, images = setOf("Primary"), premiere = Instant.parse("2023-05-0${n + 1}T10:00:00Z")) }
    }

    /** Adds a series with [seasons] seasons of [episodes] episodes each; returns the series. */
    fun addSeries(
        name: String,
        seasons: Int = 2,
        episodes: Int = 5,
        year: Int = 2021,
        genres: List<String> = listOf("Thriller"),
        status: String = "Ended",
        episodeTicks: Long = 29_400_000_000,
        segments: List<Segment> = emptyList(),
        audio: List<Track> = listOf(Track("Audio", "aac", "eng", channels = 2, isDefault = true), Track("Audio", "aac", "ger", channels = 2)),
        subtitles: List<Track> = listOf(Track("Subtitle", "srt", "eng"), Track("Subtitle", "srt", "ger")),
        dateCreated: Instant = Instant.parse("2026-01-01T00:00:00Z"),
    ): Item {
        val seriesId = newId("b")
        val series = Item(seriesId, name, "Series", year = year, genres = genres, libraryId = SERIES_LIBRARY, seriesStatus = status, dateCreated = dateCreated, communityRating = 7.5f, overview = "A series called $name.")
        items += series
        for (s in 1..seasons) {
            val seasonId = newId("c")
            items += Item(seasonId, "Season $s", "Season", seriesId = seriesId, seasonNumber = s, libraryId = SERIES_LIBRARY, year = year + s - 1, dateCreated = dateCreated)
            for (e in 1..episodes) {
                items += Item(
                    newId("d"), "$name $s.$e", "Episode", runTimeTicks = episodeTicks, seriesId = seriesId, seasonId = seasonId, seasonNumber = s,
                    episodeNumber = e, libraryId = SERIES_LIBRARY, year = year + s - 1, overview = "Episode $e of season $s, with a twist.",
                    segments = segments, audio = audio, subtitles = subtitles, dateCreated = dateCreated.plusSeconds((s * 100L + e)), genres = genres,
                )
            }
        }
        return series
    }

    fun episodes(seriesName: String): List<Item> {
        val series = item(seriesName)
        return shown.filter { it.type == "Episode" && it.seriesId == series.id }.sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
    }

    /**
     * Replaces the library with [films] films and [series] series (each with one or two seasons),
     * spread over genres, decades, people, ratings and dates, all from [seed]. With [longTitles]
     * every fifth title is a very long German one; with [missingArt] every seventh has no images.
     */
    fun generate(films: Int, series: Int = 0, seed: Long = 1, longTitles: Boolean = false, missingArt: Boolean = false) {
        items.clear()
        userData.clear()
        val random = java.util.Random(seed)
        val people = (1..60).map { Credit(newId("e"), PEOPLE[it % PEOPLE.size] + " " + (it / PEOPLE.size + 1), if (it % 6 == 0) "Director" else "Actor") }
        for (i in 1..films) {
            val genres = listOf(GENRES[random.nextInt(GENRES.size)], GENRES[random.nextInt(GENRES.size)]).distinct()
            val year = 1960 + random.nextInt(66)
            val name = when {
                longTitles && i % 5 == 0 -> "Die außergewöhnlich lange Geschichte vom Leuchtturmwärter und seiner Tochter, Teil $i"
                else -> "${WORDS[random.nextInt(WORDS.size)]} ${WORDS[random.nextInt(WORDS.size)]} $i"
            }
            val cast = (0 until 4).map { people[random.nextInt(people.size)] }.distinct() + people[(i % 10) * 6]
            items += Item(
                id = "f" + i.toString().padStart(31, '0'),
                name = name,
                runTimeTicks = (75 + random.nextInt(90)) * 60L * 10_000_000,
                year = year,
                genres = genres,
                tags = if (random.nextInt(9) == 0) listOf("christmas") else if (random.nextInt(9) == 0) listOf("halloween") else emptyList(),
                communityRating = (40 + random.nextInt(50)) / 10f,
                officialRating = listOf("FSK-0", "FSK-6", "FSK-12", "FSK-16")[random.nextInt(4)],
                overview = "Overview of $name.",
                people = cast,
                libraryId = FILMS_LIBRARY,
                width = if (i % 4 == 0) 3840 else 1920,
                height = if (i % 4 == 0) 2160 else 1080,
                videoRange = if (i % 8 == 0) "DOVI" else if (i % 4 == 0) "HDR10" else "SDR",
                dateCreated = Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i * 3_600L),
                images = if (missingArt && i % 7 == 0) emptySet() else setOf("Primary", "Backdrop", "Logo", "Thumb"),
            )
        }
        for (i in 1..series) {
            addSeries("Serie $i", seasons = 1 + i % 2, episodes = 4, year = 1990 + i % 35, genres = listOf(GENRES[i % GENRES.size]), dateCreated = Instant.parse("2026-01-01T00:00:00Z").plusSeconds(i * 7_200L))
        }
        for (i in 1..films / 100) {
            addCollection("Sammlung $i", (0 until 8).map { "f" + (i * 100 - it).toString().padStart(31, '0') })
        }
    }

    /** A collection (box set) of the items with [memberIds]. */
    fun addCollection(name: String, memberIds: List<String>): Item =
        Item(newId("b"), name, type = "BoxSet", children = memberIds, libraryId = FILMS_LIBRARY).also { items += it }

    fun handle(request: RecordedRequest): MockResponse {
        if (delayMs > 0) Thread.sleep(delayMs)
        val url = request.url
        if (url.queryParameterNames.any { it.equals("api_key", true) || it.equals("ApiKey", true) }) {
            return status(401) // Jellyfin 12: legacy token-in-URL auth is disabled by default
        }
        val path = url.encodedPath
        requests += path
        // Images need no token, like in Jellyfin.
        if (path.matches(Regex("/Items/[^/]+/Images/.+")) || path.matches(Regex("/Users/[^/]+/Images/Primary"))) {
            val id = path.split('/')[2]
            if (path.startsWith("/Users/")) userPictures[id]?.let { return MockResponse.Builder().code(200).addHeader("Content-Type", "image/png").body(okio.Buffer().write(it.second)).build() }
            val picture = if (path.endsWith("/Images/Logo")) logos(id) ?: return status(404) else pictures(id) ?: PNG
            return MockResponse.Builder().code(200).addHeader("Content-Type", "image/png").body(okio.Buffer().write(picture)).build()
        }
        if (unreachable) return status(503)
        if (path in failingPaths) return status(500)
        val token = Regex("""Token="([^"]+)"""").find(request.headers["Authorization"].orEmpty())?.groupValues?.get(1)
        val userId = token?.let(tokens::get)
        asking.set(userId)
        val q = Query(url)
        val body by lazy { request.body?.utf8().orEmpty() }
        return when {
            path == "/System/Info/Public" -> json(publicInfo())
            path == "/Users/AuthenticateByName" && request.method == "POST" -> {
                val dto = parse(body)
                val name = dto.string("Username")
                val pw = dto.string("Pw").orEmpty()
                val user = users.firstOrNull { it.name.equals(name, true) && it.password == pw } ?: return status(401)
                json(authResult(user))
            }
            path == "/QuickConnect/Enabled" -> json("true")
            path == "/QuickConnect/Initiate" -> {
                val secret = UUID.randomUUID().toString().replace("-", "")
                val code = (100000..999999).random().toString()
                quickConnect[secret] = code to null
                json(quickConnectResult(secret, code, false))
            }
            path == "/QuickConnect/Connect" -> {
                val secret = q["secret"]
                val entry = secret?.let(quickConnect::get) ?: return status(404)
                json(quickConnectResult(secret, entry.first, entry.second != null))
            }
            path == "/Users/AuthenticateWithQuickConnect" -> {
                val secret = parse(body).string("Secret")
                val approved = secret?.let(quickConnect::get)?.second ?: return status(400)
                quickConnect.remove(secret)
                json(authResult(users.first { it.id == approved }))
            }
            // The plugin Foyarr Companion; without it Jellyfin has nothing there.
            path.startsWith("/FoyarrCompanion/") -> companion?.handle(request, userId) ?: status(404)
            userId == null -> status(401)
            // Jellyfin shows admins every session, everyone else only their own.
            path == "/Sessions" -> json("[" + sessions.filter { users.first { user -> user.id == userId }.admin || it.first == userId }.joinToString(",") { it.second } + "]")
            path == "/socket" -> remote.upgrade(request, userId)
            path == "/GetUtcTime" -> json(syncPlay.time())
            path.startsWith("/SyncPlay/") -> {
                val (code, answer) = syncPlay.handle(userId, request.method, path.removePrefix("/SyncPlay/"), if (request.method == "POST") parse(body) else JsonObject(emptyMap()))
                if (answer == null) status(code) else json(answer)
            }
            path == "/Sessions/Capabilities/Full" && request.method == "POST" -> {
                if (userId == null) return status(401)
                remote.capabilities += userId to body
                status(204)
            }
            path == "/Sessions/Logout" -> {
                tokens.remove(token)
                status(204)
            }
            // As Jellyfin 12.4 answered: Base64 text or an error 500, and 403 for others and without the right.
            path == "/UserImage" && request.method == "POST" -> {
                val id = url.queryParameter("userId").orEmpty().replace("-", "")
                val user = users.firstOrNull { it.id == userId } ?: return status(401)
                if ((id != user.id && !user.admin) || !user.ownSettings) return status(403)
                val picture = runCatching { java.util.Base64.getDecoder().decode(body) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return status(500)
                if (request.headers["Content-Type"] != "image/png") return status(400)
                userPictures[id] = (userPictures[id]?.first ?: 0) + 1 to picture
                users.replaceAll { if (it.id == id) it.copy(hasImage = true) else it }
                status(204)
            }
            path == "/Users/Me" -> json(userDto(users.first { it.id == userId }).toString())
            path == "/UserViews" -> {
                val live = if (userId in liveTv?.enabledUsers.orEmpty()) listOf(Library("11000000000000000000000000000001", "Live-TV", "livetv")) else emptyList()
                val songs = if (music != null) listOf(Library(FakeMusic.LIBRARY, "Musik", "music")) else emptyList()
                val all = libraries + songs + live
                json(result(all.map { libraryJson(it) }, 0, all.size))
            }
            // Images, sign-in and reports are the same for everything; the rest of music has its own answers.
            music?.handle(request.method, url, userId)?.also { musicAnswer.set(it) } != null -> musicAnswer.get()!!
            path.startsWith("/LiveTv/") -> (liveTv ?: FakeLiveTv(serverId)).handle(request.method, url, userId, { body }) { id -> itemById(id)?.let { itemJson(it, userId) } } ?: status(404)
            path == "/LiveStreams/Close" -> {
                liveTv?.close(q["liveStreamId"])
                status(204)
            }
            path == "/Items" -> json(queryItems(userId, q))
            path == "/Items/Filters" -> {
                // Like Jellyfin: the tags (and genres) of the items under the parent, of the given kinds.
                val types = q.list("includeItemTypes")
                val parent = q["parentId"]?.replace("-", "")
                val scope = shown.filter { (types.isEmpty() || it.type in types) && (parent == null || it.libraryId == parent) }
                json(buildJsonObject {
                    putJsonArray("Genres") { scope.flatMap { it.genres }.distinct().sorted().forEach { add(JsonPrimitive(it)) } }
                    putJsonArray("Tags") { scope.flatMap { it.tags }.distinct().sorted().forEach { add(JsonPrimitive(it)) } }
                    putJsonArray("OfficialRatings") { scope.mapNotNull { it.officialRating }.distinct().sorted().forEach { add(JsonPrimitive(it)) } }
                    putJsonArray("Years") { scope.mapNotNull { it.year }.distinct().sorted().forEach { add(JsonPrimitive(it)) } }
                }.toString())
            }
            path == "/System/ActivityLog/Entries" -> {
                if (users.firstOrNull { it.id == userId }?.admin != true) return status(403)
                val since = q["minDate"]?.let(::parseDate) ?: Instant.EPOCH
                val type = q["type"]
                val entries = activityLog.filter { !it.date.isBefore(since) && (type == null || type == "VideoPlayback") }
                json(result(entries.mapIndexed { i, e ->
                    buildJsonObject {
                        put("Id", i + 1); put("Name", "Someone started playing"); put("Type", "VideoPlayback"); put("ItemId", e.itemId)
                        put("Date", e.date.toString()); put("UserId", e.userId); put("Severity", "Information")
                    }
                }, 0, entries.size))
            }
            path.matches(Regex("/UserItems/[^/]+/Rating")) -> {
                val item = itemById(path.split('/')[2]) ?: return status(404)
                updateData(userId, item.id) { it.copy(likes = if (request.method == "DELETE") null else q.bool("likes")) }
                json(userDataJson(userId, item).toString())
            }
            path == "/UserItems/Resume" -> json(resume(userId, q))
            path == "/Shows/NextUp" -> json(nextUp(userId, q))
            path == "/Items/Latest" -> json(latest(userId, q))
            path == "/Genres" -> json(genres(q))
            path == "/Persons" -> json(persons(q))
            // As Jellyfin: every episode from yesterday (UTC) on, with and without a file, by date.
            path == "/Shows/Upcoming" -> json(
                result(
                    shown.filter { it.type == "Episode" && it.premiere?.isBefore(LocalDate.now(ZoneOffset.UTC).minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()) == false }
                        .sortedBy { it.premiere }.take(q["limit"]?.toIntOrNull() ?: Int.MAX_VALUE).map { itemJson(it, userId) },
                    0, null,
                ),
            )
            path.matches(Regex("/Shows/[^/]+/Seasons")) -> {
                val seriesId = path.split('/')[2].replace("-", "")
                json(result(shown.filter { it.type == "Season" && it.seriesId == seriesId }.sortedBy { it.seasonNumber }.map { itemJson(it, userId) }, 0, null))
            }
            path.matches(Regex("/Shows/[^/]+/Episodes")) -> {
                val seriesId = path.split('/')[2].replace("-", "")
                val seasonId = q["seasonId"]?.replace("-", "")
                var list = shown.filter { it.type == "Episode" && it.seriesId == seriesId && (seasonId == null || it.seasonId == seasonId) }
                    .filter { q["isMissing"] != "false" || !it.missing }
                    .sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
                q["startItemId"]?.replace("-", "")?.let { start -> list = list.dropWhile { it.id != start } }
                q["adjacentTo"]?.replace("-", "")?.let { id ->
                    val at = list.indexOfFirst { it.id == id }
                    list = if (at < 0) emptyList() else list.subList(maxOf(at - 1, 0), minOf(at + 2, list.size))
                }
                q["limit"]?.toIntOrNull()?.let { list = list.take(it) }
                json(result(list.map { itemJson(it, userId) }, 0, null))
            }
            path.matches(Regex("/Items/[^/]+/Similar")) -> json(similar(userId, path.split('/')[2], q))
            path.matches(Regex("/Items/[^/]+/Intros")) -> json(result(itemById(path.split('/')[2])?.let { intros[it.id] }.orEmpty().mapNotNull(::itemById).map { itemJson(it, userId) }, 0, null))
            path.matches(Regex("/Items/[^/]+/LocalTrailers")) -> json(array(itemById(path.split('/')[2])?.localTrailers.orEmpty().mapNotNull(::itemById).map { itemJson(it, userId) }))
            path.matches(Regex("/Items/[^/]+/SpecialFeatures")) -> json(array(itemById(path.split('/')[2])?.extras.orEmpty().mapNotNull(::itemById).map { itemJson(it, userId) }))
            path.matches(Regex("/Items/[^/]+/Collections")) -> {
                if (!knowsCollectionsOfItem) return status(404)
                val id = path.split('/')[2].replace("-", "")
                val sets = shown.filter { it.type == "BoxSet" && id in it.children }.sortedBy { it.name }
                json(result(sets.map { itemJson(it, userId) }, 0, sets.size))
            }
            path == "/Libraries/AvailableOptions" -> json(
                buildJsonObject {
                    listOf("MetadataSavers", "MetadataReaders", "LyricFetchers", "TypeOptions", "MediaSegmentProviders").forEach { putJsonArray(it) {} }
                    putJsonArray("SubtitleFetchers") { subtitleProviders.forEach { add(buildJsonObject { put("Name", it); put("DefaultEnabled", true) }) } }
                }.toString(),
            )
            path.matches(Regex("/Items/[^/]+/RemoteSearch/Subtitles/[^/]+")) -> {
                val user = users.first { it.id == userId }
                if (!user.admin && !user.subtitles) return status(403)
                val item = itemById(path.split('/')[2]) ?: return status(404)
                val last = path.substringAfterLast('/')
                if (request.method == "POST") {
                    val language = remoteSubtitles.entries.firstOrNull { (_, found) -> found.any { it.id == last } }?.key ?: return status(204)
                    items[items.indexOf(item)] = item.copy(subtitles = item.subtitles + Track("Subtitle", "srt", language, external = true))
                    return status(204)
                }
                json(array(remoteSubtitles[last].orEmpty().map { found ->
                    buildJsonObject {
                        put("Id", found.id); put("Name", found.name); put("ProviderName", subtitleProviders.firstOrNull().orEmpty()); put("Format", "srt")
                        put("ThreeLetterISOLanguageName", last); put("IsHashMatch", found.exact); put("DownloadCount", found.downloads); put("MachineTranslated", found.machine)
                    }
                }))
            }
            path.matches(Regex("/Items/[^/]+/PlaybackInfo")) && liveTv?.channel(path.split('/')[2]) != null -> json(liveTv!!.playbackInfo(path.split('/')[2], body))
            path.matches(Regex("/Items/[^/]+/PlaybackInfo")) -> json(playbackInfo(path.split('/')[2], body))
            path == "/Playlists" && request.method == "POST" -> {
                val dto = parse(body)
                val ids = q.list("ids").ifEmpty { dto.strings("Ids") }.map { it.replace("-", "") }
                val id = "a" + (items.size + 1).toString().padStart(31, '0')
                items += Item(id = id, name = q["name"] ?: dto.string("Name").orEmpty(), type = "Playlist", children = ids, owner = userId, images = emptySet())
                json(buildJsonObject { put("Id", id) }.toString())
            }
            path.matches(Regex("/Playlists/[^/]+/Items")) -> {
                val playlist = itemById(path.split('/')[2]) ?: return status(404)
                if (request.method == "POST") {
                    if (playlist.owner != userId && userId !in playlist.editors) return status(403)
                    val index = items.indexOf(playlist)
                    items[index] = playlist.copy(children = playlist.children + q.list("ids").map { it.replace("-", "") })
                    return status(204)
                }
                json(result(playlist.children.mapNotNull(::itemById).map { itemJson(it, userId) }, 0, playlist.children.size))
            }
            path.matches(Regex("/Playlists/[^/]+/Users/[^/]+")) -> {
                val playlist = itemById(path.split('/')[2]) ?: return status(404)
                when {
                    playlist.owner == userId || userId in playlist.editors -> json(buildJsonObject { put("UserId", userId); put("CanEdit", true) }.toString())
                    else -> status(404)
                }
            }
            path.matches(Regex("/Items/[0-9a-fA-F-]{32,36}")) && request.method == "DELETE" -> {
                val item = itemById(path.split('/')[2]) ?: return status(404)
                if (userId == null || userId !in item.deletableBy) return status(401)
                items.remove(item)
                status(204)
            }
            path.matches(Regex("/Items/[0-9a-fA-F-]{32,36}")) && liveTv?.channel(path.split('/')[2]) != null -> json(liveTv!!.run { channelJson(channel(path.split('/')[2])!!) }.toString())
            path.matches(Regex("/Items/[0-9a-fA-F-]{32,36}")) -> {
                val id = path.split('/')[2].replace("-", "")
                val item = itemById(id)
                if (item == null) {
                    // People are no items here, but Jellyfin answers for them under /Items too.
                    val person = items.flatMap { it.people }.firstOrNull { it.personId == id } ?: return status(404)
                    return json(personItemJson(person, details = true).toString())
                }
                json(JsonObject(itemJson(item, userId, details = true) + providerIds(item)).toString())
            }
            path.matches(Regex("/UserItems/[^/]+/UserData")) -> {
                val item = itemById(path.split('/')[2]) ?: return status(404)
                if (request.method == "POST") {
                    val dto = parse(body)
                    updateData(userId, item.id) { current ->
                        current.copy(
                            positionTicks = dto.long("PlaybackPositionTicks") ?: current.positionTicks,
                            played = dto.bool("Played") ?: current.played,
                            playCount = dto.int("PlayCount") ?: current.playCount,
                            favorite = dto.bool("IsFavorite") ?: current.favorite,
                            lastPlayed = dto.string("LastPlayedDate")?.let(::parseDate) ?: current.lastPlayed,
                        )
                    }
                }
                json(userDataJson(userId, item).toString())
            }
            path.matches(Regex("/UserFavoriteItems/[^/]+")) && liveTv?.channel(path.split('/')[2]) != null -> {
                val channel = liveTv!!.channel(path.split('/')[2])!!
                liveTv!!.favorites.remove(channel.id)
                if (request.method == "POST") liveTv!!.favorites += channel.id
                json(liveTv!!.channelJson(channel)["UserData"].toString())
            }
            path.matches(Regex("/UserFavoriteItems/[^/]+")) -> {
                val item = itemById(path.split('/')[2]) ?: return status(404)
                updateData(userId, item.id) { it.copy(favorite = request.method == "POST") }
                json(userDataJson(userId, item).toString())
            }
            path.matches(Regex("/UserPlayedItems/[^/]+")) -> {
                val item = itemById(path.split('/')[2]) ?: return status(404)
                val targets = if (item.isFolder) descendants(item).filter { it.isVideo } else listOf(item)
                targets.forEach { target ->
                    updateData(userId, target.id) {
                        if (request.method == "POST") it.copy(played = true, playCount = it.playCount + 1, positionTicks = 0, lastPlayed = now())
                        else it.copy(played = false, playCount = 0, positionTicks = 0)
                    }
                }
                json(userDataJson(userId, item).toString())
            }
            path.matches(Regex("/MediaSegments/[^/]+")) -> {
                val item = itemById(path.split('/')[2]) ?: return status(404)
                json(result(item.segments.mapIndexed { i, s -> segmentJson(item, i, s) }, 0, item.segments.size))
            }
            path.matches(Regex("/Videos/[^/]+/Trickplay/\\d+/\\d+\\.jpg")) -> {
                val item = itemById(path.split('/')[2]) ?: return status(404)
                if (!item.trickplay) status(404) else MockResponse.Builder().code(200).addHeader("Content-Type", "image/jpeg").body(okio.Buffer().write(PNG)).build()
            }
            path.matches(Regex("/Videos/[^/]+/[^/]+/Subtitles/\\d+/(\\d+/)?Stream\\.[a-z]+")) -> {
                streamRequests += url.encodedPath + "?" + url.encodedQuery.orEmpty()
                val parts = path.split('/')
                val key = "${parts[2].replace("-", "")}/${parts[5]}"
                MockResponse.Builder().code(200).addHeader("Content-Type", "text/plain; charset=utf-8")
                    .body(subtitleFiles[key] ?: "1\n00:00:01,000 --> 00:00:04,000\nHello from the fake server\n").build()
            }
            path.matches(Regex("/Videos/[^/]+/stream.*")) -> {
                streamRequests += url.encodedPath + "?" + url.encodedQuery.orEmpty()
                if (liveTv?.channel(path.split('/')[2]) != null) return liveTv!!.stream(url)
                val item = itemById(path.split('/')[2]) ?: return status(404)
                val bytes = media[item.name]
                // Byte ranges, as Jellyfin serves static files, so players can seek.
                val range = request.headers["Range"]?.let { Regex("bytes=(\\d+)-(\\d*)").matchEntire(it) }
                if (bytes != null && range != null) {
                    val start = range.groupValues[1].toInt()
                    val end = range.groupValues[2].toIntOrNull()?.coerceAtMost(bytes.size - 1) ?: (bytes.size - 1)
                    if (start >= bytes.size) {
                        MockResponse.Builder().code(416).addHeader("Content-Range", "bytes */${bytes.size}").build()
                    } else {
                        MockResponse.Builder().code(206).addHeader("Content-Type", "video/mp4").addHeader("Accept-Ranges", "bytes")
                            .addHeader("Content-Range", "bytes $start-$end/${bytes.size}").body(okio.Buffer().write(bytes, start, end - start + 1)).build()
                    }
                } else if (bytes != null) {
                    MockResponse.Builder().code(200).addHeader("Content-Type", "video/mp4").addHeader("Accept-Ranges", "bytes").body(okio.Buffer().write(bytes)).build()
                } else {
                    MockResponse.Builder().code(200).addHeader("Content-Type", "video/mp4").body("fake-video").build()
                }
            }
            path.matches(Regex("/videos/[^/]+/master\\.m3u8", RegexOption.IGNORE_CASE)) -> {
                streamRequests += url.encodedPath + "?" + url.encodedQuery.orEmpty()
                MockResponse.Builder().code(200).addHeader("Content-Type", "application/x-mpegURL")
                    .body("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=400000,RESOLUTION=320x180\nmain.m3u8\n").build()
            }
            path.matches(Regex("/videos/[^/]+/[^/]+\\.(m3u8|ts)", RegexOption.IGNORE_CASE)) -> {
                streamRequests += url.encodedPath + "?" + url.encodedQuery.orEmpty()
                val bytes = hls[path.substringAfterLast('/')] ?: return status(404)
                val type = if (path.endsWith(".ts")) "video/mp2t" else "application/x-mpegURL"
                MockResponse.Builder().code(200).addHeader("Content-Type", type).body(okio.Buffer().write(bytes)).build()
            }
            path == "/ClientLog/Document" && request.method == "POST" -> when {
                userId == null -> status(401)
                !allowClientLogs -> status(403)
                else -> {
                    documents += body
                    json("""{"FileName":"upload_Foyarr_test_${documents.size}.log"}""")
                }
            }
            path == "/Sessions/Playing" || path == "/Sessions/Playing/Progress" || path == "/Sessions/Playing/Stopped" -> {
                reports += Report(path.substringAfterLast('/'), userId, body)
                val dto = parse(body)
                if (path.endsWith("Stopped")) liveTv?.close(dto.string("LiveStreamId"))
                val item = dto.string("ItemId")?.replace("-", "")
                val ticks = dto.long("PositionTicks")
                val subtitle = dto.long("SubtitleStreamIndex")?.toInt()
                if (item != null && subtitle != null && path.endsWith("Progress")) updateData(userId, item) { it.copy(subtitleIndex = subtitle) }
                if (item != null && ticks != null) {
                    val runtime = itemById(item)?.runTimeTicks ?: 0
                    val stopped = path.endsWith("Stopped")
                    updateData(userId, item) {
                        if (stopped && runtime > 0 && ticks > runtime * 0.9) it.copy(positionTicks = 0, played = true, playCount = it.playCount + 1, lastPlayed = now())
                        else it.copy(positionTicks = ticks, lastPlayed = now())
                    }
                }
                status(204)
            }
            else -> status(404)
        }
    }

    // ---------------------------------------------------------------- queries

    private class Query(url: okhttp3.HttpUrl) {
        // The SDK repeats a parameter for each value of a list (includeItemTypes=Movie&includeItemTypes=Series).
        private val values = url.queryParameterNames.associateBy({ it.lowercase() }, { name -> url.queryParameterValues(name).filterNotNull().joinToString(",") })
        operator fun get(name: String): String? = values[name.lowercase()]?.takeIf { it.isNotEmpty() }
        fun list(name: String): List<String> = get(name)?.split('|', ',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        fun bool(name: String): Boolean? = get(name)?.toBooleanStrictOrNull()
        fun int(name: String): Int? = get(name)?.toIntOrNull()
    }

    private fun queryItems(userId: String, q: Query): String {
        var list: List<Item> = shown.filter { it.extraType == null }
        q.list("ids").takeIf { it.isNotEmpty() }?.let { ids -> val set = ids.map { it.replace("-", "") }.toSet(); list = list.filter { it.id in set } }
        val parent = q["parentId"]?.replace("-", "")
        val recursive = q.bool("recursive") == true
        if (parent != null) {
            val library = libraries.firstOrNull { it.id == parent }
            val parentItem = itemById(parent)
            list = when {
                library != null -> list.filter { it.libraryId == library.id && (recursive || (it.type in setOf("Movie", "Series", "Video", "BoxSet") || it.type in setOf("Photo", "PhotoAlbum") && it.albumId == null)) }
                parentItem?.type == "PhotoAlbum" -> list.filter { it.albumId == parentItem.id || (recursive && it.albumId?.let(::itemById)?.albumId == parentItem.id) }
                parentItem?.type == "BoxSet" -> parentItem.children.mapNotNull(::itemById)
                parentItem?.type == "Series" -> list.filter { it.seriesId == parentItem.id && (recursive || it.type == "Season") }
                parentItem?.type == "Season" -> list.filter { it.seasonId == parentItem.id }
                else -> emptyList()
            }
        }
        q.list("includeItemTypes").takeIf { it.isNotEmpty() }?.let { types -> list = list.filter { it.type in types } }
        q.list("excludeItemTypes").takeIf { it.isNotEmpty() }?.let { types -> list = list.filter { it.type !in types } }
        q.list("excludeItemIds").takeIf { it.isNotEmpty() }?.let { ids -> val set = ids.map { it.replace("-", "") }.toSet(); list = list.filter { it.id !in set } }
        q.list("genres").takeIf { it.isNotEmpty() }?.let { genres -> list = list.filter { item -> genres.any { it in item.genres } } }
        q.list("tags").takeIf { it.isNotEmpty() }?.let { tags -> list = list.filter { item -> tags.any { it in item.tags } } }
        q.list("personIds").takeIf { it.isNotEmpty() }?.let { ids -> val set = ids.map { it.replace("-", "") }.toSet(); list = list.filter { item -> item.people.any { it.personId in set } } }
        q.list("years").takeIf { it.isNotEmpty() }?.let { years -> val set = years.mapNotNull { it.toIntOrNull() }.toSet(); list = list.filter { it.year in set } }
        q["minCommunityRating"]?.toDoubleOrNull()?.let { min -> list = list.filter { (it.communityRating ?: 0f) >= min } }
        q.int("minWidth")?.let { min -> list = list.filter { it.width >= min } }
        if (q.bool("is4K") == true) list = list.filter { it.isVideo && it.width >= 3200 }
        q.int("maxWidth")?.let { max -> list = list.filter { it.width <= max } }
        q.list("seriesStatus").takeIf { it.isNotEmpty() }?.let { status -> list = list.filter { it.seriesStatus in status } }
        q["searchTerm"]?.let { term -> list = list.filter { it.name.contains(term, ignoreCase = true) } }
        // Like Jellyfin: a bare number is an age; ratings such as "FSK-12" count by their number.
        q["maxOfficialRating"]?.let { max -> val age = ratingAge(max); if (age != null) list = list.filter { item -> item.officialRating?.let(::ratingAge)?.let { it <= age } ?: true } }
        if (q.bool("hasTmdbId") == true) list = list.filter { it.tmdb != null }
        if (q.bool("hasOfficialRating") == true) list = list.filter { it.officialRating != null }
        if (q.list("imageTypes").contains("Backdrop")) list = list.filter { "Backdrop" in it.images }
        q["nameStartsWith"]?.let { prefix -> list = list.filter { sortName(it).startsWith(prefix.lowercase()) } }
        q["nameLessThan"]?.let { bound -> list = list.filter { sortName(it) < bound.lowercase() } }
        val filters = q.list("filters").toSet()
        val played = q.bool("isPlayed") ?: when {
            "IsPlayed" in filters -> true
            "IsUnplayed" in filters -> false
            else -> null
        }
        if (played != null) list = list.filter { played(userId, it) == played }
        if (q.bool("isFavorite") == true || "IsFavorite" in filters) list = list.filter { dataOf(userId, it.id).favorite }
        // Jellyfin: "Likes" is a rating of 6.5 or more; "Dislikes" means not liked (unrated too).
        if ("Likes" in filters) list = list.filter { dataOf(userId, it.id).likes == true }
        if ("Dislikes" in filters) list = list.filter { dataOf(userId, it.id).likes != true }
        if ("IsFavoriteOrLikes" in filters) list = list.filter { dataOf(userId, it.id).let { d -> d.favorite || d.likes == true } }
        q.bool("isMissing")?.let { missing -> list = list.filter { it.missing == missing } }
        q["minPremiereDate"]?.let(::parseDate)?.let { min -> list = list.filter { premiereOf(it)?.isBefore(min) == false } }
        q["maxPremiereDate"]?.let(::parseDate)?.let { max -> list = list.filter { premiereOf(it)?.isAfter(max) == false } }
        if ("IsResumable" in filters) list = list.filter { dataOf(userId, it.id).positionTicks > 0 }
        list = sort(list, userId, q)
        val start = q.int("startIndex") ?: 0
        val limit = q.int("limit") ?: Int.MAX_VALUE
        val page = list.drop(start).take(limit)
        // Like Jellyfin, which only tells them to who asks.
        val providers = "ProviderIds" in q.list("fields")
        return result(page.map { item -> itemJson(item, userId).let { json -> if (providers) JsonObject(json + providerIds(item)) else json } }, start, list.size)
    }

    private fun ratingAge(rating: String): Int? = Regex("\\d+").find(rating)?.value?.toIntOrNull()

    private fun sort(list: List<Item>, userId: String, q: Query): List<Item> {
        val keys = q.list("sortBy").ifEmpty { listOf("SortName") }
        val descending = q.list("sortOrder").firstOrNull() == "Descending"
        if (keys.first() == "Random") return list.shuffled(java.util.Random(list.size.toLong()))
        val comparators = keys.map { key ->
            when (key) {
                "DateCreated" -> compareBy<Item> { it.dateCreated }
                "DateLastContentAdded" -> compareBy { item -> shown.filter { it.seriesId == item.id }.maxOfOrNull { it.dateCreated } ?: item.dateCreated }
                "PremiereDate" -> compareBy { premiereOf(it) ?: Instant.EPOCH }
                "ProductionYear" -> compareBy { it.year ?: 0 }
                "CommunityRating" -> compareBy { it.communityRating ?: 0f }
                "CriticRating" -> compareBy { it.criticRating ?: 0f }
                "OfficialRating" -> compareBy { it.officialRating.orEmpty() }
                "Runtime" -> compareBy { it.runTimeTicks }
                "DatePlayed" -> compareBy { dataOf(userId, it.id).lastPlayed ?: Instant.EPOCH }
                "PlayCount" -> compareBy { dataOf(userId, it.id).playCount }
                else -> compareBy { sortName(it) }
            }
        }
        var comparator = comparators.reduce { a, b -> a.then(b) }
        if (descending) comparator = comparator.reversed()
        return list.sortedWith(comparator)
    }

    private fun premiereOf(item: Item): Instant? = item.premiere ?: item.year?.let { Instant.parse("$it-06-01T00:00:00Z") }

    private fun sortName(item: Item) = item.name.lowercase().removePrefix("the ").removePrefix("der ").removePrefix("die ").removePrefix("das ")

    private fun resume(userId: String, q: Query): String {
        val types = q.list("includeItemTypes")
        val list = shown.filter { it.isVideo && (types.isEmpty() || it.type in types) && dataOf(userId, it.id).positionTicks > 0 && !dataOf(userId, it.id).played }
            .sortedByDescending { dataOf(userId, it.id).lastPlayed ?: Instant.EPOCH }
        return result(list.take(q.int("limit") ?: 100).map { itemJson(it, userId) }, 0, list.size)
    }

    /** Like Jellyfin: per series the episode after the last played one; series the user never started do not appear. */
    private fun nextUp(userId: String, q: Query): String {
        val onlySeries = q["seriesId"]?.replace("-", "")
        val result = shown.filter { it.type == "Series" && (onlySeries == null || it.id == onlySeries) }.mapNotNull { series ->
            val episodes = shown.filter { it.type == "Episode" && it.seriesId == series.id }.sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
            val lastPlayedIndex = episodes.indexOfLast { dataOf(userId, it.id).played }
            if (lastPlayedIndex < 0 && onlySeries == null) return@mapNotNull null
            val next = episodes.drop(lastPlayedIndex + 1).firstOrNull { !dataOf(userId, it.id).played } ?: return@mapNotNull null
            val touched = episodes.mapNotNull { dataOf(userId, it.id).lastPlayed }.maxOrNull() ?: Instant.EPOCH
            next to touched
        }.filter { (_, touched) ->
            // Jellyfin leaves out series last watched before nextUpDateCutoff (UTC).
            val cutoff = q["nextUpDateCutoff"]?.let { java.time.LocalDateTime.parse(it.removeSuffix("Z")).toInstant(java.time.ZoneOffset.UTC) }
            cutoff == null || !touched.isBefore(cutoff)
        }.sortedByDescending { it.second }.map { it.first }
        return result(result.take(q.int("limit") ?: 100).map { itemJson(it, userId) }, 0, result.size)
    }

    private fun latest(userId: String, q: Query): String {
        val types = q.list("includeItemTypes")
        val parent = q["parentId"]?.replace("-", "")
        // Jellyfin groups new episodes under their series.
        val list = shown.filter { (it.type == "Movie" || it.type == "Series") && (types.isEmpty() || it.type in types) && (parent == null || it.libraryId == parent) }
            .sortedByDescending { item -> if (item.type == "Series") shown.filter { it.seriesId == item.id }.maxOfOrNull { it.dateCreated } ?: item.dateCreated else item.dateCreated }
        return array(list.take(q.int("limit") ?: 20).map { itemJson(it, userId) })
    }

    private fun similar(userId: String, id: String, q: Query): String {
        val item = itemById(id) ?: return result(emptyList(), 0, 0)
        val list = shown.filter { it.id != item.id && it.type == item.type && it.genres.any { g -> g in item.genres } }
            .sortedByDescending { other -> other.genres.count { it in item.genres } }
        return result(list.take(q.int("limit") ?: 12).map { itemJson(it, userId) }, 0, list.size)
    }

    private fun genres(q: Query): String {
        val types = q.list("includeItemTypes")
        val parent = q["parentId"]?.replace("-", "")
        val names = shown.filter { (types.isEmpty() || it.type in types) && (parent == null || it.libraryId == parent) }.flatMap { it.genres }.distinct().sorted()
        return result(names.map { genreJson(it) }, 0, names.size)
    }

    private fun persons(q: Query): String {
        val term = q["searchTerm"].orEmpty()
        val people = items.flatMap { it.people }.distinctBy { it.personId }.filter { it.name.contains(term, ignoreCase = true) }
        return result(people.take(q.int("limit") ?: 50).map { personItemJson(it) }, 0, people.size)
    }

    private fun descendants(item: Item): List<Item> = when (item.type) {
        "Series" -> shown.filter { it.seriesId == item.id }
        "Season" -> shown.filter { it.seasonId == item.id }
        "BoxSet" -> item.children.mapNotNull(::itemById)
        else -> emptyList()
    }

    private fun dataOf(userId: String, itemId: String) = userData["$userId/$itemId"] ?: UserData()

    private fun updateData(userId: String, itemId: String, change: (UserData) -> UserData) {
        userData.compute("$userId/$itemId") { _, old -> change(old ?: UserData()) }
    }

    private fun played(userId: String, item: Item): Boolean =
        if (item.isFolder && item.type != "BoxSet") descendants(item).filter { it.isVideo }.let { it.isNotEmpty() && it.all { e -> dataOf(userId, e.id).played } } else dataOf(userId, item.id).played

    // ---------------------------------------------------------------- JSON

    private fun itemJson(item: Item, userId: String, details: Boolean = false): JsonObject = buildJsonObject {
        put("Name", item.name)
        put("ServerId", serverId)
        put("Id", item.id)
        put("Type", item.type)
        put("IsFolder", item.isFolder)
        if (item.isVideo) put("MediaType", "Video")
        if (item.type == "Photo") put("MediaType", "Photo")
        item.extraType?.let { put("ExtraType", it) }
        if (item.runTimeTicks > 0) put("RunTimeTicks", item.runTimeTicks)
        item.year?.let { put("ProductionYear", it) }
        premiereOf(item)?.let { put("PremiereDate", it.toString()) }
        if (item.countries.isNotEmpty()) putJsonArray("ProductionLocations") { item.countries.forEach { add(JsonPrimitive(it)) } }
        if (item.type == "Series") put("DateLastMediaAdded", (shown.filter { it.seriesId == item.id && it.type == "Episode" }.maxOfOrNull { it.dateCreated } ?: item.dateCreated).toString())
        put("DateCreated", item.dateCreated.toString())
        putJsonArray("Genres") { item.genres.forEach { add(JsonPrimitive(it)) } }
        putJsonArray("Tags") { item.tags.forEach { add(JsonPrimitive(it)) } }
        item.communityRating?.let { put("CommunityRating", it) }
        item.criticRating?.let { put("CriticRating", it) }
        item.officialRating?.let { put("OfficialRating", it) }
        item.overview?.let { put("Overview", it) }
        item.seriesStatus?.let { put("Status", it) }
        if (item.isVideo) { put("Width", item.width); put("Height", item.height) }
        putJsonArray("People") {
            item.people.forEach { p -> add(buildJsonObject { put("Name", p.name); put("Id", p.personId); p.role?.let { put("Role", it) }; put("Type", p.type); put("PrimaryImageTag", "pt${p.personId.take(4)}") }) }
        }
        putJsonObject("ImageTags") {
            item.images.filter { it != "Backdrop" }.forEach { put(it, "${it.lowercase().take(2)}${item.id.takeLast(6)}") }
        }
        putJsonArray("BackdropImageTags") { if ("Backdrop" in item.images) add(JsonPrimitive("bd${item.id.takeLast(6)}")) }
        val series = item.seriesId?.let(::itemById)
        if (series != null) {
            put("SeriesId", series.id)
            put("SeriesName", series.name)
            put("SeriesPrimaryImageTag", "pr${series.id.takeLast(6)}")
            put("ParentBackdropItemId", series.id)
            putJsonArray("ParentBackdropImageTags") { add(JsonPrimitive("bd${series.id.takeLast(6)}")) }
            put("ParentLogoItemId", series.id)
            put("ParentLogoImageTag", "lo${series.id.takeLast(6)}")
            put("ParentThumbItemId", series.id)
            put("ParentThumbImageTag", "th${series.id.takeLast(6)}")
        }
        item.seasonId?.let { put("SeasonId", it); put("SeasonName", "Season ${item.seasonNumber}") }
        if (item.type == "Episode") { item.seasonNumber?.let { put("ParentIndexNumber", it) }; item.episodeNumber?.let { put("IndexNumber", it) } }
        if (item.type == "Season") item.seasonNumber?.let { put("IndexNumber", it) }
        if (item.type == "Series") {
            put("ChildCount", items.count { it.type == "Season" && it.seriesId == item.id })
            put("RecursiveItemCount", items.count { it.type == "Episode" && it.seriesId == item.id })
        }
        if (item.missing) put("LocationType", "Virtual")
        if (item.type == "BoxSet" || item.type == "Playlist") put("ChildCount", item.children.size)
        if (details) {
            put("CanDelete", userId != null && userId in item.deletableBy)
            putJsonArray("RemoteTrailers") { item.onlineTrailers.forEach { (name, url) -> add(buildJsonObject { put("Name", name); put("Url", url) }) } }
        }
        put("LocalTrailerCount", item.localTrailers.size)
        put("SpecialFeatureCount", item.extras.size)
        if (item.isVideo) {
            put("MediaStreams", streamsJson(item))
            put("MediaSourceCount", item.versions.size.coerceAtLeast(1))
            putJsonArray("Chapters") {
                item.chapters.forEachIndexed { i, c -> add(buildJsonObject { put("StartPositionTicks", c.startTicks); put("Name", c.name); put("ImageDateModified", "2026-01-01T00:00:00.0000000Z"); put("ImageTag", "ch$i") }) }
            }
            if (item.trickplay) {
                putJsonObject("Trickplay") {
                    putJsonObject(item.id) {
                        putJsonObject("320") { put("Width", 320); put("Height", 180); put("TileWidth", 10); put("TileHeight", 10); put("ThumbnailCount", (item.runTimeTicks / 100_000_000).toInt()); put("Interval", 10000); put("Bandwidth", 7000) }
                    }
                }
            }
            if (details) put("MediaSources", JsonArray(sources(item).map { sourceJson(item, it, direct = true, transcodingUrl = null) }))
        }
        put("UserData", userDataJson(userId, item))
    }

    private fun userDataJson(userId: String, item: Item): JsonObject = buildJsonObject {
        val d = dataOf(userId, item.id)
        put("PlaybackPositionTicks", d.positionTicks)
        put("PlayCount", d.playCount)
        put("IsFavorite", d.favorite)
        put("Played", played(userId, item))
        d.lastPlayed?.let { put("LastPlayedDate", it.toString()) }
        if (item.runTimeTicks > 0 && d.positionTicks > 0) put("PlayedPercentage", d.positionTicks * 100.0 / item.runTimeTicks)
        d.likes?.let { put("Likes", it); put("Rating", if (it) 10.0 else 1.0) }
        if (item.type == "Series" || item.type == "Season" || item.type == "BoxSet") put("UnplayedItemCount", descendants(item).count { it.isVideo && !dataOf(userId, it.id).played })
        put("Key", item.id)
        put("ItemId", item.id)
    }

    private fun libraryJson(library: Library) = buildJsonObject {
        put("Name", library.name)
        put("ServerId", serverId)
        put("Id", library.id)
        put("Type", "CollectionFolder")
        put("IsFolder", true)
        library.collectionType?.let { put("CollectionType", it) }
        putJsonObject("ImageTags") { put("Primary", "li${library.id.takeLast(6)}") }
        putJsonArray("BackdropImageTags") {}
    }

    private fun genreJson(name: String) = buildJsonObject {
        put("Name", name)
        put("ServerId", serverId)
        put("Id", UUID.nameUUIDFromBytes(name.toByteArray()).toString().replace("-", ""))
        put("Type", "Genre")
        put("IsFolder", true)
        putJsonObject("ImageTags") {}
        putJsonArray("BackdropImageTags") {}
    }

    private fun personItemJson(person: Credit, details: Boolean = false) = buildJsonObject {
        if (details) {
            birthDates[person.personId]?.let { put("PremiereDate", "${it}T00:00:00.0000000Z") }
            put("Overview", "About ${person.name}.")
            putJsonArray("ProductionLocations") { add(JsonPrimitive("Hamburg, Germany")) }
        }
        put("Name", person.name)
        put("ServerId", serverId)
        put("Id", person.personId)
        put("Type", "Person")
        put("IsFolder", false)
        putJsonObject("ImageTags") { put("Primary", "pt${person.personId.take(4)}") }
        putJsonArray("BackdropImageTags") {}
    }

    private fun segmentJson(item: Item, index: Int, segment: Segment) = buildJsonObject {
        put("Id", UUID.nameUUIDFromBytes("${item.id}/$index".toByteArray()).toString().replace("-", ""))
        put("ItemId", item.id)
        put("Type", segment.type)
        put("StartTicks", segment.startTicks)
        put("EndTicks", segment.endTicks)
    }

    private fun streamsJson(item: Item, version: Version? = null): JsonArray = buildJsonArray {
        add(
            buildJsonObject {
                put("Codec", version?.videoCodec ?: item.videoCodec); put("Type", "Video"); put("Index", 0)
                put("Width", version?.width ?: item.width); put("Height", version?.height ?: item.height)
                put("BitRate", item.bitrate); put("VideoRangeType", version?.videoRange ?: item.videoRange)
                put("VideoRange", if ((version?.videoRange ?: item.videoRange) == "SDR") "SDR" else "HDR")
                put("IsAVC", (version?.videoCodec ?: item.videoCodec) == "h264")
                commonStream(true)
            },
        )
        (item.audio + item.subtitles).forEachIndexed { i, track ->
            add(
                buildJsonObject {
                    put("Codec", track.codec); put("Type", track.type); put("Index", i + 1)
                    track.language?.let { put("Language", it) }
                    track.title?.let { put("Title", it) }
                    track.channels?.let { put("Channels", it) }
                    put("DisplayTitle", listOfNotNull(track.language, track.codec.uppercase()).joinToString(" - "))
                    put("IsDefault", track.isDefault); put("IsForced", track.isForced); put("IsExternal", track.external)
                    put("IsInterlaced", false)
                    val text = track.type == "Subtitle" && track.codec in TEXT_SUBTITLES
                    put("IsTextSubtitleStream", text); put("SupportsExternalStream", text)
                    put("IsHearingImpaired", false); put("IsOriginal", true); put("Level", 0)
                },
            )
        }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.commonStream(isDefault: Boolean) {
        put("IsDefault", isDefault); put("IsForced", false); put("IsExternal", false); put("IsInterlaced", false)
        put("IsTextSubtitleStream", false); put("SupportsExternalStream", false); put("IsHearingImpaired", false); put("IsOriginal", true); put("Level", 0)
    }

    private fun sources(item: Item): List<Version> = item.versions.ifEmpty { listOf(Version(item.id, item.name, item.width, item.height, item.videoCodec, item.videoRange)) }

    private fun sourceJson(item: Item, version: Version, direct: Boolean, transcodingUrl: String?, subtitles: JsonArray? = null, audioIndex: Int? = null) = buildJsonObject {
        put("Protocol", "File"); put("Id", version.id); put("Type", "Default"); put("Container", "mkv"); put("Name", version.name)
        put("IsRemote", false); put("RunTimeTicks", item.runTimeTicks); put("SupportsTranscoding", true)
        put("SupportsDirectStream", direct); put("SupportsDirectPlay", direct); put("IsInfiniteStream", false)
        put("RequiresOpening", false); put("RequiresClosing", false); put("RequiresLooping", false); put("SupportsProbing", true)
        put("ReadAtNativeFramerate", false); put("IgnoreDts", false); put("IgnoreIndex", false); put("GenPtsInput", false)
        put("MediaStreams", subtitles ?: streamsJson(item, version))
        put("Bitrate", item.bitrate + 192_000)
        put("DefaultAudioStreamIndex", audioIndex ?: (item.audio.indexOfFirst { it.isDefault }.coerceAtLeast(0) + 1))
        transcodingUrl?.let { put("TranscodingUrl", it); put("TranscodingContainer", "ts") }
        put("TranscodingSubProtocol", if (direct) "http" else "hls")
        put("HasSegments", item.segments.isNotEmpty()); put("UseMostCompatibleTranscodingProfile", false)
        putJsonArray("MediaAttachments") {}; putJsonArray("Formats") {}
    }

    /**
     * Like Jellyfin, decides from the posted device profile: direct play when the profile lists the
     * video codec and size and the bitrate fits, otherwise an HLS transcode with the reason. Text
     * subtitles go out as external files when the profile allows it; image subtitles are embedded
     * when playing directly and burnt in when transcoding. The transcoding URL carries an
     * `api_key`, as older servers do, so tests can check the app strips it.
     */
    private fun playbackInfo(itemId: String, body: String): String {
        val item = itemById(itemId) ?: return """{"MediaSources":[],"ErrorCode":"NoCompatibleStream"}"""
        val dto = parse(body)
        val version = sources(item).firstOrNull { it.id == dto.string("MediaSourceId") } ?: sources(item).first()
        val profileText = dto["DeviceProfile"]?.toString().orEmpty()
        val subtitleIndex = dto.int("SubtitleStreamIndex")
        val audioIndex = dto.int("AudioStreamIndex")
        val maxBitrate = dto.long("MaxStreamingBitrate")
        var reason = transcodeReason(version, profileText)
        if (reason == null && maxBitrate != null && maxBitrate < item.bitrate) reason = "ContainerBitrateExceedsLimit"
        val subtitle = subtitleIndex?.takeIf { it > 0 }?.let { (item.audio + item.subtitles).getOrNull(it - 1) }
        val imageSubtitle = subtitle != null && subtitle.codec !in TEXT_SUBTITLES
        if (reason == null && imageSubtitle && !profileText.contains("\"Format\":\"${subtitle!!.codec}\"")) reason = "SubtitleCodecNotSupported"
        // Like Jellyfin: the sound alone can be the reason; then the picture is copied as it is.
        val profile = dto["DeviceProfile"] as? JsonObject
        val audioTrack = audioIndex?.let { (item.audio + item.subtitles).getOrNull(it - 1) }?.takeIf { it.type == "Audio" }
            ?: item.audio.firstOrNull { it.isDefault } ?: item.audio.firstOrNull()
        val audioReason = audioTrack?.let { audioReason(it, profile) }
        val videoCopied = reason == null
        val reasons = listOfNotNull(reason, audioReason)
        val transcoding = (profile?.get("TranscodingProfiles") as? JsonArray)?.firstOrNull() as? JsonObject
        fun codecs(key: String) = (transcoding?.get(key) as? JsonPrimitive)?.contentOrNull?.split(',')?.filter { it.isNotEmpty() }.orEmpty()
        val maxChannels = (transcoding?.get("MaxAudioChannels") as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
        val targetVideo = if (videoCopied) version.videoCodec else codecs("VideoCodec").firstOrNull() ?: "h264"
        val audioCodecs = codecs("AudioCodec").ifEmpty { listOf("aac") }
        val audioFits = audioTrack != null && audioReason == null && audioTrack.codec in audioCodecs && (maxChannels == null || (audioTrack.channels ?: 2) <= maxChannels)
        val targetAudio = if (audioFits) audioTrack!!.codec else audioCodecs.first()
        val playSession = "ps${UUID.randomUUID().toString().take(8)}"
        val transcodingUrl = reasons.takeIf { it.isNotEmpty() }?.let {
            "/videos/${item.id}/master.m3u8?DeviceId=dev&MediaSourceId=${version.id}&VideoCodec=$targetVideo&AudioCodec=$targetAudio&VideoBitrate=${if (maxBitrate != null && maxBitrate < item.bitrate) maxBitrate - 192_000 else 4_000_000}" +
                "&AudioBitrate=192000" + (maxChannels?.let { channels -> "&MaxAudioChannels=$channels" } ?: "") +
                "&SegmentContainer=ts&PlaySessionId=$playSession&TranscodeReasons=${it.joinToString(",")}&api_key=leaked-token-in-url" +
                (if (imageSubtitle) "&SubtitleStreamIndex=$subtitleIndex&SubtitleMethod=Encode" else "")
        }
        val direct = reasons.isEmpty()
        val streams = JsonArray(
            streamsJson(item, version).map { element ->
                val stream = element.jsonObject
                if (stream["Type"]?.jsonPrimitive?.contentOrNull != "Subtitle") return@map stream
                val index = stream["Index"]!!.jsonPrimitive.int
                val text = stream["IsTextSubtitleStream"]?.jsonPrimitive?.booleanOrNull == true
                val codec = stream["Codec"]!!.jsonPrimitive.content
                val method = when {
                    text && profileText.contains("\"Format\":\"$codec\"") && profileText.contains("\"Method\":\"External\"") -> "External"
                    !text && direct -> "Embed"
                    !text -> "Encode"
                    else -> "Embed"
                }
                JsonObject(
                    stream + mapOf(
                        "DeliveryMethod" to JsonPrimitive(method),
                    ) + (if (method == "External") mapOf("DeliveryUrl" to JsonPrimitive("/Videos/${item.id}/${version.id}/Subtitles/$index/0/Stream.$codec")) else emptyMap()),
                )
            },
        )
        // Without a choice, Jellyfin picks the tracks from the user's language preferences.
        val user = users.firstOrNull { it.id == dto.string("UserId")?.replace("-", "") }
        val tracks = item.audio + item.subtitles
        fun indexOf(track: Track?) = track?.let { tracks.indexOf(it) + 1 }
        val defaultAudio = audioIndex ?: indexOf(item.audio.firstOrNull { user != null && user.audioLanguage.isNotEmpty() && it.language == user.audioLanguage })
        val remembered = user?.takeIf { it.subtitleMode != "None" }?.let { dataOf(it.id, item.id).subtitleIndex }
        val defaultSubtitle = subtitleIndex ?: remembered ?: when (user?.subtitleMode) {
            "None" -> -1
            "Always", "Smart" -> indexOf(item.subtitles.firstOrNull { it.language == user.subtitleLanguage }) ?: -1
            else -> indexOf(item.subtitles.firstOrNull { it.isDefault || it.isForced }) ?: -1
        }
        val source = JsonObject(sourceJson(item, version, direct, transcodingUrl, streams, defaultAudio) + mapOf("DefaultSubtitleStreamIndex" to JsonPrimitive(defaultSubtitle)))
        return buildJsonObject {
            putJsonArray("MediaSources") { add(source) }
            put("PlaySessionId", playSession)
        }.toString()
    }

    /**
     * Null when [track] can play directly: the direct play profiles list its codec (an empty list
     * means every codec, as in Jellyfin) and no audio codec profile limits its channels below it.
     */
    private fun audioReason(track: Track, profile: JsonObject?): String? {
        val direct = (profile?.get("DirectPlayProfiles") as? JsonArray ?: return null).mapNotNull { (it as? JsonObject)?.get("AudioCodec") as? JsonPrimitive }.map { it.contentOrNull.orEmpty() }
        if (direct.isNotEmpty() && direct.none { it.isEmpty() } && direct.flatMap { it.split(',') }.none { it == track.codec }) return "AudioCodecNotSupported"
        val limit = (profile["CodecProfiles"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            .filter { (it["Type"] as? JsonPrimitive)?.contentOrNull == "VideoAudio" }
            .flatMap { (it["Conditions"] as? JsonArray).orEmpty() }.mapNotNull { it as? JsonObject }
            .filter { (it["Property"] as? JsonPrimitive)?.contentOrNull == "AudioChannels" }
            .mapNotNull { (it["Value"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() }.minOrNull()
        if (limit != null && (track.channels ?: 2) > limit) return "AudioChannelsNotSupported"
        return null
    }

    /** Null for direct play. Without a device profile everything plays directly. */
    private fun transcodeReason(version: Version, profile: String): String? {
        val start = profile.indexOf("\"DirectPlayProfiles\"")
        if (start < 0) return null
        val end = profile.indexOf("\"TranscodingProfiles\"", start).takeIf { it > 0 } ?: profile.length
        val lists = Regex(""""VideoCodec"\s*:\s*"([^"]*)"""").findAll(profile.substring(start, end)).map { it.groupValues[1] }.toList()
        // As in Jellyfin's ContainerHelper: an empty list means every codec.
        val codecs = lists.flatMap { it.split(',') }.toSet()
        if (lists.none { it.isEmpty() } && version.videoCodec !in codecs) return "VideoCodecNotSupported"
        val codecProfiles = profile.substringAfter("\"CodecProfiles\"", "")
        val codecProfile = codecProfiles.split("{\"Type\"").firstOrNull { it.contains("\"Codec\":\"${version.videoCodec}\"") }
        val maxWidth = codecProfile?.let { Regex(""""Property"\s*:\s*"Width"\s*,\s*"Value"\s*:\s*"(\d+)"""").find(it)?.groupValues?.get(1)?.toInt() }
        if (maxWidth != null && version.width > maxWidth) return "VideoResolutionNotSupported"
        return null
    }

    private fun publicInfo() =
        """{"LocalAddress":"","ServerName":"Fake Jellyfin","Version":"$version","ProductName":"Jellyfin Server","OperatingSystem":"","Id":"$serverId","StartupWizardCompleted":true}"""

    private fun userDto(user: User): JsonObject = parse(
        """{"Name":"${user.name}","ServerId":"$serverId","Id":"${user.id}",""" +
            (if (user.hasImage) """"PrimaryImageTag":"tag${userPictures[user.id]?.first ?: user.id.take(6)}",""" else "") +
            """"HasPassword":${user.password.isNotEmpty()},"HasConfiguredPassword":${user.password.isNotEmpty()},"HasConfiguredEasyPassword":false,"EnableAutoLogin":false,""" +
            """"Policy":{"IsAdministrator":${user.admin},"EnableSubtitleManagement":${user.subtitles},"IsHidden":false,"IsDisabled":false,${user.maxAge?.let { "\"MaxParentalRating\":$it," }.orEmpty()}"EnableUserPreferenceAccess":${user.ownSettings},"EnableRemoteControlOfOtherUsers":false,""" +
            """"EnableSharedDeviceControl":true,"EnableRemoteAccess":true,"EnableLiveTvManagement":${user.id in liveTv?.recordingUsers.orEmpty()},"EnableLiveTvAccess":true,"EnableMediaPlayback":true,""" +
            """"EnableAudioPlaybackTranscoding":true,"EnableVideoPlaybackTranscoding":true,"EnablePlaybackRemuxing":true,"ForceRemoteSourceTranscoding":false,""" +
            """"EnableContentDeletion":false,"EnableContentDownloading":true,"EnableSyncTranscoding":true,"EnableMediaConversion":true,"EnableAllDevices":true,""" +
            """"EnableAllChannels":true,"EnableAllFolders":true,"InvalidLoginAttemptCount":0,"LoginAttemptsBeforeLockout":-1,"MaxActiveSessions":0,""" +
            """"EnablePublicSharing":true,"RemoteClientBitrateLimit":0,"AuthenticationProviderId":"Default","PasswordResetProviderId":"Default","SyncPlayAccess":"${syncPlay.access[user.id] ?: "CreateAndJoinGroups"}"},""" +
            """"Configuration":{"AudioLanguagePreference":"${user.audioLanguage}","SubtitleLanguagePreference":"${user.subtitleLanguage}","PlayDefaultAudioTrack":true,"DisplayMissingEpisodes":false,"GroupedFolders":[],"SubtitleMode":"${user.subtitleMode}","DisplayCollectionsView":false,""" +
            """"EnableLocalPassword":false,"OrderedViews":[],"LatestItemsExcludes":[],"MyMediaExcludes":[],"HidePlayedInLatest":true,"RememberAudioSelections":true,""" +
            """"RememberSubtitleSelections":true,"EnableNextEpisodeAutoPlay":true}}""",
    )

    private fun authResult(user: User): String {
        val token = UUID.randomUUID().toString().replace("-", "")
        tokens[token] = user.id
        return """{"User":${userDto(user)},"AccessToken":"$token","ServerId":"$serverId"}"""
    }

    private fun quickConnectResult(secret: String, code: String, authenticated: Boolean) =
        """{"Authenticated":$authenticated,"Secret":"$secret","Code":"$code","DeviceId":"device","DeviceName":"TV","AppName":"Foyarr","AppVersion":"0","DateAdded":"2026-12-16T00:00:00.0000000Z"}"""

    private fun result(list: List<JsonElement>, start: Int, total: Int?): String = buildJsonObject {
        put("Items", JsonArray(list))
        put("TotalRecordCount", total ?: list.size)
        put("StartIndex", start)
    }.toString()

    private fun array(list: List<JsonElement>) = JsonArray(list).toString()

    private fun parse(text: String): JsonObject = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(text).jsonObject }.getOrDefault(JsonObject(emptyMap()))
    private fun JsonObject.string(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.strings(name: String) = (this[name] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
    private fun JsonObject.long(name: String) = (this[name] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.int(name: String) = (this[name] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.bool(name: String) = (this[name] as? JsonPrimitive)?.booleanOrNull
    private fun parseDate(text: String): Instant? = runCatching { Instant.parse(if (text.endsWith("Z") || text.contains('+')) text else "${text}Z") }.getOrNull()

    private fun json(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "application/json; charset=utf-8").body(body).build()

    private fun status(code: Int) = MockResponse.Builder().code(code).build()

    private var counter = 0

    @Synchronized
    private fun newId(prefix: String): String = prefix + (++counter).toString().padStart(31, '0')

    companion object {
        const val FILMS_LIBRARY = "1f000000000000000000000000000001"
        const val SERIES_LIBRARY = "1f000000000000000000000000000002"

        /** Milestone 1's constructor for a plain film. */
        @Suppress("FunctionName")
        fun Film(id: String, name: String, runTimeTicks: Long, videoCodec: String, width: Int, height: Int) =
            Item(id, name, runTimeTicks = runTimeTicks, videoCodec = videoCodec, width = width, height = height, libraryId = FILMS_LIBRARY)

        val TEXT_SUBTITLES = setOf("srt", "subrip", "ass", "ssa", "vtt", "webvtt")

        val GENRES = listOf("Action", "Comedy", "Drama", "Thriller", "Science Fiction", "Horror", "Romance", "Animation", "Documentary", "Crime", "Fantasy", "Mystery")
        private val WORDS = listOf("Stille", "Nord", "Licht", "Grat", "See", "Sand", "Meer", "Zimmer", "Nacht", "Schicht", "Förster", "Perihel", "Ufer", "Feuer", "Wind", "Spur")
        private val PEOPLE = listOf("Ada Berg", "Ben Kraus", "Clara Moll", "Dario Fuchs", "Eva Lind", "Felix Roth", "Greta Haas", "Hugo Brandt", "Ida Sommer", "Jon Weiss")

        /** 1x1 transparent PNG. */
        const val PHOTO_LIBRARY = "9f000000000000000000000000000001"
        val PNG: ByteArray = java.util.Base64.getDecoder()
            .decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=")
    }
}
