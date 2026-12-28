package io.github.blackrelaxoo.foyarr.core.data.library

import io.github.blackrelaxoo.foyarr.core.data.home.Category
import io.github.blackrelaxoo.foyarr.core.data.home.Genre
import io.github.blackrelaxoo.foyarr.core.data.home.HomePlanner
import io.github.blackrelaxoo.foyarr.core.data.home.HomeSignals
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.home.TimeSlot
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.proxyChallenge
import io.github.blackrelaxoo.foyarr.core.data.livetv.asChannelItem
import io.github.blackrelaxoo.foyarr.core.data.livetv.toProgram
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.filterApi
import org.jellyfin.sdk.api.client.extensions.genreApi
import org.jellyfin.sdk.api.client.extensions.get
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.liveTvApi
import org.jellyfin.sdk.api.client.extensions.personApi
import org.jellyfin.sdk.api.client.extensions.playlistApi
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.api.client.extensions.showApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.api.client.extensions.userDataApi
import org.jellyfin.sdk.api.client.extensions.userViewApi
import org.jellyfin.sdk.api.client.extensions.videoApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CreatePlaylistDto
import org.jellyfin.sdk.model.api.HardwareAccelerationType
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.SeriesStatus
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.UpdateUserItemDataDto
import org.jellyfin.sdk.model.api.request.GetEpisodesRequest
import org.jellyfin.sdk.model.api.request.GetGenresRequest
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.api.request.GetLatestMediaRequest
import org.jellyfin.sdk.model.api.request.GetNextUpRequest
import org.jellyfin.sdk.model.api.request.GetPersonsRequest
import org.jellyfin.sdk.model.api.request.GetResumeItemsRequest
import org.jellyfin.sdk.model.api.request.GetSeasonsRequest
import org.jellyfin.sdk.model.serializer.toUUID

/** What a profile watched last, for the profile picker's background. */
data class LastWatched(val itemId: String, val name: String, val remainingMs: Long, val backdrop: HttpUrl?)

/** Thrown when the proxy session ended; the app then shows "Sign in once more". */
class ProxyExpiredException : Exception("The proxy asks for a new sign-in")

/** Whether Jellyfin limits what a user sees by age. */
enum class ParentalRating { LIMITED, NONE, UNKNOWN }

/** TMDB's numbers of the films and series on the server, each with Jellyfin's id. */
data class TmdbIds(val films: Map<Int, String> = emptyMap(), val series: Map<Int, String> = emptyMap())

/**
 * One profile's view of the library. Reads return null when the server could not be reached (the
 * caller keeps what it had); an expired proxy session throws [ProxyExpiredException].
 */
interface LibraryRepository : UserDataRemote {
    suspend fun lastWatched(): LastWatched?

    /** Whether this user administers the server (Jellyfin's policy); false when it is not known. */
    suspend fun isAdministrator(): Boolean = false

    /** The user's age limit in Jellyfin's parental control; [ParentalRating.UNKNOWN] when the server did not say. */
    suspend fun parentalRating(): ParentalRating = ParentalRating.UNKNOWN

    /**
     * The items of one row of a curated page ([scope]: home, Films, Series, a genre page), unfiltered;
     * the feed applies the row rules. [seed] mixes per day.
     */
    suspend fun homeRow(spec: RowSpec, seed: Long, scope: PageScope = PageScope.HOME): List<MediaItem>?

    /** What the mixed rows of a page are planned from. */
    suspend fun homeSignals(scope: PageScope = PageScope.HOME): HomeSignals?

    /** One item with its people, or null. */
    suspend fun item(itemId: String): MediaItem?

    /** Whether this user may see the title: [Lookup.item] is null if the server says no. Null without an answer. */
    suspend fun lookUp(itemId: String): Lookup? = item(itemId)?.let(::Lookup)

    /** Everything the details page of a film, episode, series or collection shows. */
    suspend fun details(itemId: String): ItemDetails?

    /** The episodes of one season, with missing and not yet released ones if the server lists them. */
    suspend fun episodes(seriesId: String, seasonId: String): List<MediaItem>?

    /** A person with age and the titles of the library they are in. */
    suspend fun person(personId: String): PersonDetails?

    /** One page of the A to Z grid. */
    suspend fun browse(query: BrowseQuery, start: Int, limit: Int): BrowsePage?

    /** Where the titles starting with [letter] begin in the grid sorted by name ('#' is the start). */
    suspend fun letterIndex(query: BrowseQuery, letter: Char): Int?

    /** The genres of films or series, for the genre picker. */
    suspend fun genres(films: Boolean, libraryId: String? = null): List<String>?

    /** Every library of this profile, also home videos, music and mixed ones. */
    suspend fun libraries(): List<MediaItem>?

    /** The contents of a library or folder for My media, sorted by name. */
    suspend fun children(parent: MediaItem, start: Int, limit: Int): BrowsePage?

    /** My list: the profile's Jellyfin favourites. */
    suspend fun favorites(): List<MediaItem>?

    /** Search while typing: films, series, episodes and people separately. */
    suspend fun search(term: String): SearchResults?

    suspend fun setPlayed(itemId: String, played: Boolean): Boolean
    suspend fun setFavorite(itemId: String, favorite: Boolean): Boolean

    /** "Remove from Continue watching": the position goes back to the start. */
    suspend fun hideFromResume(itemId: String): Boolean

    /** The playlists this profile may add to (its own and those shared with it for editing). */
    suspend fun playlists(): List<PlaylistChoice>? = null

    suspend fun addToPlaylist(playlistId: String, itemIds: List<String>): Boolean = false

    /** A new playlist with [itemIds]; its id, or null. */
    suspend fun createPlaylist(name: String, itemIds: List<String>): String? = null

    /** Deletes the item and its files from the server (only where [MediaItem.canDelete]). */
    suspend fun delete(itemId: String): Boolean = false

    /** Thumbs up (true), down (false) or neither (null), stored in Jellyfin (N4). */
    suspend fun setLikes(itemId: String, likes: Boolean?): Boolean = false

    /**
     * Surprise me (N3): an unwatched title of the page that fits into [maxMinutes] (null: any
     * length). Films and series nobody here started; titles with thumbs down never.
     */
    suspend fun surprise(maxMinutes: Int?, scope: PageScope = PageScope.HOME): MediaItem? = null

    /**
     * Pictures for the screensaver (W2): films and series with a background picture, in a random
     * order. Only what the profile may see anyway; with [maxAge], only titles rated for that age
     * (unrated titles are left out then); with [unwatchedOnly], only unwatched ones.
     */
    suspend fun screensaver(unwatchedOnly: Boolean, maxAge: Int?): List<MediaItem>? = null

    /** What this profile watched (titles; episodes count as their series) and loved lately. */
    suspend fun recentActivity(days: Long): Activity? = null

    /** The most watched titles of the server in the last [days], from Jellyfin's activity log (admins only). */
    suspend fun serverTopTen(days: Long): List<String>? = null

    /** Which of TMDB's titles this profile finds on the server, for the Top 10 from the trends (S6). */
    suspend fun tmdbIds(): TmdbIds? = null

    /** Series with episodes this profile has not seen, added since it last watched (N10). */
    suspend fun newEpisodes(): List<MediaItem>? = null

    /** The episode of [seriesId] this profile has not seen yet and would watch next, or null (W18). */
    suspend fun nextToWatch(seriesId: String): MediaItem? = null

    /**
     * What to watch after the film [itemId] (W21): the next unseen part of its film series, else
     * an unseen title like it, else a well rated one.
     */
    suspend fun afterFilm(itemId: String): AfterFilm? = null

    /** Who watches what on the server right now (A1); Jellyfin tells this only to admins. */
    suspend fun nowWatching(): List<NowWatching>? = null

    /** Episodes that air from today on, by date, that this profile may see (N11). */
    suspend fun upcoming(): List<MediaItem>? = null

    /** The photos in a folder, as the folder orders them; [recursive]: those of its albums too, by the date they were taken. */
    suspend fun photos(folderId: String, recursive: Boolean): List<MediaItem>? = null

    /** The first trailer stored on the server for a film or series (N5). */
    suspend fun localTrailer(itemId: String): MediaItem? = null

    /** The seasons of a series. */
    suspend fun seasons(seriesId: String): List<MediaItem>? = null
}

