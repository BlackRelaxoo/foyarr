package io.github.blackrelaxoo.foyarr.core.data.home

import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.settings.HomeSection
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Genres Foyarr knows by name, so rows get translated titles and combinations can be found.
 * Jellyfin sends genre names in the language of its metadata; English and German are recognised.
 * Unknown genres still get rows, titled with the server's own name.
 */
enum class Genre(vararg val names: String) {
    ACTION("action"),
    ADVENTURE("adventure", "abenteuer"),
    ANIMATION("animation", "zeichentrick"),
    COMEDY("comedy", "komödie", "komoedie"),
    CRIME("crime", "krimi", "kriminalfilm"),
    DOCUMENTARY("documentary", "dokumentarfilm", "dokumentation"),
    DRAMA("drama"),
    FAMILY("family", "familie", "familienfilm"),
    FANTASY("fantasy"),
    HISTORY("history", "historie", "historienfilm"),
    HORROR("horror"),
    MUSIC("music", "musik", "musical"),
    MYSTERY("mystery"),
    ROMANCE("romance", "liebesfilm", "romantik"),
    SCIENCE_FICTION("science fiction", "sci-fi", "science-fiction", "sci-fi & fantasy"),
    THRILLER("thriller"),
    WAR("war", "kriegsfilm", "krieg", "war & politics"),
    WESTERN("western"),
    BIOGRAPHY("biography", "biografie", "biopic"),
    ;

    companion object {
        private val byName = entries.flatMap { genre -> genre.names.map { it to genre } }.toMap()

        fun of(name: String): Genre? = byName[name.trim().lowercase()]
    }
}

/** Genre combinations that get a row of their own when the library has them. */
enum class GenreCombo(val first: Genre, val second: Set<Genre>) {
    ACTION_COMEDIES(Genre.ACTION, setOf(Genre.COMEDY)),
    DARK_THRILLERS(Genre.THRILLER, setOf(Genre.CRIME, Genre.MYSTERY, Genre.HORROR)),
    ROMANTIC_COMEDIES(Genre.ROMANCE, setOf(Genre.COMEDY)),
    SCIENCE_FICTION_ACTION(Genre.SCIENCE_FICTION, setOf(Genre.ACTION)),
    CRIME_DRAMAS(Genre.CRIME, setOf(Genre.DRAMA)),
    FAMILY_ANIMATION(Genre.ANIMATION, setOf(Genre.FAMILY)),
    HORROR_COMEDIES(Genre.HORROR, setOf(Genre.COMEDY)),
    FANTASY_ADVENTURES(Genre.FANTASY, setOf(Genre.ADVENTURE)),
    HISTORICAL_DRAMAS(Genre.HISTORY, setOf(Genre.DRAMA, Genre.WAR)),
    ;

    fun matches(genres: List<String>): Boolean {
        val known = genres.mapNotNull(Genre::of).toSet()
        return first in known && known.any { it in second }
    }
}

/**
 * Moods built from genres and tags of the library (IDEAS N1). A title fits when it has one of
 * [genres] (or a tag with one of [tagWords]) and none of [without]. Moods the library has no data
 * for never get a row.
 */
enum class Mood(val genres: Set<Genre>, val without: Set<Genre> = emptySet(), val tagWords: List<String> = emptyList(), val maxMinutes: Int? = null) {
    FEEL_GOOD(
        setOf(Genre.COMEDY, Genre.FAMILY, Genre.ANIMATION, Genre.ROMANCE, Genre.MUSIC),
        without = setOf(Genre.HORROR, Genre.THRILLER, Genre.WAR, Genre.CRIME),
        tagWords = listOf("feel-good", "feel good", "heartwarming", "wohlfühl"),
    ),
    NOT_FOR_THE_FAINT_HEARTED(setOf(Genre.HORROR, Genre.THRILLER), tagWords = listOf("gore", "slasher", "psychological thriller")),
    TO_LAUGH(setOf(Genre.COMEDY), without = setOf(Genre.DRAMA, Genre.ROMANCE, Genre.HORROR)),
    TRUE_STORIES(setOf(Genre.BIOGRAPHY), tagWords = listOf("true story", "based on true", "based on a true", "biography", "biographical", "wahre geschichte", "wahren begebenheit")),
    SWITCH_OFF(
        setOf(Genre.COMEDY, Genre.ANIMATION, Genre.ADVENTURE, Genre.FAMILY),
        without = setOf(Genre.DRAMA, Genre.HORROR, Genre.WAR, Genre.THRILLER, Genre.DOCUMENTARY),
        maxMinutes = 110,
    ),
    ;

