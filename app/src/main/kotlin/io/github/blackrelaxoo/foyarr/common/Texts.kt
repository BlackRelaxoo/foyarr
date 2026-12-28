package io.github.blackrelaxoo.foyarr.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.home.Category
import io.github.blackrelaxoo.foyarr.core.data.home.Genre
import io.github.blackrelaxoo.foyarr.core.data.home.GenreCombo
import io.github.blackrelaxoo.foyarr.core.data.home.Mood
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.home.TimeSlot
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.TrackFacts
import io.github.blackrelaxoo.foyarr.requests.comingText
import io.github.blackrelaxoo.foyarr.requests.outsideStatus

private const val TICKS_PER_MINUTE = 600_000_000L

/** The title of a row of [scope]'s page: always a complete sentence from the resources, never glued together. */
@Composable
fun rowTitle(spec: RowSpec, scope: PageScope = PageScope.HOME): String = when (spec) {
    RowSpec.ContinueWatching -> stringResource(R.string.row_continue)
    RowSpec.NextUp -> stringResource(R.string.row_next_up)
    RowSpec.RecentFilms -> stringResource(if (scope.category == Category.FILMS) R.string.row_new_for_you else R.string.row_recent_films)
    RowSpec.RecentSeries -> stringResource(if (scope.category == Category.SERIES) R.string.row_new_episodes else R.string.row_recent_series)
    RowSpec.StartedSeries -> stringResource(R.string.row_started_series)
    RowSpec.OneSeasonSeries -> stringResource(R.string.row_one_season)
    RowSpec.EndedSeries -> stringResource(R.string.row_ended_series)
    is RowSpec.BecauseYouWatched -> stringResource(R.string.row_because, spec.title)
    is RowSpec.Person -> stringResource(if (spec.director) R.string.row_more_by else R.string.row_more_with, spec.name)
    is RowSpec.OneGenre -> Genre.of(spec.name)?.let { stringResource(genreRowTitle(it)) } ?: spec.name
    is RowSpec.Combo -> stringResource(comboTitle(spec.combo))
    is RowSpec.Decade -> stringResource(
        when (spec.start) {
            1970 -> R.string.row_decade_1970
            1980 -> R.string.row_decade_1980
            1990 -> R.string.row_decade_1990
            else -> R.string.row_decade_2000
        },
    )
    RowSpec.UnderHundredMinutes -> stringResource(R.string.row_short)
    RowSpec.TopRatedUnseen -> stringResource(R.string.row_top_rated)
    RowSpec.StartedAndForgotten -> stringResource(R.string.row_forgotten)
    RowSpec.WatchAgain -> stringResource(R.string.row_watch_again)
    RowSpec.Collections -> stringResource(R.string.row_collections)
    is RowSpec.MyList -> stringResource(
        when (spec.group) {
            ItemKind.MOVIE -> R.string.list_films
            ItemKind.SERIES -> R.string.list_series
            ItemKind.EPISODE -> R.string.list_episodes
            ItemKind.BOX_SET -> R.string.list_collections
            else -> R.string.list_videos
        },
    )
    is RowSpec.Seasonal -> stringResource(if (spec.season == RowSpec.Season.HALLOWEEN) R.string.row_halloween else R.string.row_christmas)
    is RowSpec.InMood -> stringResource(
        when (spec.mood) {
            Mood.FEEL_GOOD -> R.string.row_mood_feel_good
            Mood.NOT_FOR_THE_FAINT_HEARTED -> R.string.row_mood_faint_hearted
            Mood.TO_LAUGH -> R.string.row_mood_laugh
            Mood.TRUE_STORIES -> R.string.row_mood_true_stories
            Mood.SWITCH_OFF -> R.string.row_mood_switch_off
        },
    )
    is RowSpec.ForTime -> stringResource(
        when (spec.slot) {
            TimeSlot.EVENING -> R.string.row_time_evening
            TimeSlot.WEEKEND -> R.string.row_time_weekend
            TimeSlot.SUNDAY_AFTERNOON -> R.string.row_time_sunday
        },
    )
    RowSpec.WholeFamily -> stringResource(R.string.row_genre_family)
    is RowSpec.PopularTogether -> stringResource(R.string.row_together)
    is RowSpec.TopTen -> stringResource(
        when (spec.trends) {
            Category.ALL -> R.string.row_top_ten_trends
            Category.FILMS -> R.string.row_top_ten_trends_films
            Category.SERIES -> R.string.row_top_ten_trends_series
            null -> if (spec.server) R.string.row_top_ten_server else R.string.row_top_ten_tv
        },
    )
    is RowSpec.BecauseYouLiked -> stringResource(R.string.row_because_liked, spec.title)
    RowSpec.HiddenGems -> stringResource(R.string.row_gems)
    RowSpec.LongTimeNoSee -> stringResource(R.string.row_long_time)
    RowSpec.NewForYou -> stringResource(R.string.row_new_episodes_for_you)
    RowSpec.OnNow -> stringResource(R.string.live_on_now)
    RowSpec.SeasonPremieres -> stringResource(R.string.row_season_premieres)
    RowSpec.Anniversaries -> stringResource(R.string.row_anniversaries)
    is RowSpec.FromCountry -> stringResource(R.string.row_country, countryName(spec.name, androidx.compose.ui.platform.LocalConfiguration.current.locales[0]))
    is RowSpec.AwardWinners -> stringResource(R.string.row_awards)
    is RowSpec.Classics -> stringResource(R.string.row_classics)
    RowSpec.ContinueTheSeries -> stringResource(R.string.row_continue_series)
    is RowSpec.CollectionInOrder -> stringResource(R.string.row_collection_in_order, spec.name)
    RowSpec.Requests -> stringResource(R.string.row_requests)
    RowSpec.TrendingOutside -> stringResource(R.string.row_outside_trending)
    is RowSpec.ComingSoon -> stringResource(if (spec.films) R.string.row_outside_coming_films else R.string.row_outside_coming_series)
    is RowSpec.PopularOn -> stringResource(R.string.row_outside_popular, spec.name)
}