/** Someone watching right now, as an admin sees it (A1). */
data class NowWatching(
    val sessionId: String,
    val user: String,
    val device: String,
    val client: String,
    val title: String,
    val seriesName: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val positionMs: Long = 0,
    val runTimeMs: Long? = null,
    val paused: Boolean = false,
    val delivery: Delivery = Delivery.DIRECT_PLAY,
    /** What goes over the network: the converted stream's bitrate, else the file's. */
    val bitrate: Int? = null,
    val videoCodec: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    /** What the server converts the picture to. */
    val targetCodec: String? = null,
    /** The server's graphics chip does the work. */
    val hardware: Boolean = false,
    val reasons: List<String> = emptyList(),
) {
    /** [SOUND_ONLY]: the picture stays as it is, only the sound (or the container) is converted. */
    enum class Delivery { DIRECT_PLAY, DIRECT_STREAM, SOUND_ONLY, TRANSCODE }
}

/** Why a title is suggested after a film. */
data class Suggestion(val reason: Reason, /** The film series, or the film just watched. */ val name: String?) {
    enum class Reason { FILM_SERIES, SIMILAR, WELL_RATED }
}

/** A suggestion after a film: the [title] to show and what to [play] (for a series, an episode). */
data class AfterFilm(val title: MediaItem, val play: MediaItem, val why: Suggestion)

/**
 * One profile's recent activity, for the household rows. Only item ids: [watched] has a title
 * (episodes: their series) with the time for every film or episode played; [loved] thumbs up and
 * My list.
 */
data class Activity(val watched: List<Pair<String, Long>>, val loved: List<String>)

/** The server's answer about one title for one user: null if there is no such title for them. */
data class Lookup(val item: MediaItem?)

