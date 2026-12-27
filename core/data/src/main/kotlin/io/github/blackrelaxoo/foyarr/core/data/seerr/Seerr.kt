package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.network.NoJellyfinAuthorization
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallengeException
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.network.text
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** The Jellyseerr (now called Seerr) of one Jellyfin server: where it is and its API key. */
data class SeerrConfig(val address: ServerAddress, val apiKey: String) {
    override fun toString(): String = "SeerrConfig(<redacted>)"
}

/** Films and whole series can be asked for. */
@Serializable
enum class SeerrKind(val path: String) { FILM("movie"), SERIES("tv") }

/** How far a title is, from Jellyseerr's media status (constants/media.ts). */
enum class SeerrStatus {
    /** Nobody asked for it yet. */
    NONE, REQUESTED, PARTLY_HERE, HERE, BLOCKED;

    companion object {
        fun of(status: Int?): SeerrStatus = when (status) {
            2, 3 -> REQUESTED
            4 -> PARTLY_HERE
            5 -> HERE
            6 -> BLOCKED
            else -> NONE // unknown (1), deleted (7) or never heard of
        }
    }
}

/** A title from Jellyseerr's search. */
data class SeerrTitle(
    val id: Int,
    val kind: SeerrKind,
    val name: String,
    val year: Int? = null,
    val overview: String? = null,
    val posterPath: String? = null,
    val status: SeerrStatus = SeerrStatus.NONE,
) {
    val key: String get() = "${kind.path}-$id"
}

/** One page of TMDB's trending titles, first first, and how many pages there are. */
data class SeerrTrends(val titles: List<Pair<SeerrKind, Int>>, val pages: Int)

enum class SeerrCheck { OK, WRONG_KEY, NOT_SEERR, PROXY, UNREACHABLE }

enum class SeerrRequest {
    SENT,

    /** Someone asked before, or all of it is there. */
    ALREADY,

    /** Jellyseerr says no: missing permission, quota or a blocked title. */
    NOT_ALLOWED,

    /** The Jellyfin user is not known to Jellyseerr; asking as somebody else would be wrong. */
    NO_USER,
    FAILED,
}

/** What became of a request. */
enum class SeerrProgress { WAITING, ARRIVED, DECLINED, UNKNOWN }

/**
 * Jellyseerr's API, checked against the source of `seerr-team/seerr` (server/routes): the key goes
 * in `X-Api-Key`, and `X-Api-User` makes the request count as the person's own, with their
 * permissions and quota. [client] is the app's one client. If the proxy in front of Jellyseerr asks
 * for a sign-in, [signIn] tries once with the session the TV already has.
 */
