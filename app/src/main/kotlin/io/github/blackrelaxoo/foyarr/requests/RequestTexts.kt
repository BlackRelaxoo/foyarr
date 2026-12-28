package io.github.blackrelaxoo.foyarr.requests

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.seerr.Outside
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrDownload
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrNews
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrProblem
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrQuota
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrRelease
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrSeason
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrState
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The title of a tile; a request whose title Seerr could not load goes by its kind. */
@Composable
fun outsideName(item: MediaItem): String = item.name.ifEmpty { stringResource(if (item.kind == ItemKind.SERIES) R.string.series_one else R.string.film_one) }

/** What became of a request (S1): "Downloading · 64 % · about 12 min left". For a title from a list, only what is known: "Requested". */
@Composable
fun outsideStatus(outside: Outside): String? {
    val text = outside.state?.let { stateText(it, outside.download, outside.release, outside.seasons) } ?: statusText(outside.status)
    // Somebody may have asked for the same film in both qualities.
    return if (outside.is4k && text != null) stringResource(R.string.request_4k, text) else text
}

/** The small label on a poster; null for what can simply be asked for. */
@Composable
fun statusText(status: SeerrStatus): String? = when (status) {
    SeerrStatus.NONE -> null
    SeerrStatus.REQUESTED -> stringResource(R.string.request_state_requested)
    SeerrStatus.PARTLY_HERE -> stringResource(R.string.request_state_partly)
    SeerrStatus.HERE -> stringResource(R.string.request_state_here)
    SeerrStatus.BLOCKED -> stringResource(R.string.request_blocked)
}

@Composable
fun stateText(state: SeerrState, download: SeerrDownload?, release: SeerrRelease?, seasons: List<SeerrSeason>): String = when (state) {
    SeerrState.NONE -> stringResource(R.string.request_missing)
    SeerrState.WAITING -> stringResource(R.string.request_waiting)
    SeerrState.NOT_RELEASED -> releaseText(release)
    SeerrState.SEARCHING -> stringResource(R.string.request_searching_state)
    SeerrState.DOWNLOADING -> downloadText(download)
    SeerrState.PREPARING -> stringResource(R.string.request_preparing)
    SeerrState.PARTLY_HERE -> episodesHere(seasons)?.let { (here, total) -> stringResource(R.string.request_episodes, here, total) } ?: stringResource(R.string.request_state_partly)
    SeerrState.HERE -> stringResource(R.string.request_ready)
    SeerrState.DECLINED -> stringResource(R.string.request_declined_state)
    SeerrState.FAILED -> stringResource(R.string.request_failed_state)
    SeerrState.REMOVED -> stringResource(R.string.request_removed)
    SeerrState.BLOCKED -> stringResource(R.string.request_blocked)
}

/** Episodes that are here, and how many there are; null if a season does not say. A season that is here counts as complete. */
internal fun episodesHere(seasons: List<SeerrSeason>): Pair<Int, Int>? {
    if (seasons.isEmpty() || seasons.any { it.total <= 0 || (it.here == null && it.state != SeerrState.HERE && it.state != SeerrState.NONE) }) return null
    return seasons.sumOf { if (it.state == SeerrState.HERE) it.total else it.here ?: 0 } to seasons.sumOf { it.total }
}

@Composable
private fun downloadText(download: SeerrDownload?): String {
    if (download == null) return stringResource(R.string.request_downloading)
    val left = download.secondsLeft?.takeIf { it > 0 }
    return when (download.status) {
        SeerrDownload.Status.QUEUED -> stringResource(R.string.request_queued)
        SeerrDownload.Status.PAUSED -> stringResource(R.string.request_paused, download.percent)
        SeerrDownload.Status.PROBLEM -> stringResource(R.string.request_download_problem)
        SeerrDownload.Status.FINISHED -> stringResource(R.string.request_preparing)
        SeerrDownload.Status.DOWNLOADING ->
            if (left != null) stringResource(R.string.request_downloading_left, download.percent, duration(left)) else stringResource(R.string.request_downloading_percent, download.percent)
    }
}

/** "12 min", "2 hr 5 min". */
@Composable
private fun duration(seconds: Long): String {
    val minutes = ((seconds + 59) / 60).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
    return if (minutes >= 60) stringResource(R.string.length_hm, minutes / 60, minutes % 60) else stringResource(R.string.length_m, minutes)
}

