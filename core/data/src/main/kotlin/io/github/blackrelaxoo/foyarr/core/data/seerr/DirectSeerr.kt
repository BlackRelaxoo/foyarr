package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.data.home.HomePlanner
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.library.TmdbIds
import io.github.blackrelaxoo.foyarr.core.network.CustomHeader
import io.github.blackrelaxoo.foyarr.core.network.NoJellyfinAuthorization
import io.github.blackrelaxoo.foyarr.core.network.ProxyChallengeException
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.network.text
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The Seerr (formerly Jellyseerr) connected directly to one Jellyfin server: where it is, its API key,
 * and what a proxy of its own in front of it wants to see. [headers] go only to Seerr's own host.
 */
data class SeerrConfig(val address: ServerAddress, val apiKey: String, val headers: List<CustomHeader> = emptyList()) {
    override fun toString(): String = "SeerrConfig(<redacted>)"
}

enum class SeerrCheck { OK, WRONG_KEY, NOT_SEERR, PROXY, UNREACHABLE }

/**
 * Seerr's own API, checked against the source of `seerr-team/seerr` (server/routes): the key goes in
 * `X-Api-Key`, and `X-Api-User` makes the request count as the person's own, with their permissions
 * and quota. [client] is the app's one client. If the proxy in front of Seerr asks for a sign-in,
 * [signIn] tries once with the session the TV already has.
 *
 * What the plugin works out on the server is worked out here ([SeerrRules]); [library] says what this
 * person finds in Jellyfin.
 */