    /** The tags of the library that belong to this mood. */
    fun tagsIn(tags: List<String>): List<String> = tags.filter { tag -> tagWords.any { tag.lowercase().contains(it) } }

    fun matches(item: MediaItem): Boolean {
        val known = item.genres.mapNotNull(Genre::of).toSet()
        val byGenre = known.any { it in genres } && known.none { it in without }
        val byTag = tagsIn(item.tags).isNotEmpty() && known.none { it in without }
        val short = maxMinutes == null || item.runTimeTicks in 1 until maxMinutes * 60L * 10_000_000
        return (byGenre || byTag) && short
    }
}

/** Rows that belong to the time of day or week, in the device's time. */
enum class TimeSlot {
    /** From 19:00 to 3:00: thrillers, crime and mysteries. */
    EVENING,

    /** Saturday and Sunday: films longer than 140 minutes. */
    WEEKEND,

    /** Sunday from 12:00 to 18:00: family films. */
    SUNDAY_AFTERNOON,
    ;

    companion object {
        fun at(date: java.time.LocalDate, time: java.time.LocalTime): List<TimeSlot> = buildList {
            if (time.hour >= 19 || time.hour < 3) add(EVENING)
            val day = date.dayOfWeek
            if (day == java.time.DayOfWeek.SATURDAY || day == java.time.DayOfWeek.SUNDAY) add(WEEKEND)
            if (day == java.time.DayOfWeek.SUNDAY && time.hour in 12 until 18) add(SUNDAY_AFTERNOON)
        }
    }
}

/** Which rows may not follow each other: two rows of the same kind never stand together. */
enum class RowKind {
    FIXED, BECAUSE, PERSON, GENRE, DECADE, SHORT, TOP_RATED, FORGOTTEN, WATCH_AGAIN, COLLECTIONS, SEASONAL, FINISHED,
    MOOD, TIME, FAMILY, TOGETHER, TOP_TEN, GEMS, NEW_EPISODES, DATE, COUNTRY, AWARDS, SERIES_NEXT, OUTSIDE,
}

/** What a curated page shows: everything (home), films or series. */
@Serializable
enum class Category { ALL, FILMS, SERIES }

/**
 * Which curated page: home, Films, Series, or the page of one genre within Films or Series.
 * [libraryId] limits the page to one library when someone has several.
 */
@Serializable
data class PageScope(val category: Category = Category.ALL, val genre: String? = null, val libraryId: String? = null) {
    val key: String
        get() = buildString {
            append(category.name.lowercase())
            genre?.let { append("-genre-").append(it.lowercase()) }
            libraryId?.let { append("-lib-").append(it) }
        }

    val isHome: Boolean get() = this == HOME

    companion object {
        val HOME = PageScope()
        val FILMS = PageScope(Category.FILMS)
        val SERIES = PageScope(Category.SERIES)
    }
}

/**
 * A row of the home screen: what it shows and how its items are found. The app turns each into a
 * complete, translated sentence; nothing here is shown as is except names from the library.
 */
@Serializable
sealed interface RowSpec {
    val key: String
    val kind: RowKind

    /** OK plays at once in these rows; elsewhere it opens the details. */
    val playsOnOk: Boolean get() = false

    /** Tiles are wide (372×209 in the design) instead of posters. */
    val wide: Boolean get() = false

    @Serializable @SerialName("continue")
    data object ContinueWatching : RowSpec {
        override val key = "continue"
        override val kind = RowKind.FIXED
        override val playsOnOk = true
        override val wide = true
    }

    @Serializable @SerialName("next-up")
    data object NextUp : RowSpec {
        override val key = "next-up"
        override val kind = RowKind.FIXED
        override val playsOnOk = true
        override val wide = true
    }