/** A production country as the server spells it ("South Korea"), in the TV's language ("Südkorea"). */
fun countryName(name: String, locale: java.util.Locale): String {
    val key = name.trim().lowercase()
    val code = COUNTRY_ALIASES[key] ?: java.util.Locale.getISOCountries().firstOrNull { java.util.Locale("", it).getDisplayCountry(java.util.Locale.ENGLISH).lowercase() == key }
    return code?.let { java.util.Locale("", it).getDisplayCountry(locale) }?.takeIf { it.isNotBlank() } ?: name
}

private val COUNTRY_ALIASES = mapOf(
    "united states of america" to "US", "usa" to "US", "united states" to "US", "uk" to "GB", "united kingdom" to "GB", "great britain" to "GB",
    "south korea" to "KR", "korea, republic of" to "KR", "republic of korea" to "KR", "russia" to "RU", "russian federation" to "RU",
    "czech republic" to "CZ", "czechia" to "CZ", "iran" to "IR", "taiwan" to "TW", "hong kong" to "HK", "vietnam" to "VN",
)

/** A genre's name as a fact ("Science fiction"); unknown genres as the server spells them. */
@Composable
fun genreName(name: String): String = Genre.of(name)?.let { stringResource(genreFact(it)) } ?: name

/** "1 hr 3 min left", "S2 E4, 18 min left". */
@Composable
fun timeLeft(item: MediaItem): String {
    val minutes = (item.remainingTicks / TICKS_PER_MINUTE).toInt().coerceAtLeast(1)
    val season = item.seasonNumber
    val episode = item.episodeNumber
    return if (item.kind == ItemKind.EPISODE && season != null && episode != null) {
        if (minutes >= 60) stringResource(R.string.episode_left_hm, season, episode, minutes / 60, minutes % 60) else stringResource(R.string.episode_left_m, season, episode, minutes)
    } else {
        if (minutes >= 60) stringResource(R.string.time_left_hm, minutes / 60, minutes % 60) else stringResource(R.string.time_left_m, minutes)
    }
}

/** "2 hr 8 min". */
@Composable
fun length(ticks: Long): String? {
    if (ticks <= 0) return null
    val minutes = (ticks / TICKS_PER_MINUTE).toInt().coerceAtLeast(1)
    return if (minutes >= 60) stringResource(R.string.length_hm, minutes / 60, minutes % 60) else stringResource(R.string.length_m, minutes)
}

/** "S2 E4". */
@Composable
fun episodeNumber(item: MediaItem): String? {
    val season = item.seasonNumber ?: return null
    val episode = item.episodeNumber ?: return null
    return stringResource(R.string.episode_number, season, episode)
}

