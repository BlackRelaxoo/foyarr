package io.github.blackrelaxoo.foyarr.testing.fakeproxy

import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest

/** Seerr (formerly Jellyseerr) as Foyarr uses it, answering like the real source (server/routes of seerr-team/seerr). */
class FakeSeerr(val apiKey: String = "seerr-key-for-tests") {
    /**
     * A title TMDB knows. [status] is Seerr's media status: 2 pending, 3 processing, 4 partly here,
     * 5 here, 6 blocklisted, 7 deleted; null while Seerr never heard of it.
     */
    class Title(
        val id: Int,
        val type: String,
        val name: String,
        /** Films: the cinema. Series: the first episode. */
        val date: String?,
        @Volatile var status: Int? = null,
        val seasons: List<Season> = emptyList(),
        /** TMDB's releases: country, type (3 cinema, 4 digital, 5 disc) and day. */
        val releases: List<Triple<String, Int, String>> = emptyList(),
        val runtime: Int = 104,
        /** The streaming services that have it. */
        val services: Set<Int> = emptySet(),
        val overview: String = "Ein Observatorium am Meer.",
    ) {
        val downloads = CopyOnWriteArrayList<Download>()

        /** When it was added to the library. */
        @Volatile var addedAt: String? = null
    }

    class Season(val number: Int, val episodes: Int, val date: String?, @Volatile var status: Int? = null)

    /** An entry of Radarr's or Sonarr's queue, as Seerr passes it on. A season pack is there once per episode. */
    data class Download(val id: String, val status: String, val size: Long, val left: Long, val timeLeft: String?, val season: Int? = null, val episode: Int? = null)

    /** [status]: 1 pending, 2 approved, 3 declined, 4 failed, 5 completed. */
    class Asked(val requestId: Int, val userId: Int, val type: String, val id: Int, val seasons: List<Int> = emptyList(), @Volatile var status: Int = 1, val is4k: Boolean = false, val createdAt: String = "2026-12-27T19:02:11.000Z") {
        @Volatile var updatedAt: String = createdAt
    }

    /** Jellyfin user id to Seerr's number. */
    val users = mutableMapOf<String, Int>()

    /** What a user may do; without an entry they may ask for everything. 1 is the admin whose key it is. */
    val permissions = mutableMapOf(1 to ADMIN)

    /** How many films, and how many seasons, a user may ask for within a week. */
    val filmLimit = mutableMapOf<Int, Int>()
    val seasonLimit = mutableMapOf<Int, Int>()

    /** Older versions have no `/user/jellyfin/{id}` and refuse to sort trends by kind. */
    var old = false

    /** "Enable Image Caching", off unless an admin switched it on. */
    var cacheImages = false
    var partialRequests = true
    var specials = false

    /** Users whose requests need nobody's approval. */
    val autoApproved = mutableSetOf<Int>()
    val titles = CopyOnWriteArrayList(listOf(Title(9001, "movie", "Sternwarte", "2026-05-01"), Title(9002, "tv", "Sternwarte: Die Serie", "2025-01-10", seasons = listOf(Season(1, 8, "2025-01-10")))))
    val requests = CopyOnWriteArrayList<Asked>()

    /** What the world watches: "movie", "tv" or "person" and TMDB's number, first first. */
    val trending = CopyOnWriteArrayList<Pair<String, Int>>()

    /** Not out yet, most popular first. */
    val upcoming = CopyOnWriteArrayList<Pair<String, Int>>()

    /** Streaming services by TMDB's number, the most important first. */
    val services = linkedMapOf<Int, String>()
    val received = CopyOnWriteArrayList<RecordedRequest>()

    fun title(type: String, id: Int): Title = titles.first { it.type == type && it.id == id }

    /** An admin or Radarr moves a request on: 2 approved (and searched for), 3 declined, 5 here. */
    fun decide(request: Asked, status: Int, at: String = Instant.now().toString()) {
        request.status = status
        request.updatedAt = at
        val title = title(request.type, request.id)
        val media = when (status) { 2 -> 3; 5 -> 5; else -> if (status == 3) null else title.status }
        title.seasons.filter { it.number in request.seasons }.forEach { it.status = media }
        title.status = if (request.type == "movie" || title.seasons.all { it.status == media }) media else if (status == 5) 4 else title.status
    }

