package io.github.blackrelaxoo.foyarr.details

import androidx.compose.runtime.derivedStateOf
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberReturningGridState
import io.github.blackrelaxoo.foyarr.core.designsystem.pageTop
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import androidx.activity.compose.BackHandler
import io.github.blackrelaxoo.foyarr.common.OnServerBack
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.LoadViewModel
import io.github.blackrelaxoo.foyarr.common.Loaded
import io.github.blackrelaxoo.foyarr.common.PosterTile
import io.github.blackrelaxoo.foyarr.common.Tiles
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.PersonDetails
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun PersonRoute(container: AppContainer, app: AppViewModel, profile: Profile, destination: Destination.Person) {
    val model: LoadViewModel<PersonDetails> = viewModel(
        key = "person-${profile.id}-${destination.personId}",
        factory = viewModelFactory { initializer { LoadViewModel(container.library(profile)?.let { library -> { library.person(destination.personId) } }) } },
    )
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.refresh() }
    OnServerBack(container.serverBack) { model.refresh() }
    PersonScreen(destination.name, state, rememberImages(container, profile), today = LocalDate.now()) { app.openItem(profile.id, it) }
    BackHandler { app.back(profile.id) }
}

/** A person: portrait, age, birthplace, biography and every title of theirs in the library. */
@Composable
fun PersonScreen(name: String, state: Loaded<PersonDetails>, images: Images, today: LocalDate, onOpen: (MediaItem) -> Unit) {
    val details = state.value
    Loading(details == null && !state.failed)
    val first = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    val grid = rememberReturningGridState(details != null, memory)
    // The first row of titles belongs to the portrait and the biography above it.
    val columns by remember { derivedStateOf { grid.layoutInfo.maxSpan } }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("person"), memory) {
        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Adaptive(Tiles.Poster + Tiles.Gap),
            contentPadding = PaddingValues(start = Tiles.Margin, end = Tiles.Margin, top = 40.dp, bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(Tiles.Gap),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize().testTag("person-page"),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { PersonHeader(name, details, images, today, state.failed) }
            val titles = details?.filmography.orEmpty()
            items(titles.size, key = { titles[it].id }) { index ->
                val item = titles[index]
                val subtitle = listOfNotNull(item.year?.toString(), item.people.firstOrNull()?.role?.takeIf { it.isNotBlank() }).joinToString(" · ")
                PosterTile(
                    item,
                    images,
                    onClick = { onOpen(item) },
                    modifier = Modifier.then(if (index == 0) Modifier.focusRequester(first) else Modifier).then(if (index < columns) Modifier.pageTop(grid) else Modifier),
                    showTitle = true,
                    subtitle = subtitle.ifBlank { null },
                )
            }
        }
    }
    InitialFocus(first, memory = memory, ready = details?.filmography?.isNotEmpty() == true)
}

@Composable
private fun PersonHeader(name: String, details: PersonDetails?, images: Images, today: LocalDate, failed: Boolean) {
    val density = LocalDensity.current
    Row(Modifier.padding(bottom = 18.dp), verticalAlignment = Alignment.Top) {
        val portrait = details?.person?.poster
        Box(Modifier.size(120.dp).clip(CircleShape).background(FoyarrColors.PinKey), contentAlignment = Alignment.Center) {
            val url = portrait?.let { images.url(it, with(density) { 120.dp.roundToPx() }, with(density) { 120.dp.roundToPx() }) }
            if (url != null) AsyncImage(url, contentDescription = null, imageLoader = images.loader, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(28.dp))
        Column {
            Text(name, style = FoyarrType.ScreenTitle, color = FoyarrColors.Text, modifier = Modifier.testTag("person-name"))
            Spacer(Modifier.height(8.dp))
            val facts = personFacts(details, today)
            if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), style = FoyarrType.Body.copy(fontSize = 14.sp), color = FoyarrColors.TextSecondary, modifier = Modifier.testTag("person-facts"))
            details?.person?.overview?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, style = FoyarrType.Body, color = FoyarrColors.TextMuted, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(620.dp))
            }
            if (failed) Text(stringResource(R.string.details_failed), style = FoyarrType.Body, color = FoyarrColors.TextSecondary)
            if (details != null) {
                Spacer(Modifier.height(18.dp))
                Text(pluralStringResource(R.plurals.person_titles, details.filmography.size, details.filmography.size), style = FoyarrType.RowTitle, color = FoyarrColors.Text)
            }
        }
    }
}

@Composable
private fun personFacts(details: PersonDetails?, today: LocalDate): List<String> {
    details ?: return emptyList()
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
    return buildList {
        details.born?.let { born ->
            val age = details.age(today)
            add(
                when {
                    details.died != null -> stringResource(R.string.person_lived, born.format(format), details.died!!.format(format), age ?: 0)
                    age != null -> stringResource(R.string.person_born_age, born.format(format), age)
                    else -> stringResource(R.string.person_born, born.format(format))
                },
            )
        }
        details.birthPlace?.let { add(it) }
    }
}
