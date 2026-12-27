package io.github.blackrelaxoo.foyarr.home

import io.github.blackrelaxoo.foyarr.core.designsystem.rememberReturningListState
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.pageTop
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.LoadViewModel
import io.github.blackrelaxoo.foyarr.common.TileRow
import io.github.blackrelaxoo.foyarr.common.Tiles
import io.github.blackrelaxoo.foyarr.common.WideTile
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The episodes of one day. */
data class ComingDay(val date: LocalDate, val episodes: List<MediaItem>)

/** By the day they air here, the next day first; without a date they do not show. */
fun comingDays(episodes: List<MediaItem>, zone: ZoneId = ZoneId.systemDefault()): List<ComingDay> = episodes
    .mapNotNull { episode -> episode.premiereMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() to episode } }
    .groupBy({ it.first }, { it.second })
    .toSortedMap()
    .map { (date, items) -> ComingDay(date, items) }

/** One for the Series page's button and the page itself. */
@Composable
fun comingSoonModel(container: AppContainer, profile: Profile): LoadViewModel<List<MediaItem>> = viewModel(
    key = "coming-soon-${profile.id}",
    factory = viewModelFactory { initializer { LoadViewModel(container.library(profile)?.let { library -> { library.upcoming() } }) } },
)

@Composable
fun ComingSoonRoute(container: AppContainer, app: AppViewModel, profile: Profile) {
    val model = comingSoonModel(container, profile)
    val state by model.state.collectAsStateWithLifecycle()
    val urls = remember(profile.id) { container.images() }
    LaunchedEffect(Unit) { model.refresh() }
    BackHandler { app.back(profile.id) }
    ComingSoonScreen(
        days = state.value?.let(::comingDays),
        today = LocalDate.now(),
        images = remember(urls) { Images(container.imageLoader) { ref, w, h -> urls?.url(ref, w, h) } },
        onOpen = { episode -> app.open(Destination.Details(profile.id, episode.seriesId ?: episode.id)) },
    )
}

/** "Coming soon" (IDEAS N11): episodes of the library's series that air soon, a row for each day. */
@Composable
fun ComingSoonScreen(days: List<ComingDay>?, today: LocalDate, images: Images, onOpen: (MediaItem) -> Unit) {
    val first = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    val list = rememberReturningListState(days != null, memory)
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background), memory) {
        LazyColumn(
            Modifier.fillMaxSize().testTag("coming-soon"),
            state = list,
            contentPadding = PaddingValues(top = 36.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                Column(Modifier.padding(start = Tiles.Margin), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.coming_soon), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
                    if (days != null && days.isEmpty()) Text(stringResource(R.string.coming_soon_empty), style = FoyarrType.Body, color = FoyarrColors.TextSecondary)
                }
            }
            itemsIndexed(days.orEmpty(), key = { _, day -> day.date.toEpochDay() }) { index, day ->
                TileRow(dayName(day.date, today), "coming-${day.date}", if (index == 0) Modifier.pageTop(list) else Modifier) {
                    items(day.episodes.withIndex().toList(), key = { it.value.id }) { (at, episode) ->
                        WideTile(
                            item = episode,
                            images = images,
                            title = episode.seriesName ?: episode.name,
                            subtitle = episodeLine(episode),
                            onClick = { onOpen(episode) },
                            modifier = if (index == 0 && at == 0) Modifier.focusRequester(first) else Modifier,
                            image = episode.wide ?: episode.backdrop,
                        )
                    }
                }
            }
        }
    }
    InitialFocus(first, memory = memory, ready = !days.isNullOrEmpty())
}

@Composable
private fun episodeLine(episode: MediaItem): String {
    val season = episode.seasonNumber
    val number = episode.episodeNumber
    return listOfNotNull(if (season != null && number != null) stringResource(R.string.episode_number, season, number) else null, episode.name).joinToString(" · ")
}

@Composable
private fun dayName(date: LocalDate, today: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    val text = DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, if (date.year == today.year) "EEEEdMMMM" else "EEEEdMMMMy"), locale).format(date)
    return when (date) {
        today -> stringResource(R.string.coming_today, text)
        today.plusDays(1) -> stringResource(R.string.coming_tomorrow, text)
        else -> text
    }
}