    /** "Your requests" (IDEAS S1): what this profile asked for through Seerr and what became of it. */
    @Serializable @SerialName("requests")
    data object Requests : RowSpec {
        override val key = "requests"
        override val kind = RowKind.FIXED
        override val wide = true
    }

    /** "Trending but not here yet" (S5). Like the next two only on the Discover page, from Seerr. */
    @Serializable @SerialName("outside-trending")
    data object TrendingOutside : RowSpec {
        override val key = "outside-trending"
        override val kind = RowKind.OUTSIDE
    }

    /** "Coming soon": films or new series that are not out yet. */
    @Serializable @SerialName("outside-coming")
    data class ComingSoon(val films: Boolean) : RowSpec {
        override val key = if (films) "outside-coming-films" else "outside-coming-series"
        override val kind = RowKind.OUTSIDE
    }

    /** "Popular on {name}", a streaming service. */
    @Serializable @SerialName("outside-service")
    data class PopularOn(val service: Int, val name: String) : RowSpec {
        override val key = "outside-service-$service"
        override val kind = RowKind.OUTSIDE
    }

    @Serializable @SerialName("recent-films")
    data object RecentFilms : RowSpec {
        override val key = "recent-films"
        override val kind = RowKind.FIXED
    }

    @Serializable @SerialName("recent-series")
    data object RecentSeries : RowSpec {
        override val key = "recent-series"
        override val kind = RowKind.FIXED
    }

    /** "Because you watched {title}": items similar to [itemId]. */
    @Serializable @SerialName("because")
    data class BecauseYouWatched(val itemId: String, val title: String) : RowSpec {
        override val key = "because-$itemId"
        override val kind = RowKind.BECAUSE
    }

    /** "More with {name}" for actors, "More by {name}" for directors. */
    @Serializable @SerialName("person")
    data class Person(val personId: String, val name: String, val director: Boolean) : RowSpec {
        override val key = "person-$personId"
        override val kind = RowKind.PERSON
    }

    /** One genre, [name] as the server spells it. */
    @Serializable @SerialName("genre")
    data class OneGenre(val name: String) : RowSpec {
        override val key = "genre-${name.lowercase()}"
        override val kind = RowKind.GENRE
    }

    /** A combination such as "Action comedies"; [names] are the server's spellings of its first genre. */
    @Serializable @SerialName("combo")
    data class Combo(val combo: GenreCombo, val names: List<String>) : RowSpec {
        override val key = "combo-${combo.name.lowercase()}"
        override val kind = RowKind.GENRE
    }

    /** Films of a decade, [start] like 1990. */
    @Serializable @SerialName("decade")
    data class Decade(val start: Int) : RowSpec {
        override val key = "decade-$start"
        override val kind = RowKind.DECADE
    }

    @Serializable @SerialName("short")
    data object UnderHundredMinutes : RowSpec {
        override val key = "short"
        override val kind = RowKind.SHORT
    }

    @Serializable @SerialName("top-rated")
    data object TopRatedUnseen : RowSpec {
        override val key = "top-rated"
        override val kind = RowKind.TOP_RATED
    }

    @Serializable @SerialName("forgotten")
    data object StartedAndForgotten : RowSpec {
        override val key = "forgotten"
        override val kind = RowKind.FORGOTTEN
        override val playsOnOk = true
        override val wide = true
    }

    @Serializable @SerialName("watch-again")
    data object WatchAgain : RowSpec {
        override val key = "watch-again"
        override val kind = RowKind.WATCH_AGAIN
    }

    @Serializable @SerialName("collections")
    data object Collections : RowSpec {
        override val key = "collections"
        override val kind = RowKind.COLLECTIONS
    }

    /** Series this profile started and has not finished. */
    @Serializable @SerialName("started-series")
    data object StartedSeries : RowSpec {
        override val key = "started-series"
        override val kind = RowKind.FIXED
    }

    /** Short series with one season. */
    @Serializable @SerialName("one-season")
    data object OneSeasonSeries : RowSpec {
        override val key = "one-season"
        override val kind = RowKind.SHORT
    }

    /** Finished series that can be watched to the end. */
    @Serializable @SerialName("ended-series")
    data object EndedSeries : RowSpec {
        override val key = "ended-series"
        override val kind = RowKind.FINISHED
    }

