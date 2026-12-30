package io.github.blackrelaxoo.foyarr.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil3.ImageLoader
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.EpisodeLine
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.LogoRoom
import io.github.blackrelaxoo.foyarr.common.TitleArt
import io.github.blackrelaxoo.foyarr.common.length
import io.github.blackrelaxoo.foyarr.common.timeLeft
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.player.CastMember

/** The seasons and episodes the panel shows; seasons load when they are looked at. */
data class SeasonPanelState(
    val seasons: List<MediaItem> = emptyList(),
    val episodes: Map<String, List<MediaItem>> = emptyMap(),
    /** The episode playing now. */
    val playing: String = "",
    val playingSeason: Int? = null,
)

/**
 * All episodes of the season beside the running picture (IDEAS W17): progress and watched marks,
 * another season above them. OK plays an episode, Back returns to the picture.
 */
@Composable
fun SeasonPanel(state: SeasonPanelState, images: Images, onSeason: (MediaItem) -> Unit, onPlay: (MediaItem) -> Unit, onClose: () -> Unit) = SidePanel(SEASON_WIDTH, onClose) {
    var chosen by remember { mutableStateOf<String?>(null) }
    val season = state.seasons.firstOrNull { it.id == chosen }
        ?: state.seasons.firstOrNull { it.seasonNumber == state.playingSeason } ?: state.seasons.firstOrNull()
    val episodes = season?.let { state.episodes[it.id] }.orEmpty()
    val first = remember { FocusRequester() }
    val tab = remember { FocusRequester() }
    LaunchedEffect(season?.id) { season?.let(onSeason) }
    Column(Modifier.fillMaxSize().testTag("season-panel")) {
        if (state.seasons.size > 1) {
            LazyRow(
                state = rememberLazyListState(initialFirstVisibleItemIndex = state.seasons.indexOf(season).coerceAtLeast(0)),
                contentPadding = PaddingValues(6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.focusRestorer(tab).focusGroup(),
            ) {
                itemsIndexed(state.seasons, key = { _, it -> it.id }) { _, item ->
                    FoyarrButton(
                        item.name, { chosen = item.id }, primary = item.id == season?.id,
                        modifier = Modifier.testTag("panel-season-${item.seasonNumber}").then(if (item.id == season?.id) Modifier.focusRequester(tab) else Modifier),
                    )
                }
            }
        } else {
            Text(season?.name ?: stringResource(R.string.menu_episodes), style = FoyarrType.RowTitle, color = FoyarrColors.Text, modifier = Modifier.padding(6.dp))
        }
        Spacer(Modifier.height(8.dp))
        val at = episodes.indexOfFirst { it.id == state.playing }.takeIf { it >= 0 } ?: episodes.indexOfFirst { !it.played }.coerceAtLeast(0)
        key(season?.id, episodes.isEmpty()) {
            LazyColumn(
                state = rememberLazyListState(initialFirstVisibleItemIndex = (at - 1).coerceAtLeast(0)),
                contentPadding = PaddingValues(6.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.weight(1f).focusRestorer(first).focusGroup(),
            ) {
                itemsIndexed(episodes, key = { _, it -> it.id }) { index, episode ->
                    val playing = episode.id == state.playing
                    EpisodeLine(
                        item = episode,
                        images = images,
                        title = listOfNotNull(episode.episodeNumber?.toString(), episode.name).joinToString(". "),
                        subtitle = when {
                            playing -> stringResource(R.string.panel_playing)
                            episode.missing -> stringResource(R.string.panel_missing)
                            episode.resumable -> timeLeft(episode)
                            else -> length(episode.runTimeTicks)
                        },
                        onClick = { if (playing) onClose() else if (!episode.missing) onPlay(episode) },
                        dimmed = episode.missing,
                        modifier = (if (index == at) Modifier.focusRequester(first) else Modifier).testTag("panel-episode-${episode.episodeNumber}"),
                    )
                }
            }
        }
    }
    // The first time the list is there it takes the focus; later the season tabs keep theirs.
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(episodes.isNotEmpty()) {
        // The lines come with the first layout, a frame or two later.
        repeat(FOCUS_TRIES) {
            if (focused || episodes.isEmpty()) return@LaunchedEffect
            withFrameNanos { }
            focused = runCatching { first.requestFocus() }.getOrDefault(false)
        }
    }
}

/** What the credits card shows. */
data class CreditsInfo(
    val cast: List<CastMember>,
    val music: List<String>,
    val directors: List<String>,
    val next: String? = null,
    /** What is ending, and the address of its logo. */
    val title: String? = null,
    val logo: String? = null,
) {
    val isEmpty: Boolean get() = cast.isEmpty() && music.isEmpty() && directors.isEmpty() && next == null
}

/** During the credits (IDEAS W20): who played, the music, and what comes next, at the left edge. */
@Composable
fun CreditsCard(info: CreditsInfo, raised: Boolean, loader: ImageLoader? = null) {
    Column(
        Modifier
            .padding(start = FoyarrDimens.SideMargin, bottom = if (raised) ABOVE_CONTROLS else 48.dp)
            .widthIn(max = 230.dp)
            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(FoyarrDimens.TileRadius * 2))
            .padding(14.dp)
            .testTag("credits-card"),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        info.title?.let { title ->
            TitleArt(title, info.logo, loader, LogoRoom.Card, tag = "credits-logo") {
                Text(title, style = FoyarrType.Body, color = FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("credits-title"))
            }
            Spacer(Modifier.height(5.dp))
        }
        if (info.cast.isNotEmpty()) Text(stringResource(R.string.credits_cast), style = FoyarrType.Small, color = FoyarrColors.TextMuted)
        info.cast.take(CAST_SHOWN).forEach { member ->
            Row {
                Text(member.name, style = FoyarrType.Small, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                member.role?.let {
                    Spacer(Modifier.width(6.dp))
                    Text(it, style = FoyarrType.Small, color = FoyarrColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
            }
        }
        @Composable
        fun line(text: Int, names: String) = Text(stringResource(text, names), style = FoyarrType.Small, color = FoyarrColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (info.directors.isNotEmpty()) line(R.string.credits_director, info.directors.take(2).joinToString(", "))
        if (info.music.isNotEmpty()) line(R.string.credits_music, info.music.take(2).joinToString(", "))
        info.next?.let { line(R.string.credits_next, it) }
    }
}

private val SEASON_WIDTH = 440.dp
private const val FOCUS_TRIES = 20
private const val CAST_SHOWN = 5

/** "You have already seen this episode" (IDEAS W18): asked once per series while the app runs. */
@Composable
fun WatchedAlready(name: String, next: MediaItem, onAgain: () -> Unit, onContinue: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val first = remember { FocusRequester() }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("watched-already")) {
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = FoyarrDimens.SideMargin)) {
            Text(stringResource(R.string.watched_already), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
            Spacer(Modifier.height(8.dp))
            Text(name, style = FoyarrType.Body, color = FoyarrColors.TextMuted)
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val season = next.seasonNumber
                val episode = next.episodeNumber
                val label = if (season != null && episode != null) stringResource(R.string.watched_continue, season, episode) else stringResource(R.string.watched_continue_name, next.name)
                FoyarrButton(label, onContinue, Modifier.focusRequester(first).testTag("watched-continue"))
                FoyarrButton(stringResource(R.string.watched_again), onAgain, Modifier.testTag("watched-again"), primary = false)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}
