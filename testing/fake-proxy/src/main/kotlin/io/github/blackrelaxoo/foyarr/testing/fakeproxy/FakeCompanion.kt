package io.github.blackrelaxoo.foyarr.testing.fakeproxy

import java.time.Duration
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest

/**
 * The plugin "Foyarr Companion" on [jellyfin], answering exactly as version 1 of its contract says
 * (`docs/API.md` in BlackRelaxoo/foyarr-companion): every field of the contract is always there, what
 * is unknown is null, and a wrong parameter is a 400. The plugin itself was not built yet when this was
 * written, so this is what the app is tested against.
 */
class FakeCompanion(private val jellyfin: FakeJellyfin) {
    /** Runs before the answer about the person, to hold it back. */
    @Volatile var beforeMe: () -> Unit = {}

    data class Download(val status: String = "downloading", val percent: Int = 0, val secondsLeft: Long? = null, val count: Int = 1)
    data class Release(val date: String, val kind: String, val region: String? = "DE")
    data class Season(
        val number: Int,
        val state: String,
        val total: Int = 10,
        val here: Int? = 0,
        val downloading: Int = 0,
        val airDate: String? = "2025-01-10",
        val download: Download? = null,
        val release: Release? = null,
        val requestedByMe: Boolean = false,
        val requestable: Boolean = state == "none",
    )

    data class Title(
        val type: String,
        val tmdbId: Int,
        val title: String,
        val date: String? = "2026-05-01",
        val overview: String? = "Ein Observatorium am Meer.",
        val state: String = "none",
        val download: Download? = null,
        val release: Release? = null,
        val seasons: List<Season>? = null,
        val requestable: Boolean = state == "none",
        val runtime: Int? = 104,
        val rating: Double? = 7.8,
        val genres: List<String> = listOf("Drama"),
        /** As the plugin works it out: from [state], unless it says something else. */
        val availability: String = when (state) {
            "none", "declined", "removed" -> "none"
            "available", "partly_available", "blocked" -> state
            else -> "requested"
        },
    )

    data class Request(
        val id: Int,
        val userId: String,
        val type: String,
        val tmdbId: Int,
        val state: String,
        val download: Download? = null,
        val release: Release? = null,
        val seasons: List<Season>? = null,
        val requestedAt: Instant = Instant.parse("2026-12-27T19:02:11Z"),
        val availableAt: Instant? = null,
        /** Seerr could not load the title just now. */
        val unnamed: Boolean = false,
        val is4k: Boolean = false,
    )

    data class Quota(val limit: Int, val used: Int, val days: Int? = 7)
    data class Person(val movies: Boolean = true, val series: Boolean = true, val wholeSeriesOnly: Boolean = false, val movieQuota: Quota? = null, val seriesQuota: Quota? = null, val autoApproved: Boolean = false)
    data class Arrival(val key: String, val userId: String, val type: String, val tmdbId: Int, val at: Instant, val seasons: List<Int>? = null, val complete: Boolean = true)

    @Volatile var version = "0.1.0-alpha.1"
    @Volatile var apiVersions = listOf(1)
    @Volatile var features = ALL_FEATURES
    @Volatile var seerr = "ok"

    /** What every question that needs Seerr is answered with: `seerr_unreachable` and the like. */
    @Volatile var trouble: String? = null

    /** The next answers are 429 with this many seconds to wait. */
    @Volatile var tooMany = 0
    @Volatile var retryAfter = 1

    /** Who is known to Seerr, by Jellyfin's user id. */
    val people = java.util.concurrent.ConcurrentHashMap<String, Person>()
    val titles = CopyOnWriteArrayList<Title>()
    val requests = CopyOnWriteArrayList<Request>()
    val arrivals = CopyOnWriteArrayList<Arrival>()

    /** The rows of the Discover page, as type and number. */
    val comingSoon = CopyOnWriteArrayList<Pair<String, Int>>()
    val trending = CopyOnWriteArrayList<Pair<String, Int>>()

    /** Streaming services and what is popular on them, the most important first. */
    val services = java.util.Collections.synchronizedMap(linkedMapOf<Int, String>())
    val popular = java.util.concurrent.ConcurrentHashMap<Int, List<Pair<String, Int>>>()