    /** A mood (N1). */
    @Serializable @SerialName("mood")
    data class InMood(val mood: Mood, val tags: List<String> = emptyList()) : RowSpec {
        override val key = "mood-${mood.name.lowercase()}"
        override val kind = RowKind.MOOD
    }

    /** A row for this time of day or week (N1). */
    @Serializable @SerialName("time")
    data class ForTime(val slot: TimeSlot) : RowSpec {
        override val key = "time-${slot.name.lowercase()}"
        override val kind = RowKind.TIME
    }

    /** "For the whole family", when several profiles use this TV. */
    @Serializable @SerialName("family")
    data object WholeFamily : RowSpec {
        override val key = "family"
        override val kind = RowKind.FAMILY
    }

    /** "Popular with you all": what other profiles on this TV liked or finished lately, unseen by this one. */
    @Serializable @SerialName("together")
    data class PopularTogether(val ids: List<String>) : RowSpec {
        override val key = "together"
        override val kind = RowKind.TOGETHER
    }

    /**
     * Top 10: this server's titles the world watches now ([trends], S6), or the most watched of the
     * last 7 days (N2) on the whole server ([server], admins) or on this TV. [trends] says whether
     * they are films, series or both.
     */
    @Serializable @SerialName("top-ten")
    data class TopTen(val ids: List<String>, val server: Boolean, val trends: Category? = null) : RowSpec {
        override val key = "top-ten"
        override val kind = RowKind.TOP_TEN
    }

    /** "Because you liked {title}", from a thumbs up (N4). */
    @Serializable @SerialName("liked")
    data class BecauseYouLiked(val itemId: String, val title: String) : RowSpec {
        override val key = "liked-$itemId"
        override val kind = RowKind.BECAUSE
    }

    /** Well rated, unseen, and in the library for a while. */
    @Serializable @SerialName("gems")
    data object HiddenGems : RowSpec {
        override val key = "gems"
        override val kind = RowKind.GEMS
    }

    /** Favourite series with episodes not seen for a long time. */
    @Serializable @SerialName("long-time")
    data object LongTimeNoSee : RowSpec {
        override val key = "long-time"
        override val kind = RowKind.NEW_EPISODES
    }

    /** Series this profile follows that got episodes after it last watched (N10). */
    @Serializable @SerialName("new-for-you")
    data object NewForYou : RowSpec {
        override val key = "new-for-you"
        override val kind = RowKind.FIXED
    }

    /** First episodes of seasons that came out in the last weeks. */
    @Serializable @SerialName("season-premieres")
    data object SeasonPremieres : RowSpec {
        override val key = "season-premieres"
        override val kind = RowKind.FIXED
        override val wide = true
    }

    /** What is on now on the TV channels; empty without Live TV. */
    @Serializable @SerialName("on-now")
    data object OnNow : RowSpec {
        override val key = "on-now"
        override val kind = RowKind.FIXED
        override val playsOnOk = true
        override val wide = true
    }

    /** Films released this week some years ago. */
    @Serializable @SerialName("anniversary")
    data object Anniversaries : RowSpec {
        override val key = "anniversary"
        override val kind = RowKind.DATE
    }

    /** Titles made in one country, [name] as the server spells it. */
    @Serializable @SerialName("country")
    data class FromCountry(val name: String) : RowSpec {
        override val key = "country-${name.lowercase()}"
        override val kind = RowKind.COUNTRY
    }

    /** Titles with award tags such as "oscar" or "palme d'or". */
    @Serializable @SerialName("awards")
    data class AwardWinners(val tags: List<String>) : RowSpec {
        override val key = "awards"
        override val kind = RowKind.AWARDS
    }

    /** Old films that are still well rated, or tagged as classics. */
    @Serializable @SerialName("classics")
    data class Classics(val tags: List<String>) : RowSpec {
        override val key = "classics"
        override val kind = RowKind.AWARDS
    }

    /** The next film of a film series this profile started ("part 2 is here, part 1 was watched"). */
    @Serializable @SerialName("continue-collection")
    data object ContinueTheSeries : RowSpec {
        override val key = "continue-collection"
        override val kind = RowKind.SERIES_NEXT
    }