    fun handle(request: RecordedRequest): MockResponse {
        received += request
        if (request.url.encodedPath.startsWith("/imageproxy/")) {
            return if (cacheImages) MockResponse.Builder().code(200).addHeader("Content-Type", "image/png").body(okio.Buffer().write(FakeJellyfin.PNG)).build() else error(404, "Image caching is disabled.")
        }
        val path = request.url.encodedPath.removePrefix("/api/v1")
        // Seerr checks requests against its API description: parameters it does not list are an error.
        parameters(path)?.let { known -> request.url.queryParameterNames.firstOrNull { it !in known }?.let { return error(400, "Unknown query parameter '$it'") } }
        if (path == "/status") return json { put("version", if (old) "2.7.3" else "3.5.2"); put("commitTag", "local") }
        if (path == "/settings/public") return json { put("initialized", true); put("partialRequestsEnabled", partialRequests); put("enableSpecialEpisodes", specials); put("cacheImages", cacheImages); put("streamingRegion", "DE") }
        // Like checkUser: without the right key there is no user, and every route says 403.
        if (request.headers["X-Api-Key"] != apiKey) return error(403, "You do not have permission to access this endpoint")
        val user = request.headers["X-Api-User"]?.toInt() ?: 1
        val url = request.url
        fun page() = url.queryParameter("page")?.toIntOrNull()
        return when {
            path == "/auth/me" -> json { put("id", user); put("permissions", permission(user)) }
            path == "/search" -> {
                val term = url.queryParameter("query").orEmpty()
                val found = titles.filter { it.name.contains(term, ignoreCase = true) }.map { inList(it) }
                list(found + buildJsonObject { put("id", 5); put("mediaType", "person"); put("name", "Mira Stern") }, 1)
            }
            path == "/discover/trending" -> {
                val kind = url.queryParameter("mediaType") ?: "all"
                // Without a page it asks TMDB for page "NaN".
                val page = page() ?: return error(500, "Unable to retrieve trending items.")
                list(trending.filter { kind == "all" || it.first == kind }.map { (type, id) -> known(type, id) }, page)
            }
            path == "/discover/movies/upcoming" || path == "/discover/tv/upcoming" -> {
                val type = if ("movies" in path) "movie" else "tv"
                list(upcoming.filter { it.first == type }.map { (type, id) -> known(type, id) }, page() ?: return error(500, "Unable to retrieve upcoming titles."))
            }
            path == "/discover/movies" || path == "/discover/tv" -> {
                val type = if (path.endsWith("movies")) "movie" else "tv"
                if (url.queryParameter("watchRegion").isNullOrEmpty()) return error(500, "TMDB wants a region")
                // "language" filters by the original language, and nothing here was made in the TV's.
                val service = url.queryParameter("watchProviders")?.toInt()
                list(if (url.queryParameter("language") != null) emptyList() else titles.filter { it.type == type && service in it.services }.map { inList(it) }, page() ?: 1)
            }
            path == "/watchproviders/movies" || path == "/watchproviders/tv" -> answer(200, buildJsonArray {
                // TMDB's own order is not by importance.
                services.entries.withIndex().reversed().forEach { (index, service) -> addJsonObject { put("displayPriority", index); put("id", service.key); put("name", service.value); put("logoPath", "/s${service.key}.jpg") } }
            })
            path.startsWith("/user/jellyfin/") && !old -> users[path.substringAfterLast('/')]?.let { id -> json { put("id", id) } } ?: error(404, "User not found.")
            path == "/user" -> json { putJsonObject("pageInfo") {}; putJsonArray("results") { users.forEach { (jellyfin, id) -> addJsonObject { put("id", id); put("jellyfinUserId", jellyfin) } } } }
            path.matches(Regex("/user/\\d+/quota")) -> {
                val id = path.split('/')[2].toInt()
                if (id != user && user != 1) return error(403, "You do not have permission to view this user's request limits.")
                json { put("movie", quota(filmLimit[id], usedFilms(id))); put("tv", quota(seasonLimit[id], usedSeasons(id))) }
            }
            path == "/request" && request.method == "POST" -> ask(user, parse(request.body?.utf8().orEmpty()))
            path == "/request" -> {
                val of = url.queryParameter("requestedBy")?.toInt()
                if (of != null && of != user && permission(user) and ADMIN == 0L) return error(403, "You do not have permission to view this user's requests.")
                val all = requests.filter { if (permission(user) and ADMIN != 0L) of == null || it.userId == of else it.userId == user }
                    // Blocklisted titles are never in it.
                    .filter { title(it.type, it.id).status != 6 }.sortedByDescending { it.requestId }
                val take = url.queryParameter("take")?.toInt() ?: 10
                json {
                    putJsonObject("pageInfo") { put("pages", (all.size + take - 1) / take); put("pageSize", take); put("results", all.size); put("page", 1) }
                    putJsonArray("results") { all.drop(url.queryParameter("skip")?.toInt() ?: 0).take(take).forEach { add(requestJson(it, withMedia = true)) } }
                }
            }
            else -> Regex("/(movie|tv)/(\\d+)").matchEntire(path)?.destructured?.let { (type, id) -> titles.firstOrNull { it.type == type && it.id == id.toInt() } }
                ?.let { answer(200, page(it)) } ?: error(if (path.startsWith("/movie/") || path.startsWith("/tv/")) 500 else 404, "Unable to retrieve it.")
        }
    }

