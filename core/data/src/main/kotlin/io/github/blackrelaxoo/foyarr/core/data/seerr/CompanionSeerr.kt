package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.network.JellyfinAuthorization
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallengeException
import io.github.blackrelaxoo.foyarr.core.network.QuietProxyChallenge
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerReachability
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.network.text
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** The plugin "Foyarr Companion" on a Jellyfin server, as it described itself last. */
@Serializable
data class SeerrPlugin(val version: String, val features: Set<String> = emptySet(), val seerr: String = "unknown") {
    val can: Set<SeerrAbility> get() = features.mapNotNull(SeerrAbility::of).toSet()
}

/** Whether a Jellyfin server has the plugin. */
sealed interface CompanionAnswer {
    data class There(val plugin: SeerrPlugin) : CompanionAnswer
    data object NotThere : CompanionAnswer

    /** No answer from the server, or a proxy in the way: what was known stays. */
    data object Unknown : CompanionAnswer
}

/**
 * The plugin's API, version 1 (`docs/API.md` in BlackRelaxoo/foyarr-companion). It lies below the
 * Jellyfin address and takes Jellyfin's own sign-in, so the app never learns where Seerr is, and the
 * person is always the one [authorization] belongs to. [client] is the app's one client.
 */
class CompanionSeerr(
    client: OkHttpClient,
    private val address: ServerAddress,
    private val authorization: String,
    override val can: Set<SeerrAbility>,
    /** `de-DE` */
    private val language: String? = null,
    /** `DE` */
    private val region: String? = null,
    /** Seerr is not set up or does not answer, or the plugin is gone: time to ask what it can do. */
    private val onTrouble: () -> Unit = {},
) : SeerrSource {
    // The plugin answers within 15 seconds, with an error if Seerr is too slow.
    private val client = client.newBuilder().callTimeout(CALL_SECONDS, TimeUnit.SECONDS).build()

    override suspend fun me(): SeerrAnswer<SeerrMe> = get("me", listOf(), localised = false) { json ->
        val may = json.obj("canRequest")
        val quota = json.obj("quota")
        SeerrMe(
            known = json.bool("known") == true,
            mayFilms = may?.bool("movie") == true,
            maySeries = may?.bool("series") == true,
            wholeSeriesOnly = json.bool("wholeSeriesOnly") == true,
            filmQuota = quota?.obj("movie")?.let(::quota),
            seriesQuota = quota?.obj("series")?.let(::quota),
        )
    }

    override suspend fun search(term: String): SeerrAnswer<List<SeerrTitle>> =
        get("search", listOf("query" to term.trim().take(QUERY_LENGTH)), region = false) { json -> json.objects("items").mapNotNull(::title).distinctBy { it.key } }

    override suspend fun title(kind: SeerrKind, id: Int): SeerrAnswer<SeerrDetails> = get("titles/${kind.type}/$id") { json ->
        SeerrDetails(
            title = title(json) ?: return@get null,
            genres = json.array("genres").orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
            runtimeMinutes = json.int("runtimeMinutes"),
            rating = json.double("rating")?.toFloat(),
            state = SeerrState.of(json.string("state")),
            requestable = json.bool("requestable") == true,
            download = json.obj("download")?.let(::download),
            release = json.obj("release")?.let(::release),
            seasons = json.objects("seasons").mapNotNull(::season),
        )
    }

    /** The latest; only for somebody with more than those also the open ones, so that nothing under way is missing. */
    override suspend fun mine(): SeerrAnswer<List<SeerrAsked>> {
        suspend fun list(filter: String) = get("requests", listOf("filter" to filter, "limit" to REQUESTS.toString())) { json ->
            json.objects("items").mapNotNull(::asked) to (json.int("nextPage") != null)
        }
        val (latest, more) = when (val all = list("all")) {
            is SeerrAnswer.No -> return all
            is SeerrAnswer.Yes -> all.value
        }
        val open = if (more) list("open").orNull?.first.orEmpty() else emptyList()
        return SeerrAnswer.Yes((open + latest).distinctBy { it.requestId }.sortedByDescending { it.requestId })
    }

    override suspend fun request(kind: SeerrKind, id: Int, seasons: List<Int>?): SeerrAnswer<Unit> {
        val body = buildJsonObject {
            put("type", kind.type)
            put("tmdbId", id)
            if (kind == SeerrKind.SERIES) put("seasons", seasons?.let { numbers -> JsonArray(numbers.map(::JsonPrimitive)) } ?: JsonPrimitive("all"))
        }
        return call("requests", localised(emptyList(), region = true), post = body) { }
    }

    override suspend fun arrivals(mark: String?): SeerrAnswer<SeerrArrivals> {
        val since = mark?.takeIf { it.startsWith(MARK) }?.removePrefix(MARK)
        return get("arrivals", listOfNotNull(since?.let { "since" to it }), region = false) { json ->
            val asOf = json.string("asOf") ?: return@get null
            SeerrArrivals(
                MARK + asOf,
                if (since == null) {
                    emptyList()
                } else {
                    json.objects("items").mapNotNull { item ->
                        SeerrArrival(
                            key = item.string("key") ?: return@mapNotNull null,
                            kind = SeerrKind.ofType(item.string("type")) ?: return@mapNotNull null,
                            id = item.int("tmdbId") ?: return@mapNotNull null,
                            name = item.string("title"),
                            itemId = item.string("jellyfinItemId"),
                            seasons = item.array("seasons").orEmpty().mapNotNull { (it as? JsonPrimitive)?.intOrNull },
                            complete = item.bool("complete") != false,
                        )
                    }
                },
            )
        }
    }

    override suspend fun comingSoon(kind: SeerrKind, page: Int) = page("discover/coming-soon", page, "type" to kind.type)

    override suspend fun trending(page: Int) = page("discover/trending", page, "type" to "all")

    override suspend fun services(kind: SeerrKind): SeerrAnswer<List<SeerrService>> = get("discover/services", listOf("type" to kind.type)) { json ->
        json.objects("items").mapNotNull { SeerrService(it.int("id") ?: return@mapNotNull null, it.string("name") ?: return@mapNotNull null) }
    }

    override suspend fun popularOn(service: Int, kind: SeerrKind, page: Int) = page("discover/service/$service", page, "type" to kind.type)

    override suspend fun trends(library: LibraryRepository): SeerrTrends? {
        suspend fun list(type: String): List<String>? = get("trends", listOf("type" to type, "limit" to TOP.toString()), localised = false) { json ->
            json.objects("items").sortedBy { it.int("rank") ?: Int.MAX_VALUE }.mapNotNull { it.string("jellyfinItemId") }
        }.orNull
        return SeerrTrends(
            films = list(SeerrKind.FILM.type) ?: return null,
            series = list(SeerrKind.SERIES.type) ?: return null,
            mixed = list("all") ?: return null,
        )
    }

    private suspend fun page(path: String, page: Int, type: Pair<String, String>): SeerrAnswer<SeerrPage> =
        get(path, listOf(type, "page" to page.toString())) { json -> SeerrPage(json.objects("items").mapNotNull(::title).distinctBy { it.key }, json.int("nextPage")) }

    private fun title(json: JsonObject): SeerrTitle? = SeerrTitle(
        id = json.int("tmdbId") ?: return null,
        kind = SeerrKind.ofType(json.string("type")) ?: return null,
        name = json.string("title") ?: return null,
        year = json.int("year"),
        releaseDate = json.string("releaseDate"),
        overview = json.string("overview")?.takeIf { it.isNotBlank() },
        poster = OutsideImages.ofPlugin(json.string("poster")),
        backdrop = OutsideImages.ofPlugin(json.string("backdrop")),
        status = SeerrStatus.of(json.string("availability")),
        itemId = json.string("jellyfinItemId"),
    )

    private fun asked(json: JsonObject): SeerrAsked? = SeerrAsked(
        requestId = json.int("id") ?: return null,
        kind = SeerrKind.ofType(json.string("type")) ?: return null,
        id = json.int("tmdbId") ?: return null,
        name = json.string("title"),
        year = json.int("year"),
        poster = OutsideImages.ofPlugin(json.string("poster")),
        backdrop = OutsideImages.ofPlugin(json.string("backdrop")),
        itemId = json.string("jellyfinItemId"),
        availableAtMs = instantMs(json.string("availableAt")),
        state = SeerrState.of(json.string("state")),
        download = json.obj("download")?.let(::download),
        release = json.obj("release")?.let(::release),
        seasons = json.objects("seasons").mapNotNull(::season),
        is4k = json.bool("is4k") == true,
    )

    private fun season(json: JsonObject): SeerrSeason? {
        val episodes = json.obj("episodes")
        return SeerrSeason(
            number = json.int("number") ?: return null,
            name = json.string("name"),
            state = SeerrState.of(json.string("state")),
            total = episodes?.int("total") ?: 0,
            here = episodes?.int("here"),
            downloading = episodes?.int("downloading") ?: 0,
            download = json.obj("download")?.let(::download),
            release = json.obj("release")?.let(::release),
            requestable = json.bool("requestable") == true,
        )
    }

    private fun download(json: JsonObject) = SeerrDownload(
        status = SeerrDownload.Status.of(json.string("status")),
        percent = (json.int("percent") ?: 0).coerceIn(0, 100),
        secondsLeft = json.long("secondsLeft"),
        count = json.int("count") ?: 1,
    )

    private fun release(json: JsonObject): SeerrRelease? = json.string("date")?.let { SeerrRelease(it, SeerrRelease.Kind.of(json.string("kind"))) }

    private fun quota(json: JsonObject): SeerrQuota? =
        SeerrQuota(json.int("limit") ?: return null, json.int("days"), json.int("used") ?: 0, json.int("remaining") ?: 0)

    private fun localised(parameters: List<Pair<String, String>>, region: Boolean) =
        parameters + listOfNotNull(language?.let { "language" to it }, this.region.takeIf { region }?.let { "region" to it })

    private suspend fun <T> get(path: String, parameters: List<Pair<String, String>> = emptyList(), localised: Boolean = true, region: Boolean = true, read: (JsonObject) -> T?): SeerrAnswer<T> =
        call(path, if (localised) localised(parameters, region) else parameters, post = null, read)

    private suspend fun <T> call(path: String, parameters: List<Pair<String, String>>, post: JsonObject?, read: (JsonObject) -> T?): SeerrAnswer<T> {
        val request = request(address, authorization, "v1/$path") { parameters.forEach { (name, value) -> addQueryParameter(name, value) } }
            .apply { post?.let { post(it.toString().toRequestBody(JSON_TYPE)) } }
            .build()
        return try {
            var answer = send(client, request)
            if (answer.code == TOO_MANY && (answer.wait ?: Long.MAX_VALUE) <= LONGEST_WAIT) {
                delay(TimeUnit.SECONDS.toMillis(answer.wait ?: 1))
                answer = send(client, request)
            }
            if (answer.code in 200..299) {
                (answer.body as? JsonObject)?.let(read)?.let { SeerrAnswer.Yes(it) } ?: SeerrAnswer.No(SeerrProblem.NOT_ANSWERING)
            } else {
                refused(answer)
            }
        } catch (_: ProxyChallengeException) {
            SeerrAnswer.No(SeerrProblem.PROXY) // the app asks to sign in once more by itself
        } catch (e: IOException) {
            AppLog.w(TAG, "No answer: ${e.javaClass.simpleName}")
            SeerrAnswer.No(SeerrProblem.NOT_ANSWERING)
        }
    }

    /** What an error means; one of a later version is taken by its status. */
    private fun refused(answer: Answer): SeerrAnswer.No {
        val error = (answer.body as? JsonObject)?.obj("error")
        val code = error?.string("code")
        AppLog.w(TAG, "Refused: HTTP ${answer.code}${code?.let { " ($it)" }.orEmpty()}")
        val problem = when (code) {
            "user_unknown", "no_user" -> SeerrProblem.USER_UNKNOWN
            "quota_exceeded" -> SeerrProblem.QUOTA
            "blocked" -> SeerrProblem.BLOCKED
            "already_available" -> SeerrProblem.ALREADY_HERE
            "seerr_not_configured" -> SeerrProblem.NOT_SET_UP
            "seerr_key_rejected" -> SeerrProblem.KEY_REJECTED
            else -> when (answer.code) {
                403 -> if (error != null) SeerrProblem.NOT_ALLOWED else SeerrProblem.NOT_ANSWERING
                404 -> if (error != null) SeerrProblem.NOT_ANSWERING else SeerrProblem.NOT_SET_UP
                409 -> SeerrProblem.ALREADY_ASKED
                TOO_MANY -> SeerrProblem.BUSY
                else -> SeerrProblem.NOT_ANSWERING
            }
        }
        if (answer.code == FAILED_DEPENDENCY || (answer.code == 404 && error == null)) onTrouble()
        return SeerrAnswer.No(problem, error?.obj("details")?.takeIf { problem == SeerrProblem.QUOTA }?.let(::quota))
    }

    companion object {
        private const val TAG = "Companion"
        private const val NAME = "Foyarr Companion"
        private const val API = 1
        private const val CALL_SECONDS = 20L
        private const val TOO_MANY = 429
        private const val FAILED_DEPENDENCY = 424
        private const val LONGEST_WAIT = 10L
        private const val QUERY_LENGTH = 200
        private const val REQUESTS = 50
        private const val TOP = 10
        private const val MARK = "plugin:"

        /**
         * Is the plugin there, and what can it do? It answers without waiting for Seerr. Nobody asked
         * for this, so a proxy in the way does not lead to "Sign in once more" here.
         */
        suspend fun find(client: OkHttpClient, address: ServerAddress, authorization: String): CompanionAnswer {
            val quick = client.newBuilder().callTimeout(CALL_SECONDS, TimeUnit.SECONDS).build()
            val request = request(address, authorization, "capabilities").tag(QuietProxyChallenge::class.java, QuietProxyChallenge).build()
            val answer = try {
                send(quick, request)
            } catch (_: IOException) {
                return CompanionAnswer.Unknown
            }
            val json = answer.body as? JsonObject
            return when {
                answer.code == 200 && json?.string("name") == NAME && json.array("apiVersions").orEmpty().any { (it as? JsonPrimitive)?.intOrNull == API } -> CompanionAnswer.There(
                    SeerrPlugin(
                        version = json.string("version").orEmpty(),
                        features = json.array("features").orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet(),
                        seerr = json.obj("seerr")?.string("status") ?: "unknown",
                    ),
                )
                // Not signed in, too many questions, or the server behind the proxy is down: that says nothing about the plugin.
                answer.code == 401 || answer.code == 403 || answer.code == TOO_MANY || answer.code >= 500 || ServerReachability.isServerDown(answer.code) -> CompanionAnswer.Unknown
                else -> CompanionAnswer.NotThere
            }
        }

        private class Answer(val code: Int, val body: JsonElement?, val wait: Long?)

        private fun request(address: ServerAddress, authorization: String, path: String, url: HttpUrl.Builder.() -> Unit = {}) = Request.Builder()
            .url(address.resolve("FoyarrCompanion/$path").newBuilder().apply(url).build())
            .header(JellyfinAuthorization.HEADER, authorization)
            .header("Accept", "application/json")

        private suspend fun send(client: OkHttpClient, request: Request): Answer = withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { response ->
                Answer(response.code, parseJson(response.body.text(limit = ANSWER_LIMIT)), response.header("Retry-After")?.trim()?.toLongOrNull())
            }
        }
    }
}