    /** One collection in release order (N8). */
    @Serializable @SerialName("collection")
    data class CollectionInOrder(val collectionId: String, val name: String) : RowSpec {
        override val key = "collection-$collectionId"
        override val kind = RowKind.COLLECTIONS
    }

    /** One kind of title on My list (films, series, episodes, collections, videos). */
    @Serializable @SerialName("my-list")
    data class MyList(val group: ItemKind) : RowSpec {
        override val key = "list-${group.name.lowercase()}"
        override val kind = RowKind.FIXED
        override val wide get() = group == ItemKind.EPISODE
        override val playsOnOk get() = group == ItemKind.EPISODE
    }

    @Serializable @SerialName("seasonal")
    data class Seasonal(val season: Season) : RowSpec {
        override val key = "seasonal-${season.name.lowercase()}"
        override val kind = RowKind.SEASONAL
    }

    enum class Season(val month: Int, val words: List<String>) {
        HALLOWEEN(10, listOf("halloween")),
        CHRISTMAS(12, listOf("christmas", "xmas", "weihnacht", "holiday")),
    }

    companion object {
        val fixed: List<RowSpec> get() = fixed(PageScope.HOME)

        /** The rows at the top of a page, in this order. */
        fun fixed(scope: PageScope): List<RowSpec> = when (scope.category) {
            Category.ALL -> listOf(ContinueWatching, NextUp, NewForYou, RecentFilms, RecentSeries, SeasonPremieres, OnNow)
            Category.FILMS -> listOf(ContinueWatching, RecentFilms)
            Category.SERIES -> if (scope.genre == null) listOf(NextUp, NewForYou, RecentSeries, SeasonPremieres, StartedSeries) else listOf(RecentSeries, StartedSeries)
        }
    }
}

/** The row of a home section; null for the curated rows, which are planned. */
fun HomeSection.spec(): RowSpec? = when (this) {
    HomeSection.CONTINUE -> RowSpec.ContinueWatching
    HomeSection.NEXT_UP -> RowSpec.NextUp
    HomeSection.REQUESTS -> RowSpec.Requests
    HomeSection.NEW_EPISODES -> RowSpec.NewForYou
    HomeSection.RECENT_FILMS -> RowSpec.RecentFilms
    HomeSection.RECENT_SERIES -> RowSpec.RecentSeries
    HomeSection.SEASON_PREMIERES -> RowSpec.SeasonPremieres
    HomeSection.LIVE_TV -> RowSpec.OnNow
    HomeSection.CURATED -> null
}

/** A loaded row. */
@Serializable
data class HomeRow(val spec: RowSpec, val items: List<MediaItem>)

/**
 * What other profiles of the same server on this TV did lately, for "Popular with you all" and
 * the Top 10. Only titles, never who watched them.
 */
data class Household(
    /** Profiles of this server on this TV, this one included. */
    val profiles: Int = 1,
    /** Titles other profiles (without a PIN) liked, added to My list or finished in the last 60 days. */
    val shared: List<String> = emptyList(),
    /** The most watched titles of the last 7 days, most first. */
    val topTen: List<String> = emptyList(),
    /** [topTen] counts the whole server (admins read Jellyfin's activity log), else only this TV. */
    val topTenServer: Boolean = false,
)

/** What the mixed rows are planned from. All of it comes from the profile's own Jellyfin data. */
data class HomeSignals(
    /** Recently finished films and series, newest first, with their people. */
    val finished: List<MediaItem>,
    /** Genre names of the libraries. */
    val genres: List<String>,
    /** How often each genre (server spelling) appears in what this profile watched. */
    val watchedGenres: Map<String, Int>,
    /** Tag names of the libraries. */
    val tags: List<String> = emptyList(),
    /** Titles with a thumbs up, newest first. */
    val liked: List<MediaItem> = emptyList(),
    /** Collections with at least three titles. */
    val collections: List<MediaItem> = emptyList(),
    /** How many titles each production country has (server spelling). */
    val countries: Map<String, Int> = emptyMap(),
    val household: Household = Household(),
    /** The page's titles from the trends that are on this server, most wanted first (S6). */
    val trends: List<String> = emptyList(),
)