/** Year, length or seasons, genre and quality: the facts line under a title. */
@Composable
fun facts(item: MediaItem, quality: String? = null): List<String> = listOfNotNull(
    if (item.kind == ItemKind.EPISODE) episodeNumber(item) else null,
    item.year?.let { year -> item.endYear?.takeIf { it != year && item.kind == ItemKind.SERIES }?.let { "$year–$it" } ?: year.toString() },
    when (item.kind) {
        ItemKind.SERIES -> item.childCount?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.seasons, it, it) }
        ItemKind.BOX_SET, ItemKind.PLAYLIST -> item.childCount?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.collection_titles, it, it) }
        else -> length(item.runTimeTicks)
    },
    item.genres.firstOrNull()?.let { genreName(it) },
    quality ?: quality(item),
    item.outside?.let { outsideStatus(it) ?: comingText(it) },
)

/** "4K" or "HD" from the picture size; details add HDR and Dolby Vision. */
@Composable
fun quality(item: MediaItem): String? = when {
    !item.playable -> null
    item.is4k -> stringResource(R.string.quality_4k)
    (item.height ?: 0) >= 700 -> stringResource(R.string.quality_hd)
    else -> null
}

private fun genreRowTitle(genre: Genre): Int = when (genre) {
    Genre.ACTION -> R.string.row_genre_action
    Genre.ADVENTURE -> R.string.row_genre_adventure
    Genre.ANIMATION -> R.string.row_genre_animation
    Genre.COMEDY -> R.string.row_genre_comedy
    Genre.CRIME -> R.string.row_genre_crime
    Genre.DOCUMENTARY -> R.string.row_genre_documentary
    Genre.DRAMA -> R.string.row_genre_drama
    Genre.FAMILY -> R.string.row_genre_family
    Genre.FANTASY -> R.string.row_genre_fantasy
    Genre.HISTORY -> R.string.row_genre_history
    Genre.HORROR -> R.string.row_genre_horror
    Genre.MUSIC -> R.string.row_genre_music
    Genre.MYSTERY -> R.string.row_genre_mystery
    Genre.ROMANCE -> R.string.row_genre_romance
    Genre.SCIENCE_FICTION -> R.string.row_genre_science_fiction
    Genre.THRILLER -> R.string.row_genre_thriller
    Genre.WAR -> R.string.row_genre_war
    Genre.WESTERN -> R.string.row_genre_western
    Genre.BIOGRAPHY -> R.string.row_genre_biography
}

private fun genreFact(genre: Genre): Int = when (genre) {
    Genre.ACTION -> R.string.genre_action
    Genre.ADVENTURE -> R.string.genre_adventure
    Genre.ANIMATION -> R.string.genre_animation
    Genre.COMEDY -> R.string.genre_comedy
    Genre.CRIME -> R.string.genre_crime
    Genre.DOCUMENTARY -> R.string.genre_documentary
    Genre.DRAMA -> R.string.genre_drama
    Genre.FAMILY -> R.string.genre_family
    Genre.FANTASY -> R.string.genre_fantasy
    Genre.HISTORY -> R.string.genre_history
    Genre.HORROR -> R.string.genre_horror
    Genre.MUSIC -> R.string.genre_music
    Genre.MYSTERY -> R.string.genre_mystery
    Genre.ROMANCE -> R.string.genre_romance
    Genre.SCIENCE_FICTION -> R.string.genre_science_fiction
    Genre.THRILLER -> R.string.genre_thriller
    Genre.WAR -> R.string.genre_war
    Genre.WESTERN -> R.string.genre_western
    Genre.BIOGRAPHY -> R.string.genre_biography
}

private fun comboTitle(combo: GenreCombo): Int = when (combo) {
    GenreCombo.ACTION_COMEDIES -> R.string.row_combo_action_comedies
    GenreCombo.DARK_THRILLERS -> R.string.row_combo_dark_thrillers
    GenreCombo.ROMANTIC_COMEDIES -> R.string.row_combo_romantic_comedies
    GenreCombo.SCIENCE_FICTION_ACTION -> R.string.row_combo_science_fiction_action
    GenreCombo.CRIME_DRAMAS -> R.string.row_combo_crime_dramas
    GenreCombo.FAMILY_ANIMATION -> R.string.row_combo_family_animation
    GenreCombo.HORROR_COMEDIES -> R.string.row_combo_horror_comedies
    GenreCombo.FANTASY_ADVENTURES -> R.string.row_combo_fantasy_adventures
    GenreCombo.HISTORICAL_DRAMAS -> R.string.row_combo_historical_dramas
}

/** "German" for "ger", "deu" or "de", in the language of the device; null without a language. */
fun languageName(code: String?): String? = TrackFacts(language = code).languageName(java.util.Locale.getDefault())