    /** What the world watches, for the Top 10. */
    val trends = CopyOnWriteArrayList<Pair<String, Int>>()

    /** The server's clock. */
    @Volatile var now: () -> Instant = Instant::now
    val received = CopyOnWriteArrayList<RecordedRequest>()

    fun title(type: String, id: Int): Title = titles.first { it.type == type && it.tmdbId == id }
    fun change(type: String, id: Int, edit: (Title) -> Title) = titles.replaceAll { if (it.type == type && it.tmdbId == id) edit(it) else it }
    fun change(request: Int, edit: (Request) -> Request) = requests.replaceAll { if (it.id == request) edit(it) else it }

    /** [userId] is the person Jellyfin's token belongs to; null: not signed in. */
    fun handle(request: RecordedRequest, userId: String?): MockResponse {
        received += request
        if (userId == null) return MockResponse.Builder().code(401).build()
        if (tooMany > 0) {
            tooMany--
            return error(429, "too_many_requests").newBuilder().addHeader("Retry-After", retryAfter.toString()).build()
        }
        val path = request.url.encodedPath.removePrefix("/FoyarrCompanion")
        if (path == "/capabilities") {
            return json(200) {
                put("name", "Foyarr Companion")
                put("version", version)
                put("apiVersions", JsonArray(apiVersions.map(::JsonPrimitive)))
                put("features", JsonArray(features.map(::JsonPrimitive)))
                putJsonObject("seerr") { put("status", seerr) }
            }
        }
        val url = request.url
        url.queryParameter("language")?.let { if (!it.matches(Regex("[a-z]{2}(-[A-Z]{2})?"))) return invalid("language") }
        url.queryParameter("region")?.let { if (!it.matches(Regex("[A-Z]{2}"))) return invalid("region") }
        val page = (url.queryParameter("page") ?: "1").toIntOrNull()?.takeIf { it >= 1 } ?: return invalid("page")
        if (path.startsWith("/v1/images/")) {
            val (size, _) = Regex("/v1/images/([a-z-]+)/([\\w.-]+)").matchEntire(path)?.destructured ?: return error(404, "image_not_found")
            if ("images" !in features || size !in SIZES) return error(404, "image_not_found")
            return MockResponse.Builder().code(200).addHeader("Content-Type", "image/png").addHeader("Cache-Control", "private, max-age=86400").body(okio.Buffer().write(jellyfin.pictures("outside") ?: FakeJellyfin.PNG)).build()
        }
        val person = people[userId]
        if (path == "/v1/me") {
            beforeMe()
            return me(person)
        }
        if (path == "/v1/trends") return trends(url.queryParameter("type") ?: "all", (url.queryParameter("limit") ?: "10").toIntOrNull()?.takeIf { it in 1..50 } ?: return invalid("limit"))
        trouble?.let { return error(424, it) }
        person ?: return error(403, "user_unknown")
        return when {
            path == "/v1/search" -> {
                val query = url.queryParameter("query")?.takeIf { it.length in 1..200 } ?: return invalid("query")
                list(titles.filter { it.title.contains(query, ignoreCase = true) }.map { inList(it, userId) }, page)
            }
            path.startsWith("/v1/titles/") -> {
                val (type, id) = Regex("/v1/titles/(movie|series)/(\\d+)").matchEntire(path)?.destructured ?: return invalid("type")
                val title = titles.firstOrNull { it.type == type && it.tmdbId == id.toInt() } ?: return error(424, "seerr_error")
                json(200) {
                    inList(title, userId).forEach { (name, value) -> put(name, value) }
                    put("genres", JsonArray(title.genres.map(::JsonPrimitive)))
                    put("runtimeMinutes", title.runtime)
                    put("rating", title.rating)
                    put("state", title.state)
                    put("requestable", title.seasons?.any { it.requestable } ?: title.requestable)
                    progress(title.download, title.release, title.seasons)
                }
            }
            path == "/v1/requests" && request.method == "POST" -> ask(userId, person, request.body?.utf8().orEmpty())
            path == "/v1/requests" -> {
                val filter = url.queryParameter("filter") ?: "all"
                if (filter !in setOf("all", "open")) return invalid("filter")
                val limit = (url.queryParameter("limit") ?: "20").toIntOrNull()?.takeIf { it in 1..50 } ?: return invalid("limit")
                val own = requests.filter { it.userId == userId && (filter == "all" || it.state !in setOf("available", "declined", "removed")) }.sortedByDescending { it.id }
                list(own.map(::requestJson), page, limit)
            }
            path == "/v1/arrivals" -> arrivals(userId, url.queryParameter("since"))
            path == "/v1/discover/coming-soon" -> {
                val type = type(url.queryParameter("type") ?: "movie", all = false) ?: return invalid("type")
                list(row(comingSoon, type, userId) { it != "available" && it != "partly_available" }, page)
            }
            path == "/v1/discover/trending" -> {
                val type = type(url.queryParameter("type") ?: "all", all = true) ?: return invalid("type")
                list(row(trending, type, userId) { it != "available" && it != "partly_available" }, page)
            }
            path == "/v1/discover/services" -> {
                type(url.queryParameter("type") ?: "movie", all = false) ?: return invalid("type")
                json(200) {
                    put("region", url.queryParameter("region") ?: "DE")
                    putJsonArray("items") { services.forEach { (id, name) -> add(buildJsonObject { put("id", id); put("name", name); put("logo", image("logo", "s$id")) }) } }
                }
            }
            path.startsWith("/v1/discover/service/") -> {
                val type = type(url.queryParameter("type") ?: "movie", all = false) ?: return invalid("type")
                list(row(popular[path.substringAfterLast('/').toIntOrNull()].orEmpty(), type, userId) { true }, page)
            }
            else -> MockResponse.Builder().code(404).build()
        }
    }