/**
 * Plans the mixed rows below the fixed ones. The order is shuffled once a day per profile: the
 * date and the profile are the seed, so the page stays the same all day and changes the next.
 * Genres this profile watches often come first; two rows of the same kind never follow each other.
 */
object HomePlanner {
    const val MIN_ITEMS = 6

    /** With fewer trending titles on the server, the Top 10 is the server's own (owner, 2026-12-25). */
    const val MIN_TRENDS = 5
    const val MAX_ITEMS = 24
    const val MAX_MIXED_APPEARANCES = 2
    private const val BECAUSE_ROWS = 5
    private const val LIKED_ROWS = 3
    private const val PERSON_ROWS = 8
    private const val COUNTRY_ROWS = 3
    private const val COLLECTION_ROWS = 3
    const val MIN_COUNTRY_TITLES = 8
    const val TOP_TEN = 10
    private val AWARD_WORDS = listOf("oscar", "academy award", "golden globe", "palme d'or", "golden bear", "goldener bär", "bafta", "emmy", "cannes")
    private val CLASSIC_WORDS = listOf("classic", "klassiker", "cult classic", "kultfilm")

    /** The day's seed of a page; other pages than home mix separately, so they do not start alike. */
    fun seed(date: java.time.LocalDate, profileId: String, scope: PageScope = PageScope.HOME): Long =
        (if (scope.isHome) "$date/$profileId" else "$date/$profileId/${scope.key}").fold(1_125_899_906_842_597L) { hash, c -> 31 * hash + c.code }