class SeerrClient(
    client: OkHttpClient,
    private val config: SeerrConfig,
    private val jellyfinUserId: String?,
    private val language: String = "en",
    private val signIn: suspend (HttpUrl) -> Boolean = { false },
) {
    // The key must never follow a redirect to another host.
    private val client = client.newBuilder().followRedirects(false).build()
    private val api = config.address.baseUrl.newBuilder().addPathSegments("api/v1").build()
    private var userId: Int? = null

    /** "Save" in the settings: is this Jellyseerr, and does it take the key? */
    suspend fun check(): SeerrCheck = try {
        val status = call("status")
        when {
            status.code != 200 || (status.body as? JsonObject)?.containsKey("version") != true -> SeerrCheck.NOT_SEERR
            call("auth/me").code == 200 -> SeerrCheck.OK
            else -> SeerrCheck.WRONG_KEY
        }
    } catch (_: ProxyChallengeException) {
        SeerrCheck.PROXY
    } catch (e: IOException) {
        AppLog.w(TAG, "Not reachable: ${e.javaClass.simpleName}")
        SeerrCheck.UNREACHABLE
    }

    /** Films and series matching [term]; null when Jellyseerr did not answer. */
    suspend fun search(term: String): List<SeerrTitle>? = quiet {
        val answer = call("search") {
            // Jellyseerr refuses reserved characters, and "*" stays as it is in URLs.
            addQueryParameter("query", term.replace('*', ' ').trim())
            addQueryParameter("language", language)
        }
        if (answer.code != 200) return@quiet null
        (answer.body as? JsonObject)?.array("results").orEmpty().mapNotNull { title(it as? JsonObject ?: return@mapNotNull null) }
    }

    /**
     * What the world watches this week, from TMDB through Jellyseerr: of one [kind], or films and
     * series mixed. People are left out. Null when Jellyseerr did not answer.
     */
    suspend fun trending(kind: SeerrKind?, page: Int): SeerrTrends? = quiet {
        val plain: HttpUrl.Builder.() -> Unit = { addQueryParameter("page", page.toString()) }
        val answer = call("discover/trending") {
            plain()
            addQueryParameter("mediaType", kind?.path ?: "all")
            addQueryParameter("timeWindow", "week")
        }.let {
            // Older versions refuse what they do not know: they only have today's mixed list.
            if (it.code == 400) call("discover/trending", url = plain) else it
        }
        val body = answer.body as? JsonObject
        if (answer.code != 200 || body == null) return@quiet null
        val titles = body.array("results").orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { title ->
            val found = SeerrKind.entries.firstOrNull { it.path == title.string("mediaType") } ?: return@mapNotNull null
            title.int("id")?.takeIf { kind == null || kind == found }?.let { found to it }
        }
        SeerrTrends(titles, body.int("totalPages") ?: 1)
    }

    suspend fun request(title: SeerrTitle): SeerrRequest = quiet {
        val user = user() ?: return@quiet SeerrRequest.NO_USER
        val body = buildJsonObject {
            put("mediaType", title.kind.path)
            put("mediaId", title.id)
            if (title.kind == SeerrKind.SERIES) put("seasons", "all")
        }
        when (call("request", user = user, post = body).code) {
            201 -> SeerrRequest.SENT
            202, 409 -> SeerrRequest.ALREADY
            401, 403 -> SeerrRequest.NOT_ALLOWED
            else -> SeerrRequest.FAILED
        }
    } ?: SeerrRequest.FAILED

    /** Whether a requested title is there now. Part of a series counts: there is something to watch. */
    suspend fun progress(kind: SeerrKind, id: Int): SeerrProgress = quiet {
        val answer = call("${kind.path}/$id")
        if (answer.code != 200) return@quiet SeerrProgress.UNKNOWN
        val info = (answer.body as? JsonObject)?.get("mediaInfo") as? JsonObject
        val requests = info?.array("requests").orEmpty().mapNotNull { (it as? JsonObject)?.int("status") }
        when {
            SeerrStatus.of(info?.int("status")).let { it == SeerrStatus.HERE || it == SeerrStatus.PARTLY_HERE } -> SeerrProgress.ARRIVED
            requests.isNotEmpty() && requests.all { it == DECLINED } -> SeerrProgress.DECLINED
            else -> SeerrProgress.WAITING
        }
    } ?: SeerrProgress.UNKNOWN

    /**
     * The poster, from Jellyseerr's own picture cache. That is an option an admin may have off; the
     * tile shows the title then. The TV never asks TMDB itself: that would tell a third party what
     * is searched for here.
     */
    fun poster(title: SeerrTitle): String? = title.posterPath?.let { path ->
        config.address.baseUrl.newBuilder().addPathSegments("imageproxy/tmdb/t/p/w300_and_h450_face").addPathSegments(path.trimStart('/')).build().toString()
    }

    /** Jellyseerr's number for the Jellyfin user; the older versions without the direct way list their users. */
    private suspend fun user(): Int? {
        userId?.let { return it }
        val wanted = jellyfinUserId?.replace("-", "") ?: return null
        val direct = call("user/jellyfin/$wanted")
        val id = if (direct.code == 200) {
            (direct.body as? JsonObject)?.int("id")
        } else {
            val list = call("user") { addQueryParameter("take", "1000") }
            (list.body as? JsonObject)?.array("results").orEmpty().mapNotNull { it as? JsonObject }
                .firstOrNull { it.string("jellyfinUserId")?.replace("-", "").equals(wanted, ignoreCase = true) }?.int("id")
        }
        return id.also { userId = it }
    }

    private fun title(json: JsonObject): SeerrTitle? {
        val kind = SeerrKind.entries.firstOrNull { it.path == json.string("mediaType") } ?: return null
        return SeerrTitle(
            id = json.int("id") ?: return null,
            kind = kind,
            name = json.string("title") ?: json.string("name") ?: return null,
            year = (json.string("releaseDate") ?: json.string("firstAirDate"))?.take(4)?.toIntOrNull(),
            overview = json.string("overview")?.takeIf { it.isNotBlank() },
            posterPath = json.string("posterPath"),
            status = SeerrStatus.of((json["mediaInfo"] as? JsonObject)?.int("status")),
        )
    }

    private class Answer(val code: Int, val body: JsonElement?)

    /** One request, repeated once after a silent proxy sign-in. */
    private suspend fun call(path: String, user: Int? = null, post: JsonObject? = null, url: HttpUrl.Builder.() -> Unit = {}): Answer {
        val request = Request.Builder()
            .url(api.newBuilder().addPathSegments(path).apply(url).build())
            .tag(NoJellyfinAuthorization::class.java, NoJellyfinAuthorization)
            .header("X-Api-Key", config.apiKey)
            .header("Accept", "application/json")
            .apply {
                user?.let { header("X-Api-User", it.toString()) }
                post?.let { post(it.toString().toRequestBody(JSON_TYPE)) }
            }
            .build()
        return try {
            send(request)
        } catch (challenge: ProxyChallengeException) {
            if (!signIn(config.address.baseUrl)) throw challenge
            send(request)
        }
    }

    private suspend fun send(request: Request): Answer = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            Answer(response.code, runCatching { json.parseToJsonElement(response.body.text(limit = 8L * 1024 * 1024)) }.getOrNull())
        }
    }

    private suspend fun <T> quiet(block: suspend () -> T?): T? = try {
        block()
    } catch (e: IOException) {
        AppLog.w(TAG, "No answer: ${e.javaClass.simpleName}")
        null
    }

    private companion object {
        const val TAG = "Seerr"
        const val DECLINED = 3
        val JSON_TYPE = "application/json".toMediaType()
        val json = Json { ignoreUnknownKeys = true }

        fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull
        fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull
        fun JsonObject.array(name: String): JsonArray? = this[name] as? JsonArray
    }
}