    private fun parameters(path: String): Set<String>? = when (path) {
        "/search" -> setOf("query", "page", "language")
        "/discover/trending" -> if (old) setOf("page", "language") else setOf("page", "language", "mediaType", "timeWindow")
        "/discover/movies/upcoming", "/discover/tv/upcoming" -> setOf("page", "language")
        "/discover/movies", "/discover/tv" -> setOf("page", "language", "genre", "sortBy", "watchRegion", "watchProviders")
        "/watchproviders/movies", "/watchproviders/tv" -> setOf("watchRegion")
        "/request" -> setOf("take", "skip", "filter", "sort", "sortDirection", "requestedBy", "mediaType")
        "/settings/public", "/status", "/auth/me" -> emptySet()
        else -> if (path.startsWith("/movie/") || path.startsWith("/tv/")) setOf("language") else null
    }

    private fun permission(user: Int): Long = permissions[user] ?: REQUEST

    private fun usedFilms(user: Int) = requests.count { it.userId == user && it.type == "movie" && it.status != 3 }
    private fun usedSeasons(user: Int) = requests.filter { it.userId == user && it.type == "tv" && it.status != 3 }.sumOf { it.seasons.size }

    private fun quota(limit: Int?, used: Int) = buildJsonObject {
        put("days", if (limit == null) 0 else 7)
        limit?.let { put("limit", it) }
        put("used", used)
        limit?.let { put("remaining", (it - used).coerceAtLeast(0)) }
        put("restricted", limit != null && used >= limit)
    }

    /** MediaRequest.request(): permission, quota, blocklist, duplicates, and what is left of the seasons. */
    private fun ask(user: Int, body: JsonObject): MockResponse {
        val type = body.string("mediaType")!!
        val film = type == "movie"
        val title = titles.firstOrNull { it.type == type && it.id == body.int("mediaId") } ?: return error(500, "Unable to load it from TMDB.")
        if (permission(user) and (ADMIN or REQUEST or if (film) REQUEST_FILMS else REQUEST_SERIES) == 0L) return error(403, "You do not have permission to make ${if (film) "movie" else "series"} requests.")
        if (film && filmLimit[user]?.let { usedFilms(user) >= it } == true) return error(403, "Movie Quota exceeded.")
        if (!film && seasonLimit[user]?.let { usedSeasons(user) >= it } == true) return error(403, "Series Quota exceeded.")
        if (title.status == 6) return error(403, "This media is blocklisted.")
        val before = requests.filter { it.type == type && it.id == title.id && it.status !in setOf(3, 5) }
        if (film && before.isNotEmpty()) return error(409, "Request for this media already exists.")
        val wanted = when (val seasons = body["seasons"]) {
            is JsonArray -> seasons.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
            null -> if (film) emptyList() else return error(500, "Cannot read properties of undefined (reading 'filter')")
            else -> title.seasons.filter { it.number != 0 && it.episodes > 0 }.map { it.number }
        }
        val taken = before.flatMap { it.seasons } + title.seasons.filter { it.status != null && it.status != 1 && it.status != 7 }.map { it.number }
        val seasons = wanted.filter { it !in taken }
        if (!film && seasons.isEmpty()) return error(202, "No seasons available to request")
        if (!film && seasonLimit[user]?.let { usedSeasons(user) + seasons.size > it } == true) return error(403, "Series Quota exceeded.")
        val approved = user in autoApproved || permission(user) and ADMIN != 0L
        val asked = Asked(requests.size + 41, user, type, title.id, seasons, status = if (approved) 2 else 1, createdAt = Instant.now().toString())
        requests += asked
        if (approved) decide(asked, 2, asked.createdAt) else if (title.status == null || title.status == 7) title.status = 2
        return answer(201, requestJson(asked, withMedia = true))
    }

    private fun requestJson(asked: Asked, withMedia: Boolean): JsonObject = buildJsonObject {
        val title = title(asked.type, asked.id)
        put("id", asked.requestId)
        put("status", asked.status)
        put("createdAt", asked.createdAt)
        put("updatedAt", asked.updatedAt)
        put("type", asked.type)
        put("is4k", asked.is4k)
        putJsonObject("requestedBy") { put("id", asked.userId) }
        putJsonArray("seasons") { asked.seasons.forEach { addJsonObject { put("seasonNumber", it); put("status", asked.status) } } }
        if (withMedia) put("media", media(title, asked.is4k))
    }