/** "Out digitally on 12 March" (S2). */
@Composable
fun releaseText(release: SeerrRelease?): String {
    val day = release?.let { dayText(it.date) } ?: return stringResource(R.string.request_no_date)
    return stringResource(
        when (release.kind) {
            SeerrRelease.Kind.DIGITAL -> R.string.release_digital
            SeerrRelease.Kind.PHYSICAL -> R.string.release_physical
            SeerrRelease.Kind.CINEMA -> R.string.release_cinema
            SeerrRelease.Kind.TV -> R.string.release_tv
            SeerrRelease.Kind.OTHER -> R.string.release_other
        },
        day,
    )
}

/** A title from a list that is still to come: "In cinemas on 12 March". */
@Composable
fun comingText(outside: Outside): String? = outside.releaseDate
    ?.takeIf { date -> runCatching { LocalDate.parse(date.take(10)) }.getOrNull()?.isAfter(LocalDate.now()) == true }
    ?.let { releaseText(SeerrRelease(it, if (outside.kind == SeerrKind.FILM) SeerrRelease.Kind.CINEMA else SeerrRelease.Kind.TV)) }

@Composable
private fun dayText(date: String): String? = day(date, LocalConfiguration.current.locales[0], LocalDate.now())

/** "12 March", with the year if it is another one than [today]'s. */
internal fun day(date: String, locale: Locale, today: LocalDate): String? {
    val day = runCatching { LocalDate.parse(date.take(10)) }.getOrNull() ?: return null
    val pattern = DateFormat.getBestDateTimePattern(locale, if (day.year == today.year) "dMMMM" else "dMMMMyyyy")
    return runCatching { day.format(DateTimeFormatter.ofPattern(pattern, locale)) }.getOrNull()
}

/** Seasons in one state, for one part of the sentence. */
internal data class SeasonGroup(val seasons: List<SeerrSeason>) {
    val state get() = seasons.first().state
}

/** Seasons next to each other that say the same are named together; one with numbers of its own stays alone. */
internal fun seasonGroups(seasons: List<SeerrSeason>): List<SeasonGroup> {
    fun own(season: SeerrSeason) = season.state == SeerrState.DOWNLOADING || season.state == SeerrState.PARTLY_HERE || (season.here ?: 0) > 0 && season.state != SeerrState.HERE
    val groups = mutableListOf<MutableList<SeerrSeason>>()
    // Specials last: nobody counts them first.
    seasons.sortedBy { if (it.number == 0) Int.MAX_VALUE else it.number }.forEach { season ->
        val same = groups.firstOrNull { group -> group.first().let { it.number != 0 && season.number != 0 && it.state == season.state && it.release == season.release && !own(it) && !own(season) } }
        if (same != null) same += season else groups += mutableListOf(season)
    }
    return groups.map(::SeasonGroup)
}

/** "Seasons 1 and 2 here, season 3 downloading (5 of 10 episodes)" (S4). Null when there is nothing to say. */
@Composable
fun seasonsSentence(seasons: List<SeerrSeason>): String? {
    val groups = seasonGroups(seasons)
    if (groups.isEmpty()) return null
    val locale = LocalConfiguration.current.locales[0]
    val parts = groups.map { group ->
        val first = group.seasons.first()
        val count = group.seasons.size
        val named = if (first.number == 0) stringResource(R.string.seasons_specials) else pluralStringResource(R.plurals.seasons_named, count, numbers(group.seasons.map { it.number }))
        // "Specials" are several in every language.
        val several = if (first.number == 0) 2 else count
        val numbers = first.takeIf { count == 1 && it.state != SeerrState.HERE && it.total > 0 && (it.here ?: 0) > 0 }?.let { stringResource(R.string.request_episodes, it.here ?: 0, it.total) }
        val day = first.release?.takeIf { group.state == SeerrState.NOT_RELEASED }?.let { dayText(it.date) }
        when {
            day != null -> stringResource(R.string.seasons_part, named, stringResource(R.string.seasons_from, day))
            // "Season 3, 5 of 10 episodes": the numbers say it all.
            group.state == SeerrState.PARTLY_HERE && numbers != null -> stringResource(R.string.seasons_part_only_numbers, named, numbers)
            numbers != null -> stringResource(R.string.seasons_part_numbers, named, pluralStringResource(stateInSentence(group.state), several), numbers)
            else -> stringResource(R.string.seasons_part, named, pluralStringResource(stateInSentence(group.state), several))
        }
    }
    // One sentence: only its first word starts with a capital, except where the language wants them.
    return parts.mapIndexed { index, part -> if (index > 0 && locale.language == "en") part.replaceFirstChar { it.lowercase(locale) } else part }.joinToString(", ")
}

