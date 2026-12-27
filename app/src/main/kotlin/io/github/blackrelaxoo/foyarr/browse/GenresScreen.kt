package io.github.blackrelaxoo.foyarr.browse

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import io.github.blackrelaxoo.foyarr.core.designsystem.pageTop
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import androidx.activity.compose.BackHandler
import io.github.blackrelaxoo.foyarr.common.OnServerBack
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.LoadViewModel
import io.github.blackrelaxoo.foyarr.common.Loaded
import io.github.blackrelaxoo.foyarr.common.Tiles
import io.github.blackrelaxoo.foyarr.common.genreName
import io.github.blackrelaxoo.foyarr.core.data.home.Category
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable

@Composable
fun GenresRoute(container: AppContainer, app: AppViewModel, profile: Profile, destination: Destination.Genres) {
    val model: LoadViewModel<List<String>> = viewModel(
        key = "genres-${profile.id}-${destination.films}-${destination.libraryId}",
        factory = viewModelFactory { initializer { LoadViewModel(container.library(profile)?.let { library -> { library.genres(destination.films, destination.libraryId) } }) } },
    )
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.refresh() }
    OnServerBack(container.serverBack) { model.refresh() }
    GenresScreen(destination.films, state) { genre ->
        val category = if (destination.films) Category.FILMS else Category.SERIES
        app.open(Destination.Page(profile.id, PageScope(category, genre, destination.libraryId)))
    }
    BackHandler { app.back(profile.id) }
}

/** Every genre of the libraries as a large card; each leads to its own curated page. */
@Composable
fun GenresScreen(films: Boolean, state: Loaded<List<String>>, onGenre: (String) -> Unit) {
    val first = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    val grid = rememberLazyGridState()
    val genres = state.value.orEmpty()
    Loading(state.value == null && !state.failed)
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("genres"), memory) {
        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Fixed(COLUMNS),
            contentPadding = PaddingValues(start = Tiles.Margin, end = Tiles.Margin, top = 32.dp, bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(if (films) R.string.genres_films else R.string.genres_series),
                    style = FoyarrType.ScreenTitle.copy(fontSize = 30.sp, lineHeight = 34.sp),
                    color = FoyarrColors.Text,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            if (state.failed) {
                item(span = { GridItemSpan(maxLineSpan) }) { Text(stringResource(R.string.details_failed), style = FoyarrType.Body, color = FoyarrColors.TextSecondary) }
            }
            items(genres.size, key = { genres[it] }) { index ->
                val genre = genres[index]
                Box(
                    Modifier
                        .then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                        .then(if (index < COLUMNS) Modifier.pageTop(grid) else Modifier)
                        .focusFrame(8.dp)
                        .remoteClickable { onGenre(genre) }
                        .fillMaxWidth()
                        .height(84.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Brush.linearGradient(listOf(cardColor(genre), FoyarrColors.PinKey)))
                        .padding(16.dp)
                        .testTag("genre-$genre"),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    Text(genreName(genre), style = FoyarrType.RowTitle.copy(fontSize = 19.sp, lineHeight = 23.sp), color = FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    InitialFocus(first, memory = memory, ready = genres.isNotEmpty())
}

private const val COLUMNS = 4

/** A calm colour per genre, always the same for the same name, dark enough for white text. */
private fun cardColor(genre: String): Color {
    val hue = ((genre.lowercase().hashCode() % 360) + 360) % 360
    return Color.hsl(hue.toFloat(), 0.35f, 0.28f)
}