    fun plan(
        signals: HomeSignals,
        date: java.time.LocalDate,
        profileId: String,
        scope: PageScope = PageScope.HOME,
        time: java.time.LocalTime = java.time.LocalTime.NOON,
    ): List<RowSpec> {
        val random = java.util.Random(seed(date, profileId, scope))
        val films = scope.category != Category.SERIES
        val series = scope.category != Category.FILMS
        val all = scope.category == Category.ALL
        val genre = scope.genre?.let { name -> Genre.of(name) }
        val buckets = linkedMapOf<RowKind, ArrayDeque<RowSpec>>()
        fun add(kind: RowKind, rows: List<RowSpec>) {
            if (rows.isNotEmpty()) buckets.getOrPut(kind) { ArrayDeque() }.addAll(rows)
        }

        val finished = signals.finished.filter { item ->
            val kindFits = when (scope.category) {
                Category.ALL -> true
                Category.FILMS -> item.kind == io.github.blackrelaxoo.foyarr.core.data.library.ItemKind.MOVIE
                Category.SERIES -> item.kind == io.github.blackrelaxoo.foyarr.core.data.library.ItemKind.SERIES
            }
            kindFits && (scope.genre == null || item.genres.any { it.equals(scope.genre, ignoreCase = true) })
        }
        val liked = signals.liked.filter { item ->
            val kindFits = when (scope.category) {
                Category.ALL -> true
                Category.FILMS -> item.kind == io.github.blackrelaxoo.foyarr.core.data.library.ItemKind.MOVIE
                Category.SERIES -> item.kind == io.github.blackrelaxoo.foyarr.core.data.library.ItemKind.SERIES
            }
            kindFits && (scope.genre == null || item.genres.any { it.equals(scope.genre, ignoreCase = true) })
        }.take(LIKED_ROWS)
        val likedIds = liked.map { it.id }.toSet()
        add(
            RowKind.BECAUSE,
            (liked.map { RowSpec.BecauseYouLiked(it.id, it.name) } + finished.filter { it.id !in likedIds }.take(BECAUSE_ROWS).map { RowSpec.BecauseYouWatched(it.id, it.name) })
                .shuffled(random),
        )
        if (films) add(RowKind.PERSON, people(finished).shuffled(random))

        // Genres and combinations, those watched most first, the rest in the day's order.
        val weight = { names: List<String> -> names.sumOf { signals.watchedGenres[it] ?: 0 } }
        // A genre page has no rows of single genres (they would repeat the page), only combinations with its genre.
        val genresKnown = signals.genres.mapNotNull(Genre::of).toSet()
        val household = signals.household
        val moods = Mood.entries.mapNotNull { mood ->
            val tags = mood.tagsIn(signals.tags)
            val fits = mood.genres.any { it in genresKnown } || tags.isNotEmpty()
            // A genre page keeps only moods that can contain its genre.
            if (!fits || (genre != null && genre !in mood.genres && tags.isEmpty()) || (genre != null && genre in mood.without)) null else RowSpec.InMood(mood, tags)
        }
        add(RowKind.MOOD, moods.shuffled(random))
        // "To laugh" stands for comedies: no separate comedy row beside it.
        val laughs = moods.any { it.mood == Mood.TO_LAUGH }
        // "For the whole family" with several profiles replaces the family genre row of the same name.
        val wholeFamily = films && signals.household.profiles > 1 && Genre.FAMILY in genresKnown && (genre == null || genre == Genre.FAMILY || genre == Genre.ANIMATION)
        val singles = if (scope.genre != null) emptyList() else signals.genres
            .filterNot { (laughs && Genre.of(it) == Genre.COMEDY) || (wholeFamily && Genre.of(it) == Genre.FAMILY) }
            .map { RowSpec.OneGenre(it) to weight(listOf(it)) }
        val combos = GenreCombo.entries.filter { genre == null || it.first == genre || genre in it.second }.mapNotNull { combo ->
            val first = signals.genres.filter { Genre.of(it) == combo.first }
            val second = signals.genres.filter { Genre.of(it) in combo.second }
            if (first.isEmpty() || second.isEmpty()) null else RowSpec.Combo(combo, first) to weight(first + second) / 2
        }
        val genreRows = (singles + combos).shuffled(random).sortedByDescending { it.second }.map { it.first }
        add(RowKind.GENRE, genreRows)

        if (films) add(RowKind.DECADE, listOf(1970, 1980, 1990, 2000).map { RowSpec.Decade(it) }.shuffled(random))
        add(RowKind.SHORT, listOfNotNull(if (films) RowSpec.UnderHundredMinutes else null, if (series && !all) RowSpec.OneSeasonSeries else null))
        add(RowKind.TOP_RATED, listOf(RowSpec.TopRatedUnseen))
        if (all) add(RowKind.FORGOTTEN, listOf(RowSpec.StartedAndForgotten))
        if (films) add(RowKind.WATCH_AGAIN, listOf(RowSpec.WatchAgain))
        if (films) add(RowKind.COLLECTIONS, listOf(RowSpec.Collections))
        if (series && !all) add(RowKind.FINISHED, listOf(RowSpec.EndedSeries))
        if (all) add(RowKind.SEASONAL, RowSpec.Season.entries.filter { it.month == date.monthValue }.map { RowSpec.Seasonal(it) })

        // N1 rows from the library's data; each only when the data is there.
        add(RowKind.GEMS, listOf(RowSpec.HiddenGems))
        if (series) add(RowKind.NEW_EPISODES, listOf(RowSpec.LongTimeNoSee))
        if (films && genre == null) add(RowKind.DATE, listOf(RowSpec.Anniversaries))
        if (genre == null) {
            val countries = signals.countries.entries.sortedByDescending { it.value }
            // The most common country is the library's normal case, not worth a row.
            add(RowKind.COUNTRY, countries.drop(1).filter { it.value >= MIN_COUNTRY_TITLES }.map { RowSpec.FromCountry(it.key) }.shuffled(random).take(COUNTRY_ROWS))
        }
        val awardTags = signals.tags.filter { tag -> AWARD_WORDS.any { tag.lowercase().contains(it) } }
        val classicTags = signals.tags.filter { tag -> CLASSIC_WORDS.any { tag.lowercase() == it || tag.lowercase().startsWith("$it ") } }
        add(RowKind.AWARDS, listOfNotNull(awardTags.takeIf { it.isNotEmpty() }?.let { RowSpec.AwardWinners(it) }, if (films) RowSpec.Classics(classicTags) else null).shuffled(random))
        if (films) add(RowKind.SERIES_NEXT, listOf(RowSpec.ContinueTheSeries))
        if (films && genre == null) {
            add(RowKind.COLLECTIONS, signals.collections.shuffled(random).take(COLLECTION_ROWS).map { RowSpec.CollectionInOrder(it.id, it.name) })
        }
        if (all) {
            add(RowKind.SHORT, listOf(RowSpec.OneSeasonSeries))
            add(RowKind.FINISHED, listOf(RowSpec.EndedSeries))
        }
        if (wholeFamily) add(RowKind.FAMILY, listOf(RowSpec.WholeFamily))
        if (household.shared.size >= MIN_ITEMS) add(RowKind.TOGETHER, listOf(RowSpec.PopularTogether(household.shared)))

        val result = mutableListOf<RowSpec>()
        // A seasonal row leads in its month, then the rows for this time of day and the Top 10;
        // everything else is drawn by the day's dice.
        buckets.remove(RowKind.SEASONAL)?.let { result += it }
        TimeSlot.at(date, time).forEach { slot ->
            val fits = when (slot) {
                TimeSlot.EVENING -> films && genre == null && genresKnown.any { it == Genre.THRILLER || it == Genre.CRIME || it == Genre.MYSTERY }
                TimeSlot.WEEKEND -> films && genre == null
                TimeSlot.SUNDAY_AFTERNOON -> films && genre == null && Genre.FAMILY in genresKnown
            }
            if (fits && result.lastOrNull()?.kind != RowKind.TIME) result += RowSpec.ForTime(slot)
        }
        if (scope.genre == null && scope.libraryId == null) {
            if (signals.trends.size >= MIN_TRENDS) result += RowSpec.TopTen(signals.trends.take(TOP_TEN), server = false, trends = scope.category)
            // Also behind the trends: it stands in when too few of those are left once loaded.
            if (household.topTen.size >= MIN_ITEMS) result += RowSpec.TopTen(household.topTen.take(TOP_TEN), household.topTenServer)
        }
        var last: RowKind? = result.lastOrNull()?.kind
        while (buckets.isNotEmpty()) {
            val choices = buckets.keys.filter { it != last }
            if (choices.isEmpty()) break // only one kind left: the rest would stand together
            // Genres weigh more, so the watched ones appear early; bigger buckets come up more often.
            val weights = choices.map { kind -> buckets.getValue(kind).size.coerceAtMost(4) * if (kind == RowKind.GENRE) 3 else 1 }
            var roll = random.nextInt(weights.sum())
            var index = 0
            while (roll >= weights[index]) roll -= weights[index++]
            val kind = choices[index]
            val bucket = buckets.getValue(kind)
            result += bucket.removeFirst()
            if (bucket.isEmpty()) buckets.remove(kind)
            last = kind
        }
        return result
    }