class DirectSeerr(
    client: OkHttpClient,
    private val config: SeerrConfig,
    private val jellyfinUserId: String?,
    private val language: String = "en",
    /** `DE`, for release dates and streaming services. */
    private val region: String? = null,
    private val library: LibraryRepository? = null,
    private val signIn: suspend (HttpUrl) -> Boolean = { false },
    private val clock: () -> Long = System::currentTimeMillis,
    private val today: () -> LocalDate = LocalDate::now,
) : SeerrSource {
    // The key must never follow a redirect to another host.
    private val client = client.newBuilder().followRedirects(false).build()
    private val api = config.address.baseUrl.newBuilder().addPathSegments("api/v1").build()

    @Volatile private var userId: Int? = null
    private val titles = ConcurrentHashMap<String, Kept<JsonObject>>()
    private val inLibrary = Mutex()

    @Volatile private var here: Kept<TmdbIds>? = null

    private class Kept<T>(val value: T, val atMs: Long)

    override val can: Set<SeerrAbility> = SeerrAbility.entries.toSet()

    /** "Save" in the settings: is this Seerr, and does it take the key? */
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

    override suspend fun me(): SeerrAnswer<SeerrMe> = asking {
        val user = user() ?: return@asking SeerrMe(known = false)
        val person = call("auth/me", user = user).json()
        val quota = call("user/$user/quota", user = user).json()
        val settings = call("settings/public").json()
        SeerrMe(
            known = true,
            mayFilms = SeerrRules.may(person?.long("permissions"), SeerrKind.FILM),
            maySeries = SeerrRules.may(person?.long("permissions"), SeerrKind.SERIES),
            wholeSeriesOnly = settings?.bool("partialRequestsEnabled") == false,
            filmQuota = quota?.obj("movie")?.let(::quota),
            seriesQuota = quota?.obj("tv")?.let(::quota),
        )
    }

    override suspend fun search(term: String): SeerrAnswer<List<SeerrTitle>> = asking {
        val answer = call("search") {
            // Seerr refuses reserved characters, and "*" stays as it is in URLs.
            addQueryParameter("query", term.replace('*', ' ').trim())
            addQueryParameter("language", language)
        }
        listed(answer.needed())
    }

    override suspend fun title(kind: SeerrKind, id: Int): SeerrAnswer<SeerrDetails> = asking {
        val json = load(kind, id, fresh = true)
        val known = library()
        val itemId = known?.id(kind, id)
        // Only its own newest request can be a declined one; everybody's count for what is under way.
        val user = user()
        val specials = kind == SeerrKind.SERIES && call("settings/public").json()?.bool("enableSpecialEpisodes") == true
        val facts = SeerrRules.Facts(json, kind, user, itemId != null, today(), region, specials)
        val seasons = if (kind == SeerrKind.SERIES) counted(facts.seasons(), itemId) else emptyList()
        val state = if (kind == SeerrKind.SERIES) facts.series(seasons) else facts.film()
        SeerrDetails(
            title = title(json, kind)?.copy(status = statusOf(state), itemId = itemId) ?: throw NoAnswer(),
            genres = json.objects("genres").mapNotNull { it.string("name") },
            runtimeMinutes = (json.int("runtime") ?: json.array("episodeRunTime")?.firstNotNullOfOrNull { (it as? JsonPrimitive)?.content?.toIntOrNull() })?.takeIf { it > 0 },
            rating = json.double("voteAverage")?.takeIf { it > 0 }?.toFloat(),
            state = state,
            requestable = if (kind == SeerrKind.SERIES) seasons.any { it.requestable } else facts.filmRequestable(),
            download = facts.download(),
            release = if (kind == SeerrKind.SERIES) facts.seriesRelease(seasons) else facts.filmRelease(),
            seasons = seasons,
        )
    }

    override suspend fun mine(): SeerrAnswer<List<SeerrAsked>> = asking {
        val user = user() ?: throw Refused(SeerrProblem.USER_UNKNOWN)
        val known = library()
        val atOnce = Semaphore(AT_ONCE)
        coroutineScope {
            requests(user).map { request ->
                async {
                    val asked = asked(request, null, user, known) ?: return@async null
                    // Seerr's list has no names and no pictures. What is long done is not shown and needs none.
                    if (!SeerrRules.worthATitle(asked, clock())) return@async asked
                    val details = atOnce.withPermit { without { load(asked.kind, asked.id, fresh = false) } } ?: return@async asked
                    val title = title(details, asked.kind)
                    (asked(request, details, user, known) ?: asked).copy(name = title?.name, year = title?.year, poster = title?.poster, backdrop = title?.backdrop)
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun asked(request: JsonObject, details: JsonObject?, user: Int, known: TmdbIds?): SeerrAsked? {
        val media = request.obj("media")
        val kind = SeerrKind.entries.firstOrNull { it.path == media?.string("mediaType") }
        val itemId = if (kind == null) null else media?.int("tmdbId")?.let { known?.id(kind, it) }
        return SeerrRules.asked(request, details, user, itemId, today(), region)
    }

    override suspend fun request(kind: SeerrKind, id: Int, seasons: List<Int>?): SeerrAnswer<Unit> = asking {
        val user = user() ?: throw Refused(SeerrProblem.USER_UNKNOWN)
        val body = buildJsonObject {
            put("mediaType", kind.path)
            put("mediaId", id)
            if (kind == SeerrKind.SERIES) put("seasons", seasons?.let { numbers -> JsonArray(numbers.map(::JsonPrimitive)) } ?: JsonPrimitive("all"))
        }
        val answer = call("request", user = user, post = body)
        val message = (answer.body as? JsonObject)?.string("message").orEmpty().lowercase()
        titles.remove(key(kind, id))
        when (answer.code) {
            201 -> Unit
            202, 409 -> throw Refused(SeerrProblem.ALREADY_ASKED)
            401, 403 -> throw when {
                "quota" in message -> {
                    val quota = without { call("user/$user/quota", user = user).json()?.obj(kind.path)?.let(::quota) }
                    Refused(SeerrProblem.QUOTA, quota)
                }
                "blocklist" in message || "blacklist" in message -> Refused(SeerrProblem.BLOCKED)
                else -> Refused(SeerrProblem.NOT_ALLOWED)
            }
            else -> throw NoAnswer()
        }
    }

    /**
     * Seerr does not say what is new, so the mark is what was here before: a request (or one of its
     * seasons) that is here now and is not in it has arrived since.
     */
    override suspend fun arrivals(mark: String?): SeerrAnswer<SeerrArrivals> = asking {
        val user = user() ?: throw Refused(SeerrProblem.USER_UNKNOWN)
        val before = mark?.takeIf { it.startsWith(MARK) }?.removePrefix(MARK)?.split(',')?.toSet()
        val known = library()
        val found = requests(user).mapNotNull { asked(it, null, user, known) }.flatMap(::arrived).associateBy { it.key }
        val news = if (before == null) emptyList() else found.values.filter { it.key !in before }
        SeerrArrivals(
            MARK + found.keys.joinToString(","),
            news.reversed().map { arrival ->
                val details = without { load(arrival.kind, arrival.id, fresh = false) }
                arrival.copy(name = details?.let { title(it, arrival.kind) }?.name)
            },
        )
    }

    /** What of a request is here: the film, all its seasons, or some of them. */
    private fun arrived(asked: SeerrAsked): List<SeerrArrival> {
        fun arrival(key: String, seasons: List<Int>, complete: Boolean) = SeerrArrival(key, asked.kind, asked.id, asked.name, asked.itemId, seasons, complete)
        if (asked.kind == SeerrKind.FILM) return if (asked.state == SeerrState.HERE) listOf(arrival("${asked.requestId}", emptyList(), true)) else emptyList()
        val done = asked.seasons.filter { it.state == SeerrState.HERE }.map { it.number }
        val begun = asked.seasons.filter { it.state == SeerrState.PARTLY_HERE }.map { it.number }
        return done.map { arrival("${asked.requestId}-$it", listOf(it), true) } + begun.map { arrival("${asked.requestId}-$it-part", listOf(it), false) }
    }

    override suspend fun comingSoon(kind: SeerrKind, page: Int): SeerrAnswer<SeerrPage> =
        list(if (kind == SeerrKind.FILM) "discover/movies/upcoming" else "discover/tv/upcoming", page, kind, { it != SeerrStatus.HERE && it != SeerrStatus.PARTLY_HERE }) { addQueryParameter("language", language) }

    override suspend fun trending(page: Int): SeerrAnswer<SeerrPage> = asking {
        page(trendingAnswer(null, page), null) { it != SeerrStatus.HERE && it != SeerrStatus.PARTLY_HERE }
    }

    override suspend fun services(kind: SeerrKind): SeerrAnswer<List<SeerrService>> = asking {
        val region = watchRegion()
        val answer = call(if (kind == SeerrKind.FILM) "watchproviders/movies" else "watchproviders/tv") { addQueryParameter("watchRegion", region) }
        if (answer.code != 200) throw NoAnswer()
        (answer.body as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            .sortedBy { it.int("displayPriority") ?: Int.MAX_VALUE }
            .mapNotNull(::service)
    }

    private fun service(json: JsonObject): SeerrService? = SeerrService(json.int("id") ?: return null, json.string("name") ?: return null)

    // "language" would filter by the original language here, so the titles come in Seerr's own.
    override suspend fun popularOn(service: Int, kind: SeerrKind, page: Int): SeerrAnswer<SeerrPage> = asking {
        val region = watchRegion()
        page(
            call(if (kind == SeerrKind.FILM) "discover/movies" else "discover/tv") {
                addQueryParameter("page", page.toString())
                addQueryParameter("sortBy", "popularity.desc")
                addQueryParameter("watchProviders", service.toString())
                addQueryParameter("watchRegion", region)
            },
            kind,
        ) { true }
    }

    override suspend fun trends(library: LibraryRepository): SeerrTrends? = without {
        val films = trendingPage(SeerrKind.FILM, 1)
        // The first answer says whether Seerr is there at all, before the whole library is read.
        val here = library.tmdbIds() ?: return@without null
        suspend fun matching(kind: SeerrKind?, first: Trending): List<String> {
            val found = LinkedHashSet<String>()
            var page = first
            var number = 1
            while (true) {
                page.titles.mapNotNullTo(found) { (kind, id) -> here.id(kind, id) }
                if (found.size >= HomePlanner.TOP_TEN || number >= page.pages.coerceAtMost(TREND_PAGES)) return found.take(HomePlanner.TOP_TEN)
                page = trendingPage(kind, ++number)
            }
        }
        SeerrTrends(
            films = matching(SeerrKind.FILM, films),
            series = matching(SeerrKind.SERIES, trendingPage(SeerrKind.SERIES, 1)),
            mixed = matching(null, trendingPage(null, 1)),
        )
    }

    private class Trending(val titles: List<Pair<SeerrKind, Int>>, val pages: Int)

    /** One page of the week's trends: of one [kind], or films and series mixed. People are left out. */
    private suspend fun trendingPage(kind: SeerrKind?, number: Int): Trending {
        val body = trendingAnswer(kind, number).needed()
        val titles = body.objects("results").mapNotNull { title ->
            val found = SeerrKind.entries.firstOrNull { it.path == title.string("mediaType") } ?: return@mapNotNull null
            title.int("id")?.takeIf { kind == null || kind == found }?.let { found to it }
        }
        return Trending(titles, body.int("totalPages") ?: 1)
    }

    private suspend fun trendingAnswer(kind: SeerrKind?, page: Int): Answer {
        val plain: HttpUrl.Builder.() -> Unit = {
            addQueryParameter("page", page.toString())
            addQueryParameter("language", language)
        }
        val answer = call("discover/trending") {
            plain()
            addQueryParameter("mediaType", kind?.path ?: "all")
            addQueryParameter("timeWindow", "week")
        }
        // Older versions refuse what they do not know: they only have today's mixed list.
        return if (answer.code == 400) call("discover/trending", url = plain) else answer
    }

    private suspend fun list(path: String, page: Int, kind: SeerrKind, keep: (SeerrStatus) -> Boolean, url: HttpUrl.Builder.() -> Unit): SeerrAnswer<SeerrPage> = asking {
        page(
            call(path) {
                addQueryParameter("page", page.toString())
                url()
            },
            kind, keep,
        )
    }

    private suspend fun page(answer: Answer, kind: SeerrKind?, keep: (SeerrStatus) -> Boolean): SeerrPage {
        val body = answer.needed()
        val number = body.int("page") ?: 1
        val pages = body.int("totalPages") ?: 1
        val found = listed(body, kind).filter { it.status != SeerrStatus.BLOCKED && keep(it.status) }
        return SeerrPage(found, (number + 1).takeIf { it <= pages.coerceAtMost(LAST_PAGE) })
    }

    /** The titles of a list, with what the library has marked as here even if Seerr has not noticed yet. */
    private suspend fun listed(body: JsonObject, kind: SeerrKind? = null): List<SeerrTitle> {
        val known = library()
        return body.objects("results").mapNotNull { title(it, kind) }.distinctBy { it.key }.map { title ->
            val itemId = known?.id(title.kind, title.id)
            val status = when {
                itemId == null || title.status == SeerrStatus.HERE || title.status == SeerrStatus.BLOCKED -> title.status
                title.kind == SeerrKind.FILM -> SeerrStatus.HERE
                else -> SeerrStatus.PARTLY_HERE
            }
            title.copy(itemId = itemId, status = status)
        }
    }

    private fun title(json: JsonObject, kind: SeerrKind? = null): SeerrTitle? {
        val found = SeerrKind.entries.firstOrNull { it.path == json.string("mediaType") } ?: kind ?: return null
        val date = (json.string("releaseDate") ?: json.string("firstAirDate"))?.takeIf { it.length >= DAY }?.take(DAY)
        return SeerrTitle(
            id = json.int("id") ?: return null,
            kind = found,
            name = json.string("title") ?: json.string("name") ?: return null,
            year = date?.take(4)?.toIntOrNull(),
            releaseDate = date,
            overview = json.string("overview")?.takeIf { it.isNotBlank() },
            // Seerr's picture cache is an option an admin may have off; the tile shows the title then.
            poster = OutsideImages.ofSeerr(config.address, json.string("posterPath"), backdrop = false),
            backdrop = OutsideImages.ofSeerr(config.address, json.string("backdropPath"), backdrop = true),
            status = SeerrStatus.of(json.obj("mediaInfo")?.int("status")),
        )
    }

    private fun quota(json: JsonObject): SeerrQuota? {
        val limit = json.int("limit")?.takeIf { it > 0 } ?: return null
        val used = json.int("used") ?: 0
        return SeerrQuota(limit, json.int("days")?.takeIf { it > 0 }, used, json.int("remaining") ?: (limit - used).coerceAtLeast(0))
    }

    /** Seerr's page about a title. [fresh]: as it is now; otherwise names and dates may be an hour old. */
    private suspend fun load(kind: SeerrKind, id: Int, fresh: Boolean): JsonObject {
        titles[key(kind, id)]?.takeIf { !fresh && clock() - it.atMs < TITLE_KEPT_MS }?.let { return it.value }
        val json = call("${kind.path}/$id") { addQueryParameter("language", language) }.needed()
        if (titles.size > TITLES_KEPT) titles.clear()
        titles[key(kind, id)] = Kept(json, clock())
        return json
    }

    /** The person's own requests, the newest first. An admin's key would list everybody's without the user's number. */
    private suspend fun requests(user: Int): List<JsonObject> = call("request", user = user) {
        addQueryParameter("take", REQUESTS.toString())
        addQueryParameter("skip", "0")
        addQueryParameter("sort", "added")
        addQueryParameter("requestedBy", user.toString())
    }.needed().objects("results")

    /** How many episodes of the seasons under way are in Jellyfin: Seerr itself only knows that some are. */
    private suspend fun counted(seasons: List<SeerrSeason>, itemId: String?): List<SeerrSeason> {
        val library = library ?: return seasons
        if (itemId == null || seasons.none { it.partly }) return seasons
        return without {
            val here = library.seasons(itemId).orEmpty().mapNotNull { season -> season.seasonNumber?.let { it to season.id } }.toMap()
            seasons.map { season ->
                val id = here[season.number]
                when {
                    !season.partly -> season
                    id == null -> season.copy(here = 0)
                    else -> season.copy(here = library.episodes(itemId, id)?.count { !it.missing }?.coerceAtMost(season.total))
                }
            }
        } ?: seasons
    }

    private val SeerrSeason.partly get() = state == SeerrState.PARTLY_HERE || state == SeerrState.DOWNLOADING || state == SeerrState.PREPARING

    /** What this person finds in Jellyfin; read at most every few minutes, since it is the whole library. */
    private suspend fun library(): TmdbIds? = inLibrary.withLock {
        here?.takeIf { clock() - it.atMs < LIBRARY_KEPT_MS }?.value
            ?: without { library?.tmdbIds() }?.also { here = Kept(it, clock()) }
            ?: here?.value
    }

    private fun TmdbIds.id(kind: SeerrKind, id: Int): String? = if (kind == SeerrKind.FILM) films[id] else series[id]

    private fun key(kind: SeerrKind, id: Int) = "${kind.path}-$id"

    /** The region of the streaming services: the TV's, else the one set in Seerr. */
    private suspend fun watchRegion(): String = region ?: call("settings/public").json()?.string("streamingRegion")?.takeIf { it.length == 2 } ?: "US"

    /** Seerr's number for the Jellyfin user; the older versions without the direct way list their users. */
    private suspend fun user(): Int? {
        userId?.let { return it }
        val wanted = jellyfinUserId?.replace("-", "") ?: return null
        val direct = call("user/jellyfin/$wanted")
        val id = if (direct.code == 200) {
            direct.json()?.int("id")
        } else {
            call("user") { addQueryParameter("take", "1000") }.needed().objects("results")
                .firstOrNull { it.string("jellyfinUserId")?.replace("-", "").equals(wanted, ignoreCase = true) }?.int("id")
        }
        return id.also { userId = it }
    }

    private class Answer(val code: Int, val body: JsonElement?) {
        fun json(): JsonObject? = (body as? JsonObject)?.takeIf { code in 200..299 }

        /** The body, where nothing goes on without it. Without a valid key Seerr answers 403 to everything. */
        fun needed(): JsonObject = json() ?: throw if (code == 401 || code == 403) Refused(SeerrProblem.KEY_REJECTED) else NoAnswer()
    }

    private open class Refused(val problem: SeerrProblem, val quota: SeerrQuota? = null) : IOException(problem.name)
    private class NoAnswer : Refused(SeerrProblem.NOT_ANSWERING)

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
        client.newCall(request).execute().use { response -> Answer(response.code, parseJson(response.body.text(limit = ANSWER_LIMIT))) }
    }

    private suspend fun <T> asking(block: suspend () -> T): SeerrAnswer<T> = try {
        SeerrAnswer.Yes(block())
    } catch (e: Refused) {
        SeerrAnswer.No(e.problem, e.quota)
    } catch (_: ProxyChallengeException) {
        SeerrAnswer.No(SeerrProblem.PROXY)
    } catch (_: ProxyExpiredException) {
        SeerrAnswer.No(SeerrProblem.PROXY) // the one in front of Jellyfin: the app asks to sign in once more by itself
    } catch (e: IOException) {
        AppLog.w(TAG, "No answer: ${e.javaClass.simpleName}")
        SeerrAnswer.No(SeerrProblem.NOT_ANSWERING)
    }

    /** For what the rest can do without. */
    private suspend fun <T> without(block: suspend () -> T?): T? = try {
        block()
    } catch (_: IOException) {
        null
    } catch (_: ProxyExpiredException) {
        null
    }

    private companion object {
        const val TAG = "Seerr"
        const val MARK = "direct:"
        const val REQUESTS = 100
        const val AT_ONCE = 4
        const val DAY = 10
        const val TITLES_KEPT = 200

        /** A hundred titles each: what comes after that is hardly a trend. */
        const val TREND_PAGES = 5

        /** TMDB ends its lists there. */
        const val LAST_PAGE = 500
        val TITLE_KEPT_MS = TimeUnit.HOURS.toMillis(1)
        val LIBRARY_KEPT_MS = TimeUnit.MINUTES.toMillis(10)
    }
}