    private fun me(person: Person?) = json(200) {
        put("known", person != null)
        if (person == null) {
            listOf("canRequest", "autoApproved", "wholeSeriesOnly", "quota").forEach { put(it, JsonNull) }
        } else {
            putJsonObject("canRequest") { put("movie", person.movies); put("series", person.series) }
            putJsonObject("autoApproved") { put("movie", person.autoApproved); put("series", person.autoApproved) }
            put("wholeSeriesOnly", person.wholeSeriesOnly)
            putJsonObject("quota") { put("movie", quota(person.movieQuota)); put("series", quota(person.seriesQuota)) }
        }
    }

    private fun quota(quota: Quota?): JsonElement = if (quota == null) JsonNull else buildJsonObject {
        put("limit", quota.limit)
        put("days", quota.days)
        put("used", quota.used)
        put("remaining", (quota.limit - quota.used).coerceAtLeast(0))
    }

    private fun ask(userId: String, person: Person, text: String): MockResponse {
        val body = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return invalid("body")
        val type = (body["type"] as? JsonPrimitive)?.contentOrNull?.takeIf { it == "movie" || it == "series" } ?: return invalid("type")
        val id = (body["tmdbId"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: return invalid("tmdbId")
        val film = type == "movie"
        val seasons = body["seasons"]
        if (film && seasons != null) return invalid("seasons")
        val numbers = (seasons as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { number -> !number.isString }?.intOrNull ?: return invalid("seasons") }
        if (!film && (numbers?.let { it.size !in 1..100 || person.wholeSeriesOnly } ?: ((seasons as? JsonPrimitive)?.contentOrNull != "all"))) return invalid("seasons")
        if (if (film) !person.movies else !person.series) return error(403, "not_allowed")
        val title = titles.firstOrNull { it.type == type && it.tmdbId == id } ?: return error(424, "seerr_error")
        if (title.state == "blocked") return error(403, "blocked")
        val open = title.seasons.orEmpty().filter { it.number != 0 && it.requestable && (numbers == null || it.number in numbers) }
        if (film && title.state == "available") return error(409, "already_available")
        if (film && !title.requestable) return error(409, "already_requested")
        if (!film && open.isEmpty()) {
            val chosen = title.seasons.orEmpty().filter { it.number != 0 && (numbers == null || it.number in numbers) }
            return error(409, if (chosen.isNotEmpty() && chosen.all { it.state == "available" }) "already_available" else "already_requested")
        }
        val quota = if (film) person.movieQuota else person.seriesQuota
        if (quota != null && quota.used + (if (film) 1 else open.size) > quota.limit) return error(403, "quota_exceeded", quota(quota))
        val state = if (person.autoApproved) "searching" else "waiting"
        val asked = open.map { it.copy(state = state, requestedByMe = true, requestable = false) }
        val request = Request((requests.maxOfOrNull { it.id } ?: 40) + 1, userId, type, id, state, seasons = asked.takeUnless { film }, requestedAt = now())
        requests += request
        people[userId] = if (film) person.copy(movieQuota = quota?.copy(used = quota.used + 1)) else person.copy(seriesQuota = quota?.copy(used = quota.used + open.size))
        change(type, id) { old ->
            val all = old.seasons?.map { season -> asked.firstOrNull { it.number == season.number } ?: season }
            old.copy(state = if (all?.any { it.state == "available" || it.state == "partly_available" } == true) "partly_available" else state, availability = "requested", requestable = false, seasons = all)
        }
        return answer(201, requestJson(request))
    }

    private fun arrivals(userId: String, since: String?): MockResponse {
        val from = since?.let { runCatching { Instant.parse(it) }.getOrNull() ?: return invalid("since") }
        return json(200) {
            put("asOf", now().toString())
            putJsonArray("items") {
                // Neighbouring time spans overlap a little so that nothing gets lost.
                if (from != null) arrivals.filter { it.userId == userId && it.at >= from.minus(Duration.ofMinutes(2)) }.sortedBy { it.at }.forEach { arrival ->
                    add(
                        buildJsonObject {
                            val title = title(arrival.type, arrival.tmdbId)
                            put("key", arrival.key)
                            put("requestId", arrival.key.takeWhile(Char::isDigit).toInt())
                            put("type", arrival.type)
                            put("tmdbId", arrival.tmdbId)
                            put("title", title.title)
                            put("year", title.date?.take(4)?.toInt())
                            put("poster", image("poster", "p${title.tmdbId}"))
                            put("backdrop", image("backdrop", "b${title.tmdbId}"))
                            put("jellyfinItemId", inJellyfin(arrival.type, arrival.tmdbId))
                            put("seasons", arrival.seasons?.let { seasons -> JsonArray(seasons.map(::JsonPrimitive)) } ?: JsonNull)
                            put("complete", arrival.complete)
                            put("availableAt", arrival.at.toString())
                        },
                    )
                }
            }
        }
    }

    private fun trends(type: String, limit: Int): MockResponse {
        if (type !in setOf("all", "movie", "series")) return invalid("type")
        return json(200) {
            put("window", "week")
            put("asOf", now().toString())
            putJsonArray("items") {
                trends.withIndex().filter { type == "all" || it.value.first == type }.mapNotNull { (index, title) -> inJellyfin(title.first, title.second)?.let { Triple(index + 1, title, it) } }.take(limit)
                    .forEach { (rank, title, itemId) -> add(buildJsonObject { put("rank", rank); put("type", title.first); put("tmdbId", title.second); put("jellyfinItemId", itemId) }) }
            }
        }
    }

    private fun row(row: List<Pair<String, Int>>, type: String, userId: String, keep: (String) -> Boolean): List<JsonObject> =
        row.filter { type == "all" || it.first == type }.map { (type, id) -> title(type, id) }.filter { it.availability != "blocked" && keep(it.availability) }.map { inList(it, userId) }

    private fun type(type: String, all: Boolean): String? = type.takeIf { it == "movie" || it == "series" || (all && it == "all") }

    private fun inList(title: Title, userId: String): JsonObject = buildJsonObject {
        put("type", title.type)
        put("tmdbId", title.tmdbId)
        put("title", title.title)
        put("year", title.date?.take(4)?.toInt())
        put("releaseDate", title.date)
        put("overview", title.overview)
        put("poster", image("poster", "p${title.tmdbId}"))
        put("backdrop", image("backdrop", "b${title.tmdbId}"))
        put("availability", title.availability)
        put("requestedByMe", requests.any { it.userId == userId && it.type == title.type && it.tmdbId == title.tmdbId && it.state != "declined" })
        put("jellyfinItemId", inJellyfin(title.type, title.tmdbId))
    }

    private fun requestJson(request: Request): JsonObject = buildJsonObject {
        val title = title(request.type, request.tmdbId)
        put("id", request.id)
        put("type", request.type)
        put("tmdbId", request.tmdbId)
        put("title", title.title.takeUnless { request.unnamed })
        put("year", title.date?.take(4)?.toInt())
        put("poster", image("poster", "p${title.tmdbId}"))
        put("backdrop", image("backdrop", "b${title.tmdbId}"))
        put("jellyfinItemId", inJellyfin(request.type, request.tmdbId))
        put("is4k", request.is4k)
        put("requestedAt", request.requestedAt.toString())
        put("availableAt", request.availableAt?.toString())
        put("state", request.state)
        put("requestStatus", when (request.state) { "waiting" -> "pending"; "declined" -> "declined"; "failed" -> "failed"; "available" -> "completed"; else -> "approved" })
        put("mediaStatus", when (request.state) { "available" -> "available"; "waiting" -> "pending"; "declined", "none" -> "unknown"; "partly_available" -> "partly_available"; else -> "processing" })
        progress(request.download, request.release, request.seasons)
    }

    private fun JsonObjectBuilder.progress(download: Download?, release: Release?, seasons: List<Season>?) {
        put("download", download(download))
        put("release", release(release))
        put(
            "seasons",
            seasons?.let { list ->
                buildJsonArray {
                    list.forEach { season ->
                        add(
                            buildJsonObject {
                                put("number", season.number)
                                put("name", "Staffel ${season.number}")
                                put("airDate", season.airDate)
                                put("state", season.state)
                                putJsonObject("episodes") { put("total", season.total); put("aired", season.total); put("here", season.here); put("downloading", season.downloading) }
                                put("download", download(season.download))
                                put("release", release(season.release))
                                put("requestedByMe", season.requestedByMe)
                                put("requestable", season.requestable)
                            },
                        )
                    }
                }
            } ?: JsonNull,
        )
    }

    private fun download(download: Download?): JsonElement = if (download == null) JsonNull else buildJsonObject {
        put("status", download.status)
        put("percent", download.percent)
        put("secondsLeft", download.secondsLeft)
        put("count", download.count)
    }

    private fun release(release: Release?): JsonElement = if (release == null) JsonNull else buildJsonObject {
        put("date", release.date)
        put("kind", release.kind)
        put("region", release.region)
    }

    /** The film or series in Jellyfin, by TMDB's number. */
    private fun inJellyfin(type: String, tmdbId: Int): String? = jellyfin.items.firstOrNull { it.tmdb == tmdbId && it.type == if (type == "movie") "Movie" else "Series" }?.id

    private fun image(size: String, file: String): String? = "/FoyarrCompanion/v1/images/$size/$file.jpg".takeIf { "images" in features }

    private fun list(all: List<JsonObject>, page: Int, size: Int = PAGE) = json(200) {
        put("items", JsonArray(all.drop((page - 1) * size).take(size)))
        put("nextPage", (page + 1).takeIf { all.size > page * size })
    }

    private fun invalid(field: String) = error(400, "invalid_request", buildJsonObject { put("field", field) })
    private fun error(status: Int, code: String, details: JsonElement = JsonNull) = json(status) { putJsonObject("error") { put("code", code); put("message", "For logs only."); put("details", details) } }
    private fun json(code: Int, build: JsonObjectBuilder.() -> Unit) = answer(code, buildJsonObject(build))
    private fun answer(code: Int, body: JsonElement) = MockResponse.Builder().code(code).addHeader("Content-Type", "application/json; charset=utf-8").body(body.toString()).build()

    companion object {
        val ALL_FEATURES = listOf("search", "titles", "requests", "arrivals", "discover", "trends", "images")
        private val SIZES = setOf("poster", "poster-large", "backdrop", "backdrop-large", "logo")
        private const val PAGE = 20
    }
}
