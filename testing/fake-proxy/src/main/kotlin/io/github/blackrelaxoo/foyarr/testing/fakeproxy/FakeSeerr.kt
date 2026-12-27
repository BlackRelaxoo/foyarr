package io.github.blackrelaxoo.foyarr.testing.fakeproxy

import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest

/** Jellyseerr as Foyarr uses it, answering like the real source (server/routes of seerr-team/seerr). */
class FakeSeerr(val apiKey: String = "seerr-key-for-tests") {
    data class Title(val id: Int, val type: String, val name: String, val date: String, var status: Int? = null, var requestStatus: Int? = null)
    data class Asked(val userId: Int, val type: String, val id: Int, val allSeasons: Boolean)

    /** Jellyfin user id to Jellyseerr's number. */
    val users = mutableMapOf<String, Int>()

    /** Older versions have no `/user/jellyfin/{id}` and refuse to sort trends by kind. */
    var old = false

    /** Users who may not ask. */
    val forbidden = mutableSetOf<Int>()
    val titles = CopyOnWriteArrayList(listOf(Title(9001, "movie", "Sternwarte", "2026-05-01"), Title(9002, "tv", "Sternwarte: Die Serie", "2025-01-10")))
    val requests = CopyOnWriteArrayList<Asked>()

    /** What the world watches: "movie", "tv" or "person" and TMDB's number, first first. */
    val trending = CopyOnWriteArrayList<Pair<String, Int>>()
    val received = CopyOnWriteArrayList<RecordedRequest>()

    fun handle(request: RecordedRequest): MockResponse {
        received += request
        val path = request.url.encodedPath.removePrefix("/api/v1")
        if (path == "/status") return json(200, """{"version":"3.0.0","commitTag":"local"}""")
        // Like checkUser: without the right key there is no user, and every route says 403.
        if (request.headers["X-Api-Key"] != apiKey) return json(403, """{"status":403,"error":"You do not have permission to access this endpoint"}""")
        val user = request.headers["X-Api-User"]?.toInt() ?: 1
        val item = Regex("/(movie|tv)/(\\d+)").matchEntire(path)?.destructured?.let { (type, id) -> titles.firstOrNull { it.type == type && it.id == id.toInt() } }
        return when {
            path == "/auth/me" -> json(200, """{"id":$user}""")
            path == "/search" -> {
                val term = request.url.queryParameter("query").orEmpty()
                val found = titles.filter { it.name.contains(term, ignoreCase = true) }.joinToString(",") { t ->
                    val names = if (t.type == "movie") """"title":"${t.name}","releaseDate":"${t.date}"""" else """"name":"${t.name}","firstAirDate":"${t.date}""""
                    """{"id":${t.id},"mediaType":"${t.type}",$names,"overview":"Ein Observatorium am Meer.","posterPath":"/p${t.id}.jpg"${info(t)}}"""
                }
                json(200, """{"page":1,"totalPages":1,"totalResults":1,"results":[$found${if (found.isEmpty()) "" else ","}{"id":5,"mediaType":"person","name":"Mira Stern"}]}""")
            }
            path == "/discover/trending" -> trends(request)
            path.startsWith("/user/jellyfin/") && !old -> users[path.substringAfterLast('/')]?.let { json(200, """{"id":$it}""") } ?: json(404, """{"message":"User not found."}""")
            path == "/user" -> json(200, """{"pageInfo":{},"results":[${users.entries.joinToString(",") { """{"id":${it.value},"jellyfinUserId":"${it.key}"}""" }}]}""")
            path == "/request" && request.method == "POST" -> {
                val body = request.body?.utf8().orEmpty()
                val id = Regex("\"mediaId\":(\\d+)").find(body)!!.groupValues[1].toInt()
                val type = Regex("\"mediaType\":\"(\\w+)\"").find(body)!!.groupValues[1]
                val title = titles.first { it.id == id && it.type == type }
                when {
                    user in forbidden -> json(403, """{"message":"You do not have permission"}""")
                    title.status != null -> json(409, """{"message":"Request for this media already exists."}""")
                    else -> {
                        requests += Asked(user, type, id, "\"seasons\":\"all\"" in body)
                        title.status = 2
                        title.requestStatus = 1
                        json(201, """{"id":1,"status":1}""")
                    }
                }
            }
            item != null -> json(200, """{"id":${item.id}${info(item)}}""")
            else -> json(404, """{"message":"not found"}""")
        }
    }

    private fun trends(request: RecordedRequest): MockResponse {
        // Seerr checks requests against its API description: parameters it does not list are an error.
        if (old && request.url.queryParameterNames.any { it !in setOf("page", "language") }) return json(400, """{"message":"Unknown query parameter 'mediaType'","errors":[]}""")
        // Without a page it asks TMDB for page "NaN".
        val page = request.url.queryParameter("page")?.toIntOrNull() ?: return json(500, """{"message":"Unable to retrieve trending items."}""")
        val kind = request.url.queryParameter("mediaType") ?: "all"
        val list = trending.filter { kind == "all" || it.first == kind }
        val results = list.drop((page - 1) * 20).take(20).joinToString(",") { (type, id) -> """{"id":$id,"mediaType":"$type","${if (type == "movie") "title" else "name"}":"Trend $id"}""" }
        return json(200, """{"page":$page,"totalPages":${(list.size + 19) / 20},"totalResults":${list.size},"results":[$results]}""")
    }

    private fun info(title: Title) = title.status?.let { s -> ""","mediaInfo":{"tmdbId":${title.id},"status":$s,"requests":[${title.requestStatus?.let { """{"id":1,"status":$it}""" }.orEmpty()}]}""" }.orEmpty()

    private fun json(code: Int, body: String) = MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()
}