/** "1 and 2", "1 to 4", "1, 3 and 5". */
@Composable
fun numbers(numbers: List<Int>): String {
    val sorted = numbers.sorted()
    return when {
        sorted.size == 1 -> sorted.single().toString()
        sorted.size > 2 && sorted.last() - sorted.first() == sorted.size - 1 -> stringResource(R.string.seasons_list_range, sorted.first(), sorted.last())
        else -> stringResource(R.string.seasons_list_two, sorted.dropLast(1).joinToString(", "), sorted.last().toString())
    }
}

private fun stateInSentence(state: SeerrState): Int = when (state) {
    SeerrState.HERE -> R.plurals.seasons_here
    SeerrState.DOWNLOADING -> R.plurals.seasons_downloading
    SeerrState.PREPARING -> R.plurals.seasons_preparing
    SeerrState.WAITING -> R.plurals.seasons_waiting
    SeerrState.PARTLY_HERE -> R.plurals.seasons_partly
    SeerrState.NOT_RELEASED -> R.plurals.seasons_not_released
    SeerrState.SEARCHING -> R.plurals.seasons_searching
    SeerrState.FAILED -> R.plurals.seasons_failed
    SeerrState.DECLINED -> R.plurals.seasons_declined
    SeerrState.REMOVED -> R.plurals.seasons_removed
    SeerrState.BLOCKED -> R.plurals.seasons_blocked
    SeerrState.NONE -> R.plurals.seasons_missing
}

/** Why a request did not work, in words that say what to do. */
@Composable
fun problemText(problem: SeerrProblem, kind: SeerrKind, quota: SeerrQuota? = null): String = when (problem) {
    SeerrProblem.USER_UNKNOWN -> stringResource(R.string.request_no_user)
    SeerrProblem.NOT_ALLOWED -> stringResource(if (kind == SeerrKind.FILM) R.string.request_not_allowed_films else R.string.request_not_allowed_series)
    SeerrProblem.QUOTA -> quota?.let { stringResource(R.string.request_quota, quotaText(it, kind)) } ?: stringResource(R.string.request_quota_unknown)
    SeerrProblem.BLOCKED -> stringResource(R.string.request_blocked_text)
    SeerrProblem.ALREADY_HERE -> stringResource(R.string.request_already_here)
    SeerrProblem.ALREADY_ASKED -> stringResource(R.string.request_already)
    SeerrProblem.NOT_ANSWERING -> stringResource(R.string.request_no_answer)
    SeerrProblem.KEY_REJECTED -> stringResource(R.string.request_key)
    SeerrProblem.NOT_SET_UP -> stringResource(R.string.request_not_set_up)
    SeerrProblem.PROXY -> stringResource(R.string.request_proxy)
    SeerrProblem.BUSY -> stringResource(R.string.request_busy)
}

/** "3 of 3 films in 7 days"; for series Seerr counts seasons. */
@Composable
fun quotaText(quota: SeerrQuota, kind: SeerrKind): String {
    val days = quota.days
    return if (days != null) {
        pluralStringResource(if (kind == SeerrKind.FILM) R.plurals.request_quota_films else R.plurals.request_quota_seasons, quota.limit, quota.used, quota.limit, days)
    } else {
        pluralStringResource(if (kind == SeerrKind.FILM) R.plurals.request_quota_films_ever else R.plurals.request_quota_seasons_ever, quota.limit, quota.used, quota.limit)
    }
}

/** "“Dune” is here now" (S3), with the seasons it is about. */
@Composable
fun newsText(news: SeerrNews): String = when {
    news.declined -> stringResource(R.string.request_declined, news.name)
    !news.complete -> stringResource(R.string.request_arrived_first, news.name)
    news.seasons.any { it > 0 } -> news.seasons.filter { it > 0 }.let { pluralStringResource(R.plurals.request_arrived_seasons, it.size, news.name, numbers(it)) }
    else -> stringResource(R.string.request_arrived, news.name)
}