/** One profile's view of the library through the Jellyfin SDK. */
class SdkLibraryRepository(
    apis: JellyfinApiFactory,
    private val address: ServerAddress,
    private val userId: String,
    token: String,
    /** The profile's Next up options, read at every request. */
    private val nextUp: () -> NextUpOptions = { NextUpOptions() },
    /** The profile has Live TV; without it nothing is asked for. */
    private val liveTv: () -> Boolean = { false },
    private val clock: () -> Instant = Instant::now,
) : LibraryRepository {
    private val api = apis.create(address, token)
    private val user = userId.toUUID()

    override suspend fun lastWatched(): LastWatched? = call {
        api.libraryApi.getResumeItems(userId = user, limit = 1, includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE))
            .content.items.firstOrNull()?.let { item ->
                val remaining = ((item.runTimeTicks ?: 0) - (item.userData?.playbackPositionTicks ?: 0)).coerceAtLeast(0) / TICKS_PER_MS
                LastWatched(item.id.hex(), item.name.orEmpty(), remaining, backdrop(item))
            }
    }

    override suspend fun isAdministrator(): Boolean =
        call { api.userApi.getCurrentUser().content.policy?.isAdministrator == true } == true

    override suspend fun parentalRating(): ParentalRating {
        val user = call { api.userApi.getCurrentUser().content } ?: return ParentalRating.UNKNOWN
        return if (user.policy?.maxParentalRating != null) ParentalRating.LIMITED else ParentalRating.NONE
    }

    override suspend fun homeRow(spec: RowSpec, seed: Long, scope: PageScope): List<MediaItem>? = call {
        val random = java.util.Random(seed xor spec.key.hashCode().toLong())
        val parent = scope.libraryId?.toUUID()
        // Requests are limited to the page: its kinds, its library and its genre.
        suspend fun items(request: GetItemsRequest, people: Boolean = false, episodes: Boolean = false): List<MediaItem> {
            val types = request.includeItemTypes?.let { scoped(it, scope) }
            if (types != null && types.isEmpty()) return emptyList()
            val scopedRequest = request.copy(includeItemTypes = types, parentId = request.parentId ?: parent, genres = request.genres ?: scope.genre?.let(::listOf))
            return query(scopedRequest, people, episodes).inScope(scope)
        }
        when (spec) {
            RowSpec.ContinueWatching -> resume(ROW_LIMIT, scope).inScope(scope)
            RowSpec.NextUp -> api.showApi.getNextUp(
                GetNextUpRequest(
                    userId = user, limit = ROW_LIMIT, fields = FIELDS, enableResumable = false, enableUserData = true, parentId = parent,
                    imageTypeLimit = 1, enableImageTypes = IMAGES, enableTotalRecordCount = false,
                    nextUpDateCutoff = nextUp().cutoff(clock()), enableRewatching = nextUp().rewatching,
                ),
            ).content.items.map { it.toMediaItem() }
            RowSpec.OnNow -> if (!liveTv()) emptyList() else {
                val now = clock().toEpochMilli()
                api.liveTvApi.getRecommendedPrograms(
                    userId = user, limit = ROW_LIMIT, isAiring = true, imageTypeLimit = 1, enableImageTypes = IMAGES, fields = listOf(ItemFields.CHANNEL_INFO), enableTotalRecordCount = false,
                ).content.items.mapNotNull { it.toProgram()?.asChannelItem(now) }
            }
            RowSpec.RecentFilms -> if (scope.category == Category.SERIES) emptyList() else if (scope.genre != null) {
                items(GetItemsRequest(includeItemTypes = FILMS, sortBy = listOf(ItemSortBy.DATE_CREATED), sortOrder = DESC, limit = ROW_LIMIT))
            } else {
                api.libraryApi.getLatestMedia(
                    GetLatestMediaRequest(
                        userId = user, includeItemTypes = listOf(BaseItemKind.MOVIE), limit = ROW_LIMIT, fields = FIELDS, parentId = parent,
                        enableUserData = true, imageTypeLimit = 1, enableImageTypes = IMAGES, groupItems = true,
                    ),
                ).content.map { it.toMediaItem() }
            }
            RowSpec.RecentSeries -> items(GetItemsRequest(includeItemTypes = SHOWS, sortBy = listOf(ItemSortBy.DATE_LAST_CONTENT_ADDED), sortOrder = DESC, limit = ROW_LIMIT))
            is RowSpec.BecauseYouWatched -> api.libraryApi.getSimilarItems(itemId = spec.itemId.toUUID(), userId = user, limit = ROW_LIMIT, fields = FIELDS)
                .content.items.map { it.toMediaItem() }.inScope(scope)
            is RowSpec.Person -> items(GetItemsRequest(personIds = listOf(spec.personId.toUUID()), includeItemTypes = TITLES, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = POOL))
                .unseenFirst()
            is RowSpec.OneGenre -> items(GetItemsRequest(genres = listOf(spec.name), includeItemTypes = TITLES, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = POOL))
                .shuffled(random).unseenFirst()
            is RowSpec.Combo -> items(GetItemsRequest(genres = spec.names, includeItemTypes = TITLES, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = WIDE_POOL))
                .filter { spec.combo.matches(it.genres) }.shuffled(random).unseenFirst()
            is RowSpec.Decade -> items(GetItemsRequest(years = (spec.start until spec.start + 10).toList(), includeItemTypes = FILMS, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = POOL))
                .shuffled(random).unseenFirst()
            RowSpec.UnderHundredMinutes -> items(GetItemsRequest(includeItemTypes = FILMS, sortBy = listOf(ItemSortBy.RUNTIME), sortOrder = ASC, limit = WIDE_POOL))
                .filter { it.runTimeTicks in SHORT_FROM until SHORT_UNTIL }.shuffled(random).unseenFirst()
            RowSpec.TopRatedUnseen -> items(GetItemsRequest(includeItemTypes = TITLES, isPlayed = false, minCommunityRating = TOP_RATING, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = ROW_LIMIT))
            RowSpec.StartedAndForgotten -> {
                val before = clock().toEpochMilli() - TimeUnit.DAYS.toMillis(FORGOTTEN_DAYS)
                resume(WIDE_POOL).filter { (it.lastPlayedMs ?: 0) < before }
            }
            RowSpec.WatchAgain -> {
                val before = clock().toEpochMilli() - TimeUnit.DAYS.toMillis(WATCH_AGAIN_DAYS)
                items(GetItemsRequest(includeItemTypes = FILMS, isPlayed = true, sortBy = listOf(ItemSortBy.DATE_PLAYED), sortOrder = ASC, limit = WIDE_POOL))
                    .filter { it.lastPlayedMs != null && it.lastPlayedMs < before }.shuffled(random)
            }
            RowSpec.Collections -> if (scope.category == Category.SERIES) emptyList() else {
                query(GetItemsRequest(includeItemTypes = listOf(BaseItemKind.BOX_SET), sortBy = listOf(ItemSortBy.SORT_NAME), limit = POOL), false)
                    .filter { scope.genre == null || it.genres.any { g -> g.equals(scope.genre, true) } }.shuffled(random)
            }
            RowSpec.StartedSeries -> items(GetItemsRequest(includeItemTypes = SHOWS, isPlayed = false, sortBy = listOf(ItemSortBy.DATE_PLAYED), sortOrder = DESC, limit = WIDE_POOL), episodes = true)
                .filter { series -> series.lastPlayedMs != null || (series.unplayedCount != null && series.episodeCount != null && series.unplayedCount < series.episodeCount) }
                .sortedByDescending { it.lastPlayedMs ?: 0 }
            RowSpec.OneSeasonSeries -> items(GetItemsRequest(includeItemTypes = SHOWS, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = WIDE_POOL))
                .filter { it.childCount == 1 }.shuffled(random).unseenFirst()
            RowSpec.EndedSeries -> items(GetItemsRequest(includeItemTypes = SHOWS, seriesStatus = listOf(SeriesStatus.ENDED), isPlayed = false, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = POOL))
                .shuffled(random)
            is RowSpec.MyList -> favoriteItems().filter { it.kind == spec.group }
            is RowSpec.InMood -> {
                val byGenre = names(spec.mood.genres)
                val fromGenres = if (byGenre.isEmpty()) emptyList() else items(GetItemsRequest(genres = byGenre, includeItemTypes = TITLES, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = WIDE_POOL))
                val fromTags = if (spec.tags.isEmpty()) emptyList() else items(GetItemsRequest(tags = spec.tags, includeItemTypes = TITLES, limit = POOL))
                // Tagged titles fit by their tag; the rest must fit the mood's genres (and length).
                val excluded = { item: MediaItem -> item.genres.any { Genre.of(it) in spec.mood.without } }
                (fromTags.filterNot(excluded) + fromGenres.filter { spec.mood.matches(it) }).distinctBy { it.id }.shuffled(random).unseenFirst()
            }
            is RowSpec.ForTime -> when (spec.slot) {
                TimeSlot.EVENING -> names(setOf(Genre.THRILLER, Genre.CRIME, Genre.MYSTERY)).let { genres ->
                    items(GetItemsRequest(genres = genres, includeItemTypes = FILMS, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = WIDE_POOL)).shuffled(random).unseenFirst()
                }
                TimeSlot.WEEKEND -> items(GetItemsRequest(includeItemTypes = FILMS, sortBy = listOf(ItemSortBy.RUNTIME), sortOrder = DESC, limit = WIDE_POOL))
                    .filter { it.runTimeTicks >= LONG_FROM && (it.communityRating ?: 0f) >= GOOD_RATING }.shuffled(random).unseenFirst()
                TimeSlot.SUNDAY_AFTERNOON -> items(GetItemsRequest(genres = names(setOf(Genre.FAMILY)), includeItemTypes = FILMS, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = POOL))
                    .shuffled(random).unseenFirst()
            }
            RowSpec.WholeFamily -> items(GetItemsRequest(genres = names(setOf(Genre.FAMILY, Genre.ANIMATION)), includeItemTypes = TITLES, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = WIDE_POOL))
                .filter { item -> item.genres.any { Genre.of(it) == Genre.FAMILY } && item.genres.none { Genre.of(it) in ADULT_GENRES } }.shuffled(random).unseenFirst()
            is RowSpec.PopularTogether -> byIds(spec.ids, scope).filter { !it.played && it.positionTicks == 0L }
            is RowSpec.TopTen -> byIds(spec.ids, scope).take(HomePlanner.TOP_TEN)
            is RowSpec.BecauseYouLiked -> api.libraryApi.getSimilarItems(itemId = spec.itemId.toUUID(), userId = user, limit = ROW_LIMIT, fields = FIELDS)
                .content.items.map { it.toMediaItem() }.inScope(scope)
            RowSpec.HiddenGems -> {
                val before = clock().toEpochMilli() - TimeUnit.DAYS.toMillis(GEM_DAYS)
                items(GetItemsRequest(includeItemTypes = TITLES, isPlayed = false, minCommunityRating = GEM_RATING, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = WIDE_POOL))
                    // Not the famous ones at the top of every list: the well rated that wait unseen.
                    .filter { (it.dateCreatedMs ?: Long.MAX_VALUE) < before && it.playCount == 0 }.drop(GEM_SKIP).shuffled(random)
            }
            RowSpec.LongTimeNoSee -> {
                val before = clock().toEpochMilli() - TimeUnit.DAYS.toMillis(LONG_TIME_DAYS)
                val lastPlayed = lastPlayedBySeries()
                items(GetItemsRequest(includeItemTypes = SHOWS, isFavorite = true, sortBy = listOf(ItemSortBy.DATE_LAST_CONTENT_ADDED), sortOrder = DESC, limit = POOL))
                    .filter { (it.unplayedCount ?: 0) > 0 && (lastPlayed[it.id] ?: 0) < before }
            }
            RowSpec.NewForYou -> newForYou(scope)
            // Not from the library: their feeds ask Seerr.
            RowSpec.Requests, RowSpec.TrendingOutside, is RowSpec.ComingSoon, is RowSpec.PopularOn -> emptyList()
            RowSpec.SeasonPremieres -> if (scope.category == Category.FILMS) emptyList() else {
                val since = LocalDateTime.ofInstant(clock().minusSeconds(TimeUnit.DAYS.toSeconds(PREMIERE_DAYS)), ZoneId.systemDefault())
                query(
                    GetItemsRequest(
                        includeItemTypes = listOf(BaseItemKind.EPISODE), minPremiereDate = since, isMissing = false, parentId = parent,
                        sortBy = listOf(ItemSortBy.PREMIERE_DATE), sortOrder = DESC, limit = WIDE_POOL,
                    ),
                ).filter { it.episodeNumber == 1 && !it.played }.distinctBy { it.seriesId }
            }
            RowSpec.Anniversaries -> {
                val today = java.time.LocalDate.ofInstant(clock(), ZoneId.systemDefault())
                val years = ANNIVERSARIES.map { today.year - it }
                items(GetItemsRequest(includeItemTypes = FILMS, years = years, limit = WIDE_POOL))
                    .filter { item ->
                        val premiere = item.premiereMs?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() } ?: return@filter false
                        val thisYear = runCatching { premiere.withYear(today.year) }.getOrNull() ?: return@filter false
                        kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(today, thisYear)) <= ANNIVERSARY_DAYS
                    }
                    .sortedBy { it.premiereMs }
            }
            is RowSpec.FromCountry -> query(
                GetItemsRequest(includeItemTypes = scoped(TITLES, scope), parentId = parent, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = COUNTRY_POOL),
                countries = true,
            ).filter { spec.name in it.countries }.shuffled(random).unseenFirst()
            is RowSpec.AwardWinners -> items(GetItemsRequest(tags = spec.tags, includeItemTypes = TITLES, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = POOL)).shuffled(random).unseenFirst()
            is RowSpec.Classics -> {
                val tagged = if (spec.tags.isEmpty()) emptyList() else items(GetItemsRequest(tags = spec.tags, includeItemTypes = FILMS, limit = POOL))
                val old = items(GetItemsRequest(includeItemTypes = FILMS, maxPremiereDate = LocalDateTime.of(CLASSIC_BEFORE, 1, 1, 0, 0), minCommunityRating = CLASSIC_RATING, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = POOL))
                (tagged + old).distinctBy { it.id }.shuffled(random).unseenFirst()
            }
            RowSpec.ContinueTheSeries -> if (scope.category == Category.SERIES) emptyList() else {
                // Collections this profile started: the first unseen film of each, in release order.
                val started = query(GetItemsRequest(includeItemTypes = listOf(BaseItemKind.BOX_SET), sortBy = listOf(ItemSortBy.DATE_PLAYED), sortOrder = DESC, limit = POOL))
                    .filter { set -> (set.unplayedCount ?: 0) > 0 && (set.childCount ?: 0) > (set.unplayedCount ?: 0) }
                    .take(CONTINUE_SETS)
                coroutineScope {
                    started.map { set ->
                        async {
                            optional { members(set.id).filter { it.kind == ItemKind.MOVIE } }.let { films ->
                                val lastSeen = films.indexOfLast { it.played }
                                films.drop(lastSeen + 1).firstOrNull { !it.played }
                            }
                        }
                    }.awaitAll().filterNotNull().inScope(scope)
                }
            }
            is RowSpec.CollectionInOrder -> members(spec.collectionId).inScope(scope)
            is RowSpec.Seasonal -> {
                val words = spec.season.words
                val tagged = items(GetItemsRequest(tags = words.flatMap { listOf(it, it.replaceFirstChar(Char::uppercase)) }, includeItemTypes = TITLES, limit = POOL))
                val named = words.take(2).flatMap { items(GetItemsRequest(searchTerm = it, includeItemTypes = TITLES, limit = POOL)) }
                (tagged + named).distinctBy { it.id }.shuffled(random)
            }
        }
    }

    /** The titles of a collection in release order. */
    private suspend fun members(collectionId: String): List<MediaItem> = query(
        GetItemsRequest(parentId = collectionId.toUUID(), recursive = false, sortBy = listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME)),
    )

    /** Series with episodes added after this profile last watched one (N10). */
    private suspend fun newForYou(scope: PageScope): List<MediaItem> {
        if (scope.category == Category.FILMS) return emptyList()
        val since = clock().toEpochMilli() - TimeUnit.DAYS.toMillis(FOLLOWED_DAYS)
        val watched = lastPlayedBySeries().filterValues { it > since }
        return seriesWithNews(watched.keys, scope).filter { series -> (series.lastAddedMs ?: 0) > (watched[series.id] ?: Long.MAX_VALUE) }
            .sortedByDescending { it.lastAddedMs }
    }

    /**
     * When this profile last played an episode of each series. Jellyfin keeps no such date on the
     * series itself (only when the whole series is marked watched), so it comes from the episodes.
     */
    private suspend fun lastPlayedBySeries(): Map<String, Long> =
        query(GetItemsRequest(includeItemTypes = listOf(BaseItemKind.EPISODE), filters = listOf(ItemFilter.IS_PLAYED), sortBy = listOf(ItemSortBy.DATE_PLAYED), sortOrder = DESC, limit = ACTIVITY_POOL, enableImages = false))
            .filter { it.seriesId != null && it.lastPlayedMs != null }
            .groupBy { it.seriesId!! }
            .mapValues { (_, episodes) -> episodes.maxOf { it.lastPlayedMs!! } }

    /** [ids] as series with unseen episodes, in the page's library. */
    private suspend fun seriesWithNews(ids: Collection<String>, scope: PageScope): List<MediaItem> {
        if (ids.isEmpty()) return emptyList()
        return query(GetItemsRequest(ids = ids.map { it.toUUID() }, includeItemTypes = SHOWS, parentId = scope.libraryId?.toUUID()))
            .filter { (it.unplayedCount ?: 0) > 0 }
    }

    override suspend fun seasons(seriesId: String): List<MediaItem>? = call {
        api.showApi.getSeasons(
            GetSeasonsRequest(seriesId = seriesId.toUUID(), userId = user, fields = FIELDS, enableUserData = true, imageTypeLimit = 1, enableImageTypes = IMAGES),
        ).content.items.map { it.toMediaItem() }
    }

    override suspend fun nextToWatch(seriesId: String): MediaItem? = call { nextUnseen(seriesId) }

    private suspend fun nextUnseen(seriesId: String): MediaItem? = api.showApi.getNextUp(
        GetNextUpRequest(
            userId = user, seriesId = seriesId.toUUID(), limit = 1, fields = FIELDS, enableResumable = true, enableUserData = true,
            imageTypeLimit = 1, enableImageTypes = IMAGES, enableTotalRecordCount = false,
        ),
    ).content.items.map { it.toMediaItem() }.firstOrNull { !it.played }

    override suspend fun afterFilm(itemId: String): AfterFilm? = call {
        val film = api.libraryApi.getItem(itemId = itemId.toUUID(), userId = user).content.toMediaItem()
        for (collection in collectionsOf(itemId)) {
            val films = optional { members(collection.id) }.filter { it.kind == ItemKind.MOVIE }
            val at = films.indexOfFirst { it.id == film.id }
            val next = if (at < 0) null else films.drop(at + 1).firstOrNull { !it.played }
            if (next != null) return@call AfterFilm(next, next, Suggestion(Suggestion.Reason.FILM_SERIES, collection.name))
        }
        val similar = optional {
            api.libraryApi.getSimilarItems(itemId = itemId.toUUID(), userId = user, limit = ROW_LIMIT, fields = FIELDS).content.items.map { it.toMediaItem() }
        }
        val rated = suspend {
            optional { items(GetItemsRequest(includeItemTypes = TITLES, isPlayed = false, minCommunityRating = TOP_RATING, sortBy = listOf(ItemSortBy.COMMUNITY_RATING), sortOrder = DESC, limit = ROW_LIMIT)) }
        }
        unseen(similar, film)?.let { (title, play) -> AfterFilm(title, play, Suggestion(Suggestion.Reason.SIMILAR, film.name)) }
            ?: unseen(rated(), film)?.let { (title, play) -> AfterFilm(title, play, Suggestion(Suggestion.Reason.WELL_RATED, null)) }
    }

    /** The first title nobody here started and nobody disliked, with what to play for it. */
    private suspend fun unseen(titles: List<MediaItem>, after: MediaItem): Pair<MediaItem, MediaItem>? {
        for (title in titles.filter { it.id != after.id && !it.played && it.positionTicks == 0L && it.likes != false }) {
            when (title.kind) {
                ItemKind.MOVIE -> return title to title
                ItemKind.SERIES -> optional { listOfNotNull(nextUnseen(title.id)) }.firstOrNull()?.let { return title to it }
                else -> Unit
            }
        }
        return null
    }

    /**
     * The collections [itemId] is in. Jellyfin 12 answers that directly; older servers do not know
     * the question, then the collections are looked through.
     */
    private suspend fun collectionsOf(itemId: String): List<MediaItem> = try {
        api.libraryApi.getItemCollections(itemId = itemId.toUUID(), userId = user).content.items.map { it.toMediaItem() }
    } catch (e: InvalidStatusException) {
        if (e.status != 404) throw e
        val sets = optional { query(GetItemsRequest(includeItemTypes = listOf(BaseItemKind.BOX_SET), sortBy = listOf(ItemSortBy.SORT_NAME), limit = OLD_COLLECTIONS)) }
        coroutineScope {
            sets.map { set -> async { set.takeIf { optional { members(set.id) }.any { it.id == itemId.replace("-", "") } } } }.awaitAll().filterNotNull()
        }
    }

    /** What the household's "new episodes" note on the home screen says: series with new episodes. */
    override suspend fun newEpisodes(): List<MediaItem>? = call { newForYou(PageScope.HOME) }

    override suspend fun nowWatching(): List<NowWatching>? = call {
        api.sessionApi.getSessions().content.mapNotNull { session ->
            val item = session.nowPlayingItem ?: return@mapNotNull null
            val state = session.playState
            val streams = item.mediaStreams.orEmpty()
            val video = streams.firstOrNull { it.type == MediaStreamType.VIDEO }
            val audio = streams.firstOrNull { it.type == MediaStreamType.AUDIO && it.index == state?.audioStreamIndex } ?: streams.firstOrNull { it.type == MediaStreamType.AUDIO }
            // Jellyfin keeps the last conversion's data for a while; it only counts while converting.
            val transcoding = session.transcodingInfo?.takeIf { state?.playMethod == PlayMethod.TRANSCODE }
            NowWatching(
                sessionId = session.id ?: session.deviceId.orEmpty(),
                user = session.userName.orEmpty(),
                device = session.deviceName.orEmpty(),
                client = session.client.orEmpty(),
                title = item.name.orEmpty(),
                seriesName = item.seriesName,
                season = item.parentIndexNumber,
                episode = item.indexNumber,
                positionMs = (state?.positionTicks ?: 0) / TICKS_PER_MS,
                runTimeMs = item.runTimeTicks?.div(TICKS_PER_MS),
                paused = state?.isPaused == true,
                delivery = when {
                    state?.playMethod == PlayMethod.DIRECT_STREAM -> NowWatching.Delivery.DIRECT_STREAM
                    state?.playMethod != PlayMethod.TRANSCODE -> NowWatching.Delivery.DIRECT_PLAY
                    transcoding?.isVideoDirect == true -> NowWatching.Delivery.SOUND_ONLY
                    else -> NowWatching.Delivery.TRANSCODE
                },
                bitrate = transcoding?.bitrate ?: listOfNotNull(video?.bitRate, audio?.bitRate).sum().takeIf { it > 0 },
                videoCodec = video?.codec,
                width = video?.width,
                height = video?.height,
                targetCodec = transcoding?.videoCodec,
                hardware = transcoding?.hardwareAccelerationType?.let { it != HardwareAccelerationType.NONE } == true,
                reasons = transcoding?.transcodeReasons.orEmpty().map { it.serialName },
            )
        }.sortedBy { it.user.lowercase() }
    }

    override suspend fun upcoming(): List<MediaItem>? = call {
        val today = java.time.LocalDate.ofInstant(clock(), ZoneId.systemDefault()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        api.showApi.getUpcomingEpisodes(
            userId = user, limit = UPCOMING_LIMIT, fields = FIELDS, enableImages = true, imageTypeLimit = 1, enableImageTypes = IMAGES, enableUserData = true,
        ).content.items.map { it.toMediaItem() }
            // Jellyfin starts yesterday, because it counts days in UTC.
            .filter { (it.premiereMs ?: 0) >= today }
    }

    override suspend fun localTrailer(itemId: String): MediaItem? = call {
        api.libraryApi.getLocalTrailers(itemId = itemId.toUUID(), userId = user).content.firstOrNull()?.toMediaItem()
    }

    /** Items in the order of [ids], limited to the page. */
    private suspend fun byIds(ids: List<String>, scope: PageScope): List<MediaItem> {
        if (ids.isEmpty()) return emptyList()
        val found = query(GetItemsRequest(ids = ids.map { it.toUUID() }, includeItemTypes = scoped(TITLES, scope))).associateBy { it.id }
        return ids.mapNotNull { found[it] }.inScope(scope)
    }

    /** The server's spellings of [genres], from the genre list of the libraries. */
    private suspend fun names(genres: Set<Genre>): List<String> =
        genreNames().filter { Genre.of(it) in genres }

    @Volatile private var genreCache: List<String>? = null

    private suspend fun genreNames(): List<String> = genreCache ?: api.genreApi.getGenres(
        GetGenresRequest(userId = user, includeItemTypes = TITLES, sortBy = listOf(ItemSortBy.SORT_NAME), enableTotalRecordCount = false),
    ).content.items.mapNotNull { it.name }.also { genreCache = it }

    override suspend fun recentActivity(days: Long): Activity? = call {
        val since = clock().toEpochMilli() - TimeUnit.DAYS.toMillis(days)
        coroutineScope {
            val played = async {
                query(GetItemsRequest(includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE), filters = listOf(ItemFilter.IS_PLAYED), sortBy = listOf(ItemSortBy.DATE_PLAYED), sortOrder = DESC, limit = ACTIVITY_POOL))
                    .mapNotNull { item -> item.lastPlayedMs?.takeIf { it >= since }?.let { (item.seriesId ?: item.id) to it } }
            }
            val loved = async {
                query(GetItemsRequest(includeItemTypes = TITLES, filters = listOf(ItemFilter.IS_FAVORITE_OR_LIKES), sortBy = listOf(ItemSortBy.DATE_PLAYED), sortOrder = DESC, limit = ACTIVITY_POOL))
                    .map { it.id }
            }
            Activity(watched = played.await(), loved = loved.await())
        }
    }

    override suspend fun serverTopTen(days: Long): List<String>? = call {
        val since = LocalDateTime.ofInstant(clock().minusSeconds(TimeUnit.DAYS.toSeconds(days)), ZoneId.systemDefault())
        val log = api.get<org.jellyfin.sdk.model.api.ActivityLogEntryQueryResult>(
            "/System/ActivityLog/Entries",
            queryParameters = mapOf("minDate" to since, "type" to "VideoPlayback", "limit" to ACTIVITY_LOG_LIMIT),
        ).content
        val counts = log.items.mapNotNull { it.itemId }.groupingBy { it }.eachCount()
        if (counts.isEmpty()) return@call emptyList()
        // Episodes count for their series; the log only knows the episode.
        val items = query(GetItemsRequest(ids = counts.keys.map { it.toUUID() }, recursive = true)).associateBy { it.id }
        counts.entries.groupBy { (id, _) -> items[id]?.let { it.seriesId ?: it.id } }
            .filterKeys { it != null }
            .mapValues { (_, entries) -> entries.sumOf { it.value } }
            .entries.sortedByDescending { it.value }.map { it.key!! }.take(HomePlanner.TOP_TEN)
    }

    override suspend fun tmdbIds(): TmdbIds? = call {
        val films = HashMap<Int, String>()
        val series = HashMap<Int, String>()
        // Page by page: a big library at once would be too much for a small stick.
        var start = 0
        while (true) {
            val page = api.libraryApi.getItems(
                GetItemsRequest(
                    userId = user, recursive = true, includeItemTypes = TITLES, hasTmdbId = true, fields = listOf(ItemFields.PROVIDER_IDS),
                    sortBy = listOf(ItemSortBy.SORT_NAME, ItemSortBy.DATE_CREATED), startIndex = start, limit = TMDB_PAGE,
                    enableUserData = false, enableImages = false, enableTotalRecordCount = false,
                ),
            ).content.items
            page.forEach { dto ->
                val id = dto.tmdbId() ?: return@forEach
                (if (dto.type == BaseItemKind.SERIES) series else films).putIfAbsent(id, dto.id.hex())
            }
            start += page.size
            if (page.size < TMDB_PAGE) break
        }
        TmdbIds(films, series)
    }

    override suspend fun playlists(): List<PlaylistChoice>? = call {
        val all = query(GetItemsRequest(includeItemTypes = listOf(BaseItemKind.PLAYLIST), sortBy = listOf(ItemSortBy.SORT_NAME), enableImages = false))
        // Only playlists this profile may change: asking for its own permission never answers 403.
        coroutineScope {
            all.map { playlist ->
                async { playlist.takeIf { optional { listOf(api.playlistApi.getPlaylistUser(playlist.id.toUUID(), user).content.canEdit) }.firstOrNull() == true } }
            }.awaitAll()
        }.filterNotNull().map { PlaylistChoice(it.id, it.name, it.childCount ?: 0) }
    }

    override suspend fun addToPlaylist(playlistId: String, itemIds: List<String>): Boolean = call {
        api.playlistApi.addItemToPlaylist(playlistId = playlistId.toUUID(), ids = itemIds.map { it.toUUID() }, userId = user)
        true
    } ?: false

    override suspend fun createPlaylist(name: String, itemIds: List<String>): String? = call {
        api.playlistApi.createPlaylist(CreatePlaylistDto(name = name, ids = itemIds.map { it.toUUID() }, userId = user, mediaType = null, users = emptyList(), isPublic = false)).content.id
    }

    override suspend fun delete(itemId: String): Boolean = call {
        api.libraryApi.deleteItem(itemId.toUUID())
        true
    } ?: false

    override suspend fun surprise(maxMinutes: Int?, scope: PageScope): MediaItem? = call {
        val types = scoped(TITLES, scope)
        val started = if (BaseItemKind.SERIES in types) lastPlayedBySeries().keys else emptySet()
        val limit = maxMinutes?.let { TimeUnit.MINUTES.toMillis(it.toLong()) * TICKS_PER_MS }
        query(
            GetItemsRequest(
                includeItemTypes = types, isPlayed = false, sortBy = listOf(ItemSortBy.RANDOM), limit = SURPRISE_POOL,
                parentId = scope.libraryId?.toUUID(), genres = scope.genre?.let(::listOf),
            ),
        ).inScope(scope)
            .filter { it.likes != false && it.positionTicks == 0L && it.id !in started }
            .firstOrNull { limit == null || it.runTimeTicks in 1..limit }
    }

    override suspend fun screensaver(unwatchedOnly: Boolean, maxAge: Int?): List<MediaItem>? = call {
        query(
            GetItemsRequest(
                includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES), sortBy = listOf(ItemSortBy.RANDOM), limit = SCREENSAVER_POOL,
                imageTypes = listOf(ImageType.BACKDROP), isPlayed = if (unwatchedOnly) false else null,
                // Jellyfin reads a bare number as an age (LocalizationManager.GetRatingScore).
                maxOfficialRating = maxAge?.toString(), hasOfficialRating = if (maxAge != null) true else null,
            ),
        ).filter { it.backdrop != null && it.likes != false }
    }

    override suspend fun setLikes(itemId: String, likes: Boolean?): Boolean = call {
        if (likes == null) api.userDataApi.deleteUserItemRating(itemId = itemId.toUUID(), userId = user)
        else api.userDataApi.updateUserItemRating(itemId = itemId.toUUID(), userId = user, likes = likes)
        true
    } ?: false

    override suspend fun homeSignals(scope: PageScope): HomeSignals? = call {
        val parent = scope.libraryId?.toUUID()
        val titles = scoped(TITLES, scope)
        coroutineScope {
            val finished = async {
                items(GetItemsRequest(includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE), isPlayed = true, sortBy = listOf(ItemSortBy.DATE_PLAYED), sortOrder = DESC, limit = FINISHED_POOL, parentId = parent), people = true)
                    .map { if (it.kind == ItemKind.EPISODE && it.seriesId != null) it.copy(id = it.seriesId, name = it.seriesName ?: it.name, people = emptyList()) else it }
                    .distinctBy { it.id }
            }
            val genres = async {
                api.genreApi.getGenres(GetGenresRequest(userId = user, includeItemTypes = titles, parentId = parent, sortBy = listOf(ItemSortBy.SORT_NAME), enableTotalRecordCount = false))
                    .content.items.mapNotNull { it.name }
            }
            val watched = async {
                items(GetItemsRequest(includeItemTypes = titles, parentId = parent, filters = listOf(ItemFilter.IS_PLAYED), sortBy = listOf(ItemSortBy.DATE_PLAYED), sortOrder = DESC, limit = WATCHED_POOL))
                    .flatMap { it.genres }.groupingBy { it }.eachCount()
            }
            val liked = async {
                optional {
                    items(GetItemsRequest(includeItemTypes = titles, parentId = parent, filters = listOf(ItemFilter.LIKES), sortBy = listOf(ItemSortBy.DATE_PLAYED), sortOrder = DESC, limit = LIKED_POOL))
                }
            }
            val extra = async { daily(scope) }
            listOf(finished, genres, watched, liked).awaitAll()
            val (tags, collections, countries) = extra.await()
            HomeSignals(finished.await(), genres.await(), watched.await(), tags = tags, liked = liked.await(), collections = collections, countries = countries)
        }
    }

    /** Tags, collections and countries change slowly: asked once a day per page. */
    private val dailyCache = java.util.concurrent.ConcurrentHashMap<String, Pair<java.time.LocalDate, Triple<List<String>, List<MediaItem>, Map<String, Int>>>>()

    private suspend fun daily(scope: PageScope): Triple<List<String>, List<MediaItem>, Map<String, Int>> {
        val today = java.time.LocalDate.ofInstant(clock(), ZoneId.systemDefault())
        dailyCache[scope.key]?.let { (day, value) -> if (day == today) return value }
        val parent = scope.libraryId?.toUUID()
        val titles = scoped(TITLES, scope)
        val value = coroutineScope {
            val tags = async {
                optional { api.filterApi.getQueryFiltersLegacy(userId = user, parentId = parent, includeItemTypes = titles).content.tags.orEmpty() }
            }
            val collections = async {
                optional {
                    if (scope.category == Category.SERIES) emptyList() else
                        query(GetItemsRequest(includeItemTypes = listOf(BaseItemKind.BOX_SET), sortBy = listOf(ItemSortBy.SORT_NAME), limit = WIDE_POOL))
                            .filter { (it.childCount ?: 0) >= MIN_COLLECTION }
                }
            }
            val countries = async {
                optional {
                    query(GetItemsRequest(includeItemTypes = titles, parentId = parent, limit = COUNTRY_POOL, enableImages = false), countries = true)
                        .flatMap { it.countries }
                }.groupingBy { it }.eachCount()
            }
            Triple(tags.await(), collections.await(), countries.await())
        }
        dailyCache[scope.key] = today to value
        return value
    }

    override suspend fun item(itemId: String): MediaItem? = call {
        api.libraryApi.getItem(itemId = itemId.toUUID(), userId = user).content.toMediaItem()
    }

    override suspend fun lookUp(itemId: String): Lookup? = call {
        try {
            Lookup(api.libraryApi.getItem(itemId = itemId.toUUID(), userId = user).content.toMediaItem())
        } catch (e: InvalidStatusException) {
            if (e.status == 404) Lookup(null) else throw e
        }
    }

    override suspend fun details(itemId: String): ItemDetails? = call {
        val id = itemId.toUUID()
        val dto = api.libraryApi.getItem(itemId = id, userId = user).content
        val item = dto.toMediaItem(peopleLimit = DETAILS_PEOPLE)
        coroutineScope {
            val trailers = async { optional { if ((dto.localTrailerCount ?: 0) > 0) api.libraryApi.getLocalTrailers(itemId = id, userId = user).content.map { it.toMediaItem() } else emptyList() } }
            val extras = async {
                optional {
                    val special = if ((dto.specialFeatureCount ?: 0) > 0) api.libraryApi.getSpecialFeatures(itemId = id, userId = user).content.map { it.toMediaItem() } else emptyList()
                    // Additional parts of a film split over several files play as extras too.
                    val parts = if (item.kind == ItemKind.MOVIE && (dto.partCount ?: 0) > 1) api.videoApi.getAdditionalPart(itemId = id, userId = user).content.items.map { it.toMediaItem() } else emptyList()
                    parts + special
                }
            }
            val similar = async {
                optional {
                    if (item.kind == ItemKind.EPISODE || item.kind == ItemKind.BOX_SET) emptyList() else
                        api.libraryApi.getSimilarItems(itemId = id, userId = user, limit = ROW_LIMIT, fields = FIELDS).content.items.map { it.toMediaItem() }
                }
            }
            val seasons = async {
                optional {
                    if (item.kind != ItemKind.SERIES) emptyList() else api.showApi.getSeasons(
                        GetSeasonsRequest(seriesId = id, userId = user, fields = FIELDS, enableUserData = true, imageTypeLimit = 1, enableImageTypes = IMAGES),
                    ).content.items.map { it.toMediaItem() }
                }
            }
            val nextUp = async {
                optional {
                    if (item.kind != ItemKind.SERIES) emptyList() else api.showApi.getNextUp(
                        GetNextUpRequest(
                            userId = user, seriesId = id, limit = 1, fields = FIELDS, enableResumable = true, enableUserData = true,
                            imageTypeLimit = 1, enableImageTypes = IMAGES, enableTotalRecordCount = false,
                        ),
                    ).content.items.map { it.toMediaItem() }
                }
            }
            val members = async {
                optional {
                    when (item.kind) {
                        ItemKind.BOX_SET -> query(GetItemsRequest(parentId = id, recursive = false, sortBy = listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME)))
                        // A playlist keeps its own order.
                        ItemKind.PLAYLIST -> api.playlistApi.getPlaylistItems(
                            playlistId = id, userId = user, fields = FIELDS, enableUserData = true, imageTypeLimit = 1, enableImageTypes = IMAGES,
                        ).content.items.map { it.toMediaItem() }
                        else -> emptyList()
                    }
                }
            }
            ItemDetails(
                item = item,
                versions = dto.mediaSources.orEmpty().map { it.toVersion(item.name) },
                chapters = dto.chapters.orEmpty().mapIndexed { index, chapter ->
                    Chapter(chapter.name.orEmpty(), chapter.startPositionTicks, chapter.imageTag?.let { ImageRef(item.id, "Chapter/$index", it) })
                },
                studios = dto.studios.orEmpty().mapNotNull { it.name },
                tagline = dto.taglines?.firstOrNull()?.takeIf { it.isNotBlank() },
                trailers = trailers.await(),
                extras = extras.await(),
                similar = similar.await(),
                seasons = seasons.await(),
                nextUp = nextUp.await().firstOrNull(),
                members = members.await(),
                onlineTrailers = dto.remoteTrailers.orEmpty().mapNotNull { trailer ->
                    trailer.url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { OnlineTrailer(trailer.name.orEmpty(), it) }
                },
                tmdbId = dto.tmdbId(),
            )
        }
    }

    override suspend fun episodes(seriesId: String, seasonId: String): List<MediaItem>? = call {
        api.showApi.getEpisodes(
            GetEpisodesRequest(
                seriesId = seriesId.toUUID(), userId = user, seasonId = seasonId.toUUID(), fields = FIELDS + ItemFields.MEDIA_SOURCE_COUNT,
                enableUserData = true, imageTypeLimit = 1, enableImageTypes = IMAGES,
            ),
        ).content.items.map { it.toMediaItem() }
    }

    override suspend fun person(personId: String): PersonDetails? = call {
        val id = personId.toUUID()
        val dto = api.libraryApi.getItem(itemId = id, userId = user).content
        val films = query(GetItemsRequest(personIds = listOf(id), includeItemTypes = TITLES, sortBy = listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.PRODUCTION_YEAR), sortOrder = DESC, limit = FILMOGRAPHY_LIMIT))
        PersonDetails(
            person = dto.toMediaItem(),
            born = dto.premiereDate?.toLocalDate(),
            died = dto.endDate?.toLocalDate(),
            birthPlace = dto.productionLocations?.firstOrNull()?.takeIf { it.isNotBlank() },
            filmography = films,
        )
    }

    override suspend fun browse(query: BrowseQuery, start: Int, limit: Int): BrowsePage? = call {
        if (query.hdr) {
            val all = hdrList(query)
            BrowsePage(all.drop(start).take(limit), all.size)
        } else {
            val result = api.libraryApi.getItems(browseRequest(query).copy(startIndex = start, limit = limit, enableTotalRecordCount = true)).content
            BrowsePage(result.items.map { it.toMediaItem() }, result.totalRecordCount)
        }
    }

    override suspend fun letterIndex(query: BrowseQuery, letter: Char): Int? = call {
        if (letter == '#') return@call 0
        if (query.hdr) {
            val all = hdrList(query)
            val index = all.indexOfFirst { sortKey(it.name) >= letter.lowercase() }
            return@call if (index < 0) all.size else index
        }
        suspend fun countBelow(bound: Char): Int = api.libraryApi.getItems(
            browseRequest(query).copy(nameLessThan = bound.toString(), limit = 0, enableTotalRecordCount = true, fields = emptyList(), enableImages = false, enableUserData = false),
        ).content.totalRecordCount
        if (!query.descending) countBelow(letter) else {
            val total = api.libraryApi.getItems(browseRequest(query).copy(limit = 0, enableTotalRecordCount = true, fields = emptyList(), enableImages = false)).content.totalRecordCount
            total - countBelow(letter + 1)
        }
    }

    override suspend fun genres(films: Boolean, libraryId: String?): List<String>? = call {
        api.genreApi.getGenres(
            GetGenresRequest(userId = user, includeItemTypes = if (films) FILMS else SHOWS, parentId = libraryId?.toUUID(), sortBy = listOf(ItemSortBy.SORT_NAME), enableTotalRecordCount = false),
        ).content.items.mapNotNull { it.name }
    }

    override suspend fun libraries(): List<MediaItem>? = call {
        api.userViewApi.getUserViews(userId = user).content.items.map { it.toMediaItem() }
            // Live TV has its own place in the rail.
            .filterNot { it.collectionType == "livetv" }
    }

    override suspend fun children(parent: MediaItem, start: Int, limit: Int): BrowsePage? = call {
        val id = parent.id.toUUID()
        // Film and series libraries list their titles; everything else (home videos, mixed, folders) its own folders and files.
        val request = when (parent.collectionType) {
            "movies" -> GetItemsRequest(parentId = id, includeItemTypes = FILMS, recursive = true)
            "tvshows" -> GetItemsRequest(parentId = id, includeItemTypes = SHOWS, recursive = true)
            "boxsets" -> GetItemsRequest(parentId = id, includeItemTypes = listOf(BaseItemKind.BOX_SET), recursive = true)
            else -> GetItemsRequest(parentId = id, recursive = false)
        }
        val result = api.libraryApi.getItems(
            request.copy(
                userId = user, sortBy = listOf(ItemSortBy.IS_FOLDER, ItemSortBy.SORT_NAME), startIndex = start, limit = limit, fields = FIELDS,
                enableUserData = true, imageTypeLimit = 1, enableImageTypes = IMAGES, enableTotalRecordCount = true,
            ),
        ).content
        BrowsePage(result.items.map { it.toMediaItem() }, result.totalRecordCount)
    }

    override suspend fun photos(folderId: String, recursive: Boolean): List<MediaItem>? = call {
        api.libraryApi.getItems(
            GetItemsRequest(
                userId = user, parentId = folderId.toUUID(), recursive = recursive, includeItemTypes = listOf(BaseItemKind.PHOTO), limit = PHOTOS,
                sortBy = if (recursive) listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.SORT_NAME) else listOf(ItemSortBy.SORT_NAME),
                enableUserData = true, imageTypeLimit = 1, enableImageTypes = listOf(ImageType.PRIMARY), enableTotalRecordCount = false,
            ),
        ).content.items.map { it.toMediaItem() }
    }

    override suspend fun favorites(): List<MediaItem>? = call { favoriteItems() }

    private suspend fun favoriteItems() =
        query(GetItemsRequest(isFavorite = true, includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES, BaseItemKind.EPISODE, BaseItemKind.BOX_SET, BaseItemKind.VIDEO), sortBy = listOf(ItemSortBy.SORT_NAME)))

    override suspend fun search(term: String): SearchResults? = call {
        val text = term.trim()
        if (text.isEmpty()) return@call SearchResults()
        coroutineScope {
            fun find(types: List<BaseItemKind>) = async { query(GetItemsRequest(searchTerm = text, includeItemTypes = types, limit = SEARCH_LIMIT)) }
            val films = find(FILMS)
            val series = find(SHOWS)
            val episodes = find(listOf(BaseItemKind.EPISODE))
            val other = find(listOf(BaseItemKind.BOX_SET, BaseItemKind.PLAYLIST, BaseItemKind.VIDEO))
            val people = async {
                optional {
                    api.personApi.getPersons(
                        GetPersonsRequest(userId = user, searchTerm = text, limit = SEARCH_LIMIT, enableImageTypes = listOf(ImageType.PRIMARY), imageTypeLimit = 1),
                    ).content.items.map { it.toMediaItem() }
                }
            }
            SearchResults(films.await(), series.await(), episodes.await(), people.await(), other.await())
        }
    }

    private fun browseRequest(query: BrowseQuery) = GetItemsRequest(
        userId = user,
        recursive = true,
        includeItemTypes = if (query.films) FILMS else SHOWS,
        parentId = query.libraryId?.toUUID(),
        sortBy = when (query.sort) {
            BrowseSort.NAME -> listOf(ItemSortBy.SORT_NAME)
            BrowseSort.DATE_ADDED -> listOf(if (query.films) ItemSortBy.DATE_CREATED else ItemSortBy.DATE_LAST_CONTENT_ADDED, ItemSortBy.SORT_NAME)
            BrowseSort.RELEASE_DATE -> listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME)
            BrowseSort.RATING -> listOf(ItemSortBy.COMMUNITY_RATING, ItemSortBy.SORT_NAME)
            BrowseSort.CRITIC_RATING -> listOf(ItemSortBy.CRITIC_RATING, ItemSortBy.SORT_NAME)
            BrowseSort.RUNTIME -> listOf(ItemSortBy.RUNTIME, ItemSortBy.SORT_NAME)
            BrowseSort.DATE_PLAYED -> listOf(ItemSortBy.DATE_PLAYED, ItemSortBy.SORT_NAME)
            BrowseSort.PLAY_COUNT -> listOf(ItemSortBy.PLAY_COUNT, ItemSortBy.SORT_NAME)
            BrowseSort.PARENTAL_RATING -> listOf(ItemSortBy.OFFICIAL_RATING, ItemSortBy.SORT_NAME)
            BrowseSort.RANDOM -> listOf(ItemSortBy.RANDOM)
        },
        sortOrder = if (query.descending) DESC else ASC,
        genres = query.genre?.let(::listOf),
        years = query.decade?.let { (it until it + 10).toList() },
        isPlayed = if (query.unseen) false else null,
        isFavorite = if (query.favourites) true else null,
        is4k = if (query.uhd && query.films) true else null,
        fields = FIELDS,
        enableUserData = true,
        imageTypeLimit = 1,
        enableImageTypes = IMAGES,
    )

    /**
     * Jellyfin cannot filter by HDR, so the grid reads the picture format of every matching film once
     * and keeps the list while the filter stays the same.
     */
    private suspend fun hdrList(query: BrowseQuery): List<MediaItem> {
        hdrCache?.let { (key, list) -> if (key == query) return list }
        val request = browseRequest(query.copy(hdr = false)).copy(fields = FIELDS + ItemFields.MEDIA_STREAMS, enableTotalRecordCount = false)
        val list = api.libraryApi.getItems(request).content.items
            .filter { dto -> dto.mediaStreams.orEmpty().firstOrNull { it.type == org.jellyfin.sdk.model.api.MediaStreamType.VIDEO }.range() != VideoRange.SDR }
            .map { it.toMediaItem() }
        hdrCache = query to list
        return list
    }

    @Volatile private var hdrCache: Pair<BrowseQuery, List<MediaItem>>? = null

    private fun sortKey(name: String) = name.lowercase().removePrefix("the ").removePrefix("a ").removePrefix("an ")

    /** Parts of a page that may fail on their own: the page still shows the rest. */
    private suspend fun <T> optional(block: suspend () -> List<T>): List<T> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.proxyChallenge()) throw ProxyExpiredException()
        AppLog.w(TAG, "Part of a page failed: ${e::class.simpleName}")
        emptyList()
    }

    override suspend fun setPlayed(itemId: String, played: Boolean): Boolean = call {
        if (played) api.userDataApi.markPlayedItem(itemId = itemId.toUUID(), userId = user) else api.userDataApi.markUnplayedItem(itemId = itemId.toUUID(), userId = user)
        true
    } ?: false

    override suspend fun setFavorite(itemId: String, favorite: Boolean): Boolean = call {
        if (favorite) api.userDataApi.markFavoriteItem(itemId = itemId.toUUID(), userId = user) else api.userDataApi.unmarkFavoriteItem(itemId = itemId.toUUID(), userId = user)
        true
    } ?: false

    override suspend fun hideFromResume(itemId: String): Boolean = call {
        api.userDataApi.updateItemUserData(itemId = itemId.toUUID(), userId = user, data = UpdateUserItemDataDto(playbackPositionTicks = 0))
        true
    } ?: false

    override suspend fun userData(itemId: String): RemoteUserData? = try {
        val data = api.userDataApi.getItemUserData(itemId = itemId.toUUID(), userId = user).content
        RemoteUserData(data.playbackPositionTicks, data.played, data.lastPlayedDate?.atZone(ZoneId.systemDefault())?.toInstant())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.proxyChallenge()) throw ProxyExpiredException()
        if (e is InvalidStatusException && e.status == 404) null else throw e
    }

    override suspend fun sendPosition(itemId: String, positionTicks: Long, played: Boolean, at: Instant) {
        try {
            api.userDataApi.updateItemUserData(
                itemId = itemId.toUUID(),
                userId = user,
                data = UpdateUserItemDataDto(
                    playbackPositionTicks = positionTicks,
                    played = played,
                    lastPlayedDate = LocalDateTime.ofInstant(at, ZoneId.systemDefault()),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.proxyChallenge()) throw ProxyExpiredException()
            throw e
        }
    }

    private suspend fun resume(limit: Int, scope: PageScope = PageScope.HOME): List<MediaItem> = api.libraryApi.getResumeItems(
        GetResumeItemsRequest(
            userId = user, limit = limit, fields = FIELDS, mediaTypes = listOf(MediaType.VIDEO), enableUserData = true,
            parentId = scope.libraryId?.toUUID(),
            includeItemTypes = when (scope.category) {
                Category.ALL -> null
                Category.FILMS -> FILMS
                Category.SERIES -> listOf(BaseItemKind.EPISODE)
            },
            imageTypeLimit = 1, enableImageTypes = IMAGES, enableTotalRecordCount = false,
        ),
    ).content.items.map { it.toMediaItem() }

    private suspend fun items(request: GetItemsRequest, people: Boolean = false): List<MediaItem> = query(request, people)

    private suspend fun query(request: GetItemsRequest, people: Boolean = false, episodes: Boolean = false, countries: Boolean = false): List<MediaItem> = api.libraryApi.getItems(
        request.copy(
            userId = user,
            recursive = request.recursive ?: true,
            fields = FIELDS + request.fields.orEmpty() + listOfNotNull(
                if (people) ItemFields.PEOPLE else null,
                if (episodes) ItemFields.RECURSIVE_ITEM_COUNT else null,
                if (countries) ItemFields.PRODUCTION_LOCATIONS else null,
            ),
            enableUserData = true,
            imageTypeLimit = 1,
            enableImageTypes = if (request.enableImages == false) null else IMAGES,
            enableTotalRecordCount = false,
        ),
    ).content.items.map { it.toMediaItem() }

    private fun List<MediaItem>.unseenFirst() = sortedBy { it.played }

    /** The kinds of [types] that belong on a page; empty when the row has nothing to show there. */
    private fun scoped(types: Collection<BaseItemKind>, scope: PageScope): List<BaseItemKind> = when (scope.category) {
        Category.ALL -> types.toList()
        Category.FILMS -> types.filter { it == BaseItemKind.MOVIE || it == BaseItemKind.BOX_SET }
        Category.SERIES -> types.filter { it == BaseItemKind.SERIES || it == BaseItemKind.EPISODE || it == BaseItemKind.SEASON }
    }

    /** Items of other kinds or genres than the page's are left out (similar items, resume rows). */
    private fun List<MediaItem>.inScope(scope: PageScope): List<MediaItem> = filter { item ->
        val kind = when (scope.category) {
            Category.ALL -> true
            Category.FILMS -> item.kind == ItemKind.MOVIE || item.kind == ItemKind.BOX_SET
            Category.SERIES -> item.kind == ItemKind.SERIES || item.kind == ItemKind.EPISODE || item.kind == ItemKind.SEASON
        }
        val genre = scope.genre
        kind && (genre == null || item.kind == ItemKind.EPISODE || item.genres.any { it.equals(genre, ignoreCase = true) })
    }

    private fun backdrop(item: BaseItemDto): HttpUrl? {
        item.backdropImageTags?.firstOrNull()?.let { return image(item, "Backdrop/0", it, 1920) }
        item.imageTags?.get(ImageType.PRIMARY)?.let { return image(item, "Primary", it, 1920) }
        return null
    }

    private fun image(item: BaseItemDto, type: String, tag: String, maxWidth: Int): HttpUrl =
        address.resolve("Items/${item.id.hex()}/Images/$type").newBuilder()
            .addQueryParameter("tag", tag)
            .addQueryParameter("maxWidth", maxWidth.toString())
            .addQueryParameter("quality", "90")
            .build()

    private suspend fun <T> call(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.proxyChallenge()) throw ProxyExpiredException()
        AppLog.w(TAG, "Library request failed", e)
        null
    }

    private companion object {
        const val TAG = "Library"
        const val TICKS_PER_MS = 10_000L
        const val ROW_LIMIT = 24
        const val PHOTOS = 5_000
        const val TMDB_PAGE = 500
        const val POOL = 60
        const val UPCOMING_LIMIT = 100
        const val WIDE_POOL = 200
        const val FINISHED_POOL = 40
        const val WATCHED_POOL = 200
        const val TOP_RATING = 7.0
        const val FORGOTTEN_DAYS = 30L
        const val WATCH_AGAIN_DAYS = 365L
        const val DETAILS_PEOPLE = 200
        const val FILMOGRAPHY_LIMIT = 300
        const val SEARCH_LIMIT = 30
        const val SHORT_FROM = 40L * 60 * 10_000_000
        const val SHORT_UNTIL = 100L * 60 * 10_000_000
        const val LONG_FROM = 140L * 60 * 10_000_000
        const val GOOD_RATING = 6.5f
        const val GEM_RATING = 7.5
        const val GEM_DAYS = 90L
        const val GEM_SKIP = 10
        const val LONG_TIME_DAYS = 60L
        const val FOLLOWED_DAYS = 365L
        const val PREMIERE_DAYS = 45L
        const val ANNIVERSARY_DAYS = 3L
        val ANNIVERSARIES = listOf(10, 15, 20, 25, 30, 35, 40, 45, 50, 60, 70, 75)
        const val COUNTRY_POOL = 3000
        const val CLASSIC_BEFORE = 1980
        const val CLASSIC_RATING = 7.5
        const val CONTINUE_SETS = 12
        const val OLD_COLLECTIONS = 40
        const val MIN_COLLECTION = 3
        const val LIKED_POOL = 20
        const val ACTIVITY_POOL = 300
        const val ACTIVITY_LOG_LIMIT = 2000
        val ADULT_GENRES = setOf(Genre.HORROR, Genre.THRILLER, Genre.WAR, Genre.CRIME)
        val FIELDS = listOf(ItemFields.OVERVIEW, ItemFields.GENRES, ItemFields.CHILD_COUNT, ItemFields.DATE_CREATED, ItemFields.DATE_LAST_MEDIA_ADDED, ItemFields.WIDTH, ItemFields.HEIGHT)
        val IMAGES = listOf(ImageType.PRIMARY, ImageType.BACKDROP, ImageType.LOGO, ImageType.THUMB, ImageType.BANNER)
        val FILMS = listOf(BaseItemKind.MOVIE)
        val SHOWS = listOf(BaseItemKind.SERIES)
        val TITLES = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES)
        const val SCREENSAVER_POOL = 40
        const val SURPRISE_POOL = 60
        val DESC = listOf(SortOrder.DESCENDING)
        val ASC = listOf(SortOrder.ASCENDING)
    }
}

/** Next up: series watched within [days] (0: no limit), and whether finished series come back to watch again. */
data class NextUpOptions(val days: Int = 365, val rewatching: Boolean = false) {
    fun cutoff(now: Instant): java.time.LocalDateTime? =
        if (days <= 0) null else java.time.LocalDateTime.ofInstant(now.minus(days.toLong(), java.time.temporal.ChronoUnit.DAYS), java.time.ZoneOffset.UTC)
}

private fun BaseItemDto.tmdbId(): Int? = providerIds?.entries?.firstOrNull { it.key.equals("Tmdb", ignoreCase = true) }?.value?.toIntOrNull()