    private fun media(title: Title, is4k: Boolean = false): JsonObject = buildJsonObject {
        put("mediaType", title.type)
        put("tmdbId", title.id)
        put("status", if (is4k) 1 else title.status ?: 1)
        put("status4k", if (is4k) title.status ?: 1 else 1)
        put("mediaAddedAt", title.addedAt)
        put("lastSeasonChange", title.addedAt ?: "2026-01-01T00:00:00.000Z")
        putJsonArray("seasons") { title.seasons.filter { it.status != null }.forEach { addJsonObject { put("seasonNumber", it.number); put("status", it.status); put("status4k", 1) } } }
        putJsonArray(if (is4k) "downloadStatus4k" else "downloadStatus") {
            title.downloads.forEach { download ->
                addJsonObject {
                    put("downloadId", download.id)
                    put("status", download.status)
                    put("size", download.size)
                    put("sizeLeft", download.left)
                    download.timeLeft?.let { put("timeLeft", it) }
                    put("title", "Something.2026.1080p.WEB")
                    if (download.season != null) putJsonObject("episode") { put("seasonNumber", download.season); put("episodeNumber", download.episode) }
                }
            }
        }
        putJsonArray(if (is4k) "downloadStatus" else "downloadStatus4k") {}
    }

    /** Seerr's page about a title. */
    private fun page(title: Title): JsonObject = buildJsonObject {
        names(title)
        put("overview", title.overview)
        put("voteAverage", 7.8)
        put("voteCount", 120)
        putJsonArray("genres") { addJsonObject { put("id", 18); put("name", "Drama") } }
        if (title.type == "movie") {
            put("runtime", title.runtime)
            putJsonObject("releases") {
                putJsonArray("results") {
                    title.releases.groupBy { it.first }.forEach { (country, dates) ->
                        addJsonObject {
                            put("iso_3166_1", country)
                            putJsonArray("release_dates") { dates.forEach { (_, type, day) -> addJsonObject { put("type", type); put("release_date", "${day}T00:00:00.000Z") } } }
                        }
                    }
                }
            }
        } else {
            putJsonArray("episodeRunTime") { add(48) }
            val today = java.time.LocalDate.now().toString()
            title.seasons.filter { it.number > 0 && it.date != null && it.date <= today }.maxByOrNull { it.number }?.let { last ->
                putJsonObject("lastEpisodeToAir") { put("seasonNumber", last.number); put("episodeNumber", last.episodes); put("airDate", last.date) }
            }
            putJsonArray("seasons") { title.seasons.forEach { addJsonObject { put("seasonNumber", it.number); put("episodeCount", it.episodes); put("name", "Staffel ${it.number}"); put("airDate", it.date) } } }
        }
        val asked = requests.filter { it.type == title.type && it.id == title.id }
        if (title.status != null || asked.isNotEmpty()) {
            put("mediaInfo", JsonObject(media(title) + ("requests" to JsonArray(asked.map { requestJson(it, withMedia = false) }))))
        }
    }

    private fun known(type: String, id: Int): JsonObject = titles.firstOrNull { it.type == type && it.id == id }?.let(::inList)
        ?: buildJsonObject { put("id", id); put("mediaType", type); put(if (type == "movie") "title" else "name", "Trend $id") }

    /** A title in a list: what Seerr knows about it, but not who asked for it. */
    private fun inList(title: Title): JsonObject = buildJsonObject {
        names(title)
        put("mediaType", title.type)
        put("overview", title.overview)
        if (title.status != null) put("mediaInfo", media(title))
    }

    private fun JsonObjectBuilder.names(title: Title) {
        put("id", title.id)
        put(if (title.type == "movie") "title" else "name", title.name)
        put(if (title.type == "movie") "releaseDate" else "firstAirDate", title.date.orEmpty())
        put("posterPath", "/p${title.id}.jpg")
        put("backdropPath", "/b${title.id}.jpg")
    }

    private fun list(all: List<JsonElement>, page: Int): MockResponse = json {
        put("page", page)
        put("totalPages", ((all.size + PAGE - 1) / PAGE).coerceAtLeast(1))
        put("totalResults", all.size)
        put("results", JsonArray(all.drop((page - 1) * PAGE).take(PAGE)))
    }

    private fun json(build: JsonObjectBuilder.() -> Unit) = answer(200, buildJsonObject(build))
    private fun error(code: Int, message: String) = answer(code, buildJsonObject { put("status", code); put("message", message) })
    private fun answer(code: Int, body: JsonElement) = MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body.toString()).build()
    private fun parse(text: String): JsonObject = kotlinx.serialization.json.Json.parseToJsonElement(text).jsonObject
    private fun JsonObject.string(name: String) = (this[name] as? JsonPrimitive)?.content
    private fun JsonObject.int(name: String) = (this[name] as? JsonPrimitive)?.intOrNull

    companion object {
        const val ADMIN = 2L
        const val REQUEST = 32L
        const val REQUEST_FILMS = 262_144L
        const val REQUEST_SERIES = 524_288L
        private const val PAGE = 20
    }
}