    private fun people(finished: List<MediaItem>): List<RowSpec.Person> {
        val counts = mutableMapOf<String, Pair<RowSpec.Person, Int>>()
        finished.forEach { item ->
            val actors = item.people.filter { it.type == "Actor" }.take(3)
            val directors = item.people.filter { it.type == "Director" }
            (actors + directors).forEach { person ->
                val row = RowSpec.Person(person.id, person.name, director = person.type == "Director")
                counts[person.id] = row to ((counts[person.id]?.second ?: 0) + 1)
            }
        }
        return counts.values.sortedByDescending { it.second }.take(PERSON_ROWS).map { it.first }
    }

    /**
     * Applies the rules to a freshly loaded mixed row: titles already in two mixed rows today are
     * left out, at most [MAX_ITEMS] remain, and a row with fewer than [MIN_ITEMS] is dropped
     * (null). [appearances] counts per title and is updated for the rows that stay. A Top 10 keeps
     * its places, whatever stands elsewhere.
     */
    fun accept(spec: RowSpec, items: List<MediaItem>, appearances: MutableMap<String, Int>): HomeRow? {
        // A thumbs down keeps a title out of every mixed row (N4).
        val fresh = items.distinctBy { it.id }
            .filter { it.likes != false && (spec is RowSpec.TopTen || (appearances[it.id] ?: 0) < MAX_MIXED_APPEARANCES) }.take(MAX_ITEMS)
        if (fresh.size < if (spec is RowSpec.TopTen && spec.trends != null) MIN_TRENDS else MIN_ITEMS) return null
        fresh.forEach { appearances[it.id] = (appearances[it.id] ?: 0) + 1 }
        return HomeRow(spec, fresh)
    }
}
