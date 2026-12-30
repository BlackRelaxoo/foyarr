package io.github.blackrelaxoo.foyarr.details

import android.text.format.DateFormat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.BackdropScrims
import io.github.blackrelaxoo.foyarr.common.FilmColour
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.LocalKids
import io.github.blackrelaxoo.foyarr.common.LocalLook
import io.github.blackrelaxoo.foyarr.common.LogoRoom
import io.github.blackrelaxoo.foyarr.common.Look
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.common.PersonTile
import io.github.blackrelaxoo.foyarr.common.PosterTile
import io.github.blackrelaxoo.foyarr.common.TileRow
import io.github.blackrelaxoo.foyarr.common.Tiles
import io.github.blackrelaxoo.foyarr.common.TitleArt
import io.github.blackrelaxoo.foyarr.common.WideTile
import io.github.blackrelaxoo.foyarr.common.audioNames
import io.github.blackrelaxoo.foyarr.common.backdropStyle
import io.github.blackrelaxoo.foyarr.common.genreName
import io.github.blackrelaxoo.foyarr.common.languageName
import io.github.blackrelaxoo.foyarr.common.length
import io.github.blackrelaxoo.foyarr.common.logo
import io.github.blackrelaxoo.foyarr.common.playlistAction
import io.github.blackrelaxoo.foyarr.common.ratingActions
import io.github.blackrelaxoo.foyarr.common.subtitleNames
import io.github.blackrelaxoo.foyarr.common.timeLeft
import io.github.blackrelaxoo.foyarr.core.data.library.Credit
import io.github.blackrelaxoo.foyarr.core.data.library.ItemDetails
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.OnlineTrailer
import io.github.blackrelaxoo.foyarr.core.data.library.VideoRange
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrState
import io.github.blackrelaxoo.foyarr.core.designsystem.AlbertSans
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrMotion
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.pageTop
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberAnimationsEnabled
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable
import io.github.blackrelaxoo.foyarr.rail.railRow
import io.github.blackrelaxoo.foyarr.requests.OutsideState
import io.github.blackrelaxoo.foyarr.requests.SeasonMenu
import io.github.blackrelaxoo.foyarr.requests.outcomeText
import io.github.blackrelaxoo.foyarr.requests.seasonsSentence
import java.util.Date
import java.util.Locale

/** What the details page asks the app to do. */
class DetailsActions(
    val play: (fromStart: Boolean) -> Unit = {},
    val playSeries: (fromBeginning: Boolean) -> Unit = {},
    val playCollection: () -> Unit = {},
    val shuffle: () -> Unit = {},
    val playEpisode: (MediaItem, fromStart: Boolean) -> Unit = { _, _ -> },
    val playChapter: (Long) -> Unit = {},
    /** Trailers and extras play on their own. */
    val playExtra: (MediaItem) -> Unit = {},
    val open: (MediaItem) -> Unit = {},
    val person: (Credit) -> Unit = {},
    val setFavorite: (Boolean) -> Unit = {},
    val setLikes: (Boolean?) -> Unit = {},
    val setPlayed: (Boolean) -> Unit = {},
    val setEpisodePlayed: (MediaItem, Boolean) -> Unit = { _, _ -> },
    val selectSeason: (Int) -> Unit = {},
    val chooseVersion: (Int) -> Unit = {},
    val chooseAudio: (Int) -> Unit = {},
    val chooseSubtitle: (Int) -> Unit = {},
    val hideSpoilers: (Boolean) -> Unit = {},
    /** A trailer on the web opens in another app; [onFailed] when none can. */
    val openTrailer: (OnlineTrailer, onFailed: () -> Unit) -> Unit = { _, _ -> },
    /** Deletes the title from the server; [onFailed] when the server says no. */
    val delete: (onFailed: () -> Unit) -> Unit = {},
    /** Asks Seerr for seasons that are not here; null: all of them (S4). */
    val requestSeasons: (List<Int>?) -> Unit = {},
)

private const val TITLE_GROWTH = 1.16f
private const val TICKS_PER_MS = 10_000L
private const val VISIBLE_EPISODES = 4

/** Seasons in sight to the left of the chosen one when a series opens. */
private const val TABS_BEFORE = 3

/**
 * Details of designs 09 (film) and 10 (series). The background stays from the screen before; the
 * title block moves down and grows to 116 %. Below the buttons: time left, audio and subtitles,
 * then (scrolling down) episodes, chapters, cast and crew, extras and similar titles.
 */
@Composable
fun DetailsScreen(state: DetailsState, images: Images, hideSpoilers: Boolean, actions: DetailsActions, showMissing: Boolean = true, outside: OutsideState? = null, seerr: Boolean = outside != null) {
    val item = state.item
    val details = state.details
    val animate = rememberAnimationsEnabled()
    val enter = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(FoyarrMotion.SLIDE_MS, easing = FoyarrMotion.Standard)) }
    val primary = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    val scroll = rememberScrollState()
    var menu by remember { mutableStateOf<DetailsMenu?>(null) }
    var focusedEpisode by remember { mutableStateOf<MediaItem?>(null) }
    val series = item?.kind == ItemKind.SERIES
    val collection = item?.kind == ItemKind.BOX_SET || item?.kind == ItemKind.PLAYLIST
    Loading(state.details == null && !state.failed)

    BoxWithConstraints(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("details")) {
        val density = LocalDensity.current
        val width = with(density) { maxWidth.roundToPx() }
        // Episode preview (IDEAS N6): the focused episode's picture fills the background, unless
        // spoilers are hidden and it is not watched yet.
        val preview = focusedEpisode?.takeUnless { hideSpoilers && !it.played }
        val look = LocalLook.current
        val background = (preview?.wide ?: item?.backdrop)?.takeIf { look.shown }
        var loaded by remember { mutableStateOf<String?>(null) }
        Crossfade(background, animationSpec = tween(if (animate) FoyarrMotion.FADE_MS else 0), label = "backdrop") { ref ->
            if (ref != null) {
                val url = images.url(ref, look.width(width))
                AsyncImage(
                    model = url,
                    onState = { if (it is AsyncImagePainter.State.Success || it is AsyncImagePainter.State.Error) loaded = url },
                    imageLoader = images.loader,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopEnd,
                    modifier = Modifier.fillMaxSize().backdropStyle(look).then(if (ref == preview?.wide) Modifier.testTag("details-episode-picture") else Modifier),
                )
            }
        }
        BackdropScrims(look) {
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.85f), 0.5f to Color.Black.copy(alpha = 0.35f), 0.8f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 0.75f to Color.Black.copy(alpha = 0.8f), 1f to Color.Black)))
        }
        // Without background pictures a small one is enough for the colour, the same as on Home.
        val colourOf = (preview?.wide ?: item?.backdrop)?.let { images.url(it, if (look.shown) look.width(width) else Look.SOFT_WIDTH) }
        if (item != null) FilmColour(colourOf, images.loader, ready = !look.shown || loaded == colourOf)

        FocusFrameHost(Modifier.fillMaxSize(), memory) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).testTag("details-page")) {
                // Films sit low as in design 09; series leave room for the episodes (design 10).
                Spacer(Modifier.height((if (series) 96.dp else 250.dp) - TITLE_ROOM + 65.dp))
                if (item == null) {
                    if (state.failed) Text(stringResource(R.string.details_failed), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(start = Tiles.Margin).testTag("details-failed"))
                    return@Column
                }
                Column(
                    Modifier
                        .padding(start = Tiles.Margin)
                        .graphicsLayer {
                            // Moves down from where the home screen showed it.
                            translationY = (1f - enter.value) * with(density) { -70.dp.toPx() }
                        },
                ) {
                    Title(item, images, enter.value)
                    Spacer(Modifier.height(10.dp))
                    val episode = focusedEpisode
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.testTag("details-facts")) {
                        val facts = if (episode != null) episodeFacts(episode) else detailFacts(state)
                        facts.forEach { Text(it, style = FoyarrType.Body.copy(fontSize = 14.sp), color = FoyarrColors.TextSecondary, maxLines = 1) }
                    }
                    val shownOverview = when {
                        focusedEpisode != null -> focusedEpisode?.takeUnless { hideSpoilers && !it.played }?.overview
                        else -> item.overview
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        shownOverview.orEmpty(),
                        style = FoyarrType.Body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                        color = FoyarrColors.TextSecondary,
                        // An episode's description gets more room than the series' (N6).
                        maxLines = if (episode != null) 5 else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(if (episode != null) 560.dp else 470.dp).heightIn(min = 40.dp).testTag("details-overview"),
                    )
                    Spacer(Modifier.height(20.dp))
                    // The picture and the title block belong to these rows: they show the page's top,
                    // about the title itself again and no longer about an episode further down.
                    Column(Modifier.pageTop(scroll).onFocusChanged { if (it.hasFocus) focusedEpisode = null }) {
                        Buttons(state, primary, actions, onMenu = { menu = it })
                        if (!series && !collection && item.playable) {
                            Spacer(Modifier.height(12.dp))
                            InfoLine(state, onMenu = { menu = it })
                        }
                    }
                }

                if (series && details != null) {
                    // Its room is kept from the start: nothing jumps when Seerr answers.
                    Box(Modifier.height(if (seerr) 46.dp else 24.dp).padding(start = Tiles.Margin), contentAlignment = Alignment.CenterStart) {
                        val seasons = outside?.details?.seasons.orEmpty()
                        val sentence = if (seasons.any { it.number > 0 && it.state != SeerrState.HERE }) seasonsSentence(seasons) else null
                        if (sentence != null) {
                            Text(
                                sentence, style = FoyarrType.Body.copy(fontSize = 14.sp), color = FoyarrColors.TextSecondary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 800.dp).testTag("details-outside"),
                            )
                        }
                    }
                    Seasons(state, images, hideSpoilers, showMissing, primary, actions, onFocusEpisode = { focusedEpisode = it }, onMenu = { menu = it })
                }
                if (collection && details != null && details.members.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    TileRow(stringResource(if (item?.kind == ItemKind.PLAYLIST) R.string.details_playlist else R.string.details_collection), "details-members") {
                        items(details.members, key = { it.id }) { member -> PosterTile(member, images, onClick = { actions.open(member) }, showTitle = true) }
                    }
                }
                if (details != null) Sections(state, images, actions, onFocus = { focusedEpisode = null })
                Spacer(Modifier.height(60.dp))
            }
        }
    }

    menu?.let { current -> DetailsMenuView(current, state, outside, hideSpoilers, actions, onMenu = { menu = it }) { menu = null } }

    val seasonHere = !series || state.seasonId == null || state.seasonId in state.episodes
    InitialFocus(primary, state.details != null, memory = memory, complete = state.failed || (details != null && seasonHere))
}

/** The highest logo, or two written lines. */
private val TITLE_ROOM = 110.dp

@Composable
private fun Title(item: MediaItem, images: Images, enter: Float) {
    val density = LocalDensity.current
    val scale = 1f + (TITLE_GROWTH - 1f) * enter
    val grow = Modifier.graphicsLayer {
        scaleX = scale
        scaleY = scale
        transformOrigin = TransformOrigin(0f, 1f)
    }
    val title = if (item.kind == ItemKind.EPISODE) item.seriesName ?: item.name else item.name
    // Always the same room, so nothing below moves when the logo arrives.
    Box(Modifier.heightIn(min = TITLE_ROOM), contentAlignment = Alignment.BottomStart) {
        TitleArt(title, images.logo(item.logo, LogoRoom.Large, density), images.loader, LogoRoom.Large, grow, tag = "details-logo") {
            Text(
                title,
                style = FoyarrType.ScreenTitle.copy(fontFamily = AlbertSans, fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 50.sp, letterSpacing = (-0.5).sp),
                color = FoyarrColors.Text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = grow.widthIn(max = 600.dp).testTag("details-title"),
            )
        }
    }
    if (item.kind == ItemKind.EPISODE) {
        Spacer(Modifier.height(6.dp))
        val number = item.episodeNumber?.let { "${item.seasonNumber ?: 0}×$it · " }.orEmpty()
        Text(number + item.name, style = FoyarrType.RowTitle, color = FoyarrColors.Text, modifier = Modifier.testTag("details-episode"))
    }
}

/** Year, length or seasons, genres, picture and sound badges, ratings. */
@Composable
private fun detailFacts(state: DetailsState): List<String> {
    val item = state.item ?: return emptyList()
    val version = state.chosenVersion
    val list = mutableListOf<String>()
    item.year?.let { year -> list += item.endYear?.takeIf { it != year && item.kind == ItemKind.SERIES }?.let { "$year–$it" } ?: year.toString() }
    when (item.kind) {
        ItemKind.SERIES -> (state.details?.seasons?.count { (it.seasonNumber ?: 1) > 0 } ?: item.childCount)?.takeIf { it > 0 }?.let {
            list += pluralStringResource(R.plurals.seasons, it, it)
        }
        ItemKind.BOX_SET, ItemKind.PLAYLIST -> (state.details?.members?.size ?: item.childCount)?.takeIf { it > 0 }?.let {
            list += pluralStringResource(R.plurals.collection_titles, it, it)
        }
        else -> length(item.runTimeTicks)?.let { list += it }
    }
    item.genres.take(2).forEach { list += genreName(it) }
    if (version != null) {
        val range = when (version.range) {
            VideoRange.DOLBY_VISION -> stringResource(if (version.is4k) R.string.quality_4k_dolby_vision else R.string.quality_dolby_vision)
            VideoRange.SDR -> stringResource(if (version.is4k) R.string.quality_4k else R.string.quality_hd).takeIf { version.is4k || (version.height ?: 0) >= 700 }
            else -> stringResource(if (version.is4k) R.string.quality_4k_hdr else R.string.quality_hdr)
        }
        range?.let { list += it }
        if (version.atmos) list += stringResource(R.string.badge_atmos)
        else if (version.audio.any { it.codec?.startsWith("dts", ignoreCase = true) == true }) list += stringResource(R.string.badge_dts)
    }
    val locale = LocalConfiguration.current.locales[0]
    item.communityRating?.let { list += "★ " + String.format(locale, "%.1f", it) }
    item.criticRating?.let { list += stringResource(R.string.details_critics, it.toInt()) }
    item.officialRating?.let { list += it }
    return list
}

@Composable
private fun Buttons(state: DetailsState, primary: FocusRequester, actions: DetailsActions, onMenu: (DetailsMenu) -> Unit) {
    val item = state.item ?: return
    val details = state.details
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.railRow().testTag("details-buttons")) {
        val first = Modifier.focusRequester(primary)
        when (item.kind) {
            ItemKind.SERIES -> {
                val next = details?.nextUp
                val started = next != null && (next.resumable || (next.seasonNumber ?: 1) > 1 || (next.episodeNumber ?: 1) > 1)
                val label = when {
                    next?.seasonNumber != null && next.episodeNumber != null ->
                        stringResource(if (started) R.string.details_resume_episode else R.string.details_play_episode, next.seasonNumber!!, next.episodeNumber!!)
                    else -> stringResource(R.string.action_play)
                }
                FoyarrButton(label, { actions.playSeries(false) }, first.testTag("details-play"), enabled = details != null)
            }
            ItemKind.BOX_SET, ItemKind.PLAYLIST -> FoyarrButton(stringResource(R.string.action_play), actions.playCollection, first.testTag("details-play"), enabled = details?.members?.isNotEmpty() == true)
            else -> {
                FoyarrButton(stringResource(if (item.resumable) R.string.action_resume else R.string.action_play), { actions.play(false) }, first.testTag("details-play"), enabled = item.playable)
                if (item.resumable) FoyarrButton(stringResource(R.string.action_start_over), { actions.play(true) }, Modifier.testTag("details-start-over"), primary = false)
            }
        }
        val hasTrailers = details != null && (details.trailers.isNotEmpty() || (details.onlineTrailers.isNotEmpty() && !LocalKids.current))
        if (hasTrailers && item.kind != ItemKind.SERIES) TrailerButton(details!!, actions, onMenu)
        FoyarrButton(
            stringResource(if (item.favorite) R.string.details_on_list else R.string.details_my_list),
            { actions.setFavorite(!item.favorite) },
            Modifier.testTag("details-list"),
            primary = false,
        )
        if (hasTrailers && item.kind == ItemKind.SERIES) TrailerButton(details!!, actions, onMenu)
        if ((details?.versions?.size ?: 0) > 1) {
            FoyarrButton(stringResource(R.string.details_version, state.chosenVersion?.name.orEmpty()), { onMenu(DetailsMenu.VERSIONS) }, Modifier.testTag("details-version"), primary = false)
        }
        FoyarrButton(stringResource(R.string.details_more), { onMenu(DetailsMenu.MORE) }, Modifier.testTag("details-more"), primary = false)
    }
}

/** The focused episode's line: "S2 · E4 · Name", its length and when it first aired. */
@Composable
private fun episodeFacts(episode: MediaItem): List<String> = buildList {
    val number = listOfNotNull(
        episode.seasonNumber?.let { stringResource(R.string.details_season_short, it) },
        episode.episodeNumber?.let { stringResource(R.string.details_episode_short, it) },
    ).joinToString(" · ")
    if (number.isNotEmpty()) add(number)
    add(episode.name)
    length(episode.runTimeTicks)?.let { add(it) }
    episode.premiereMs?.let { add(java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, LocalConfiguration.current.locales[0]).format(Date(it))) }
}

@Composable
private fun TrailerButton(details: ItemDetails, actions: DetailsActions, onMenu: (DetailsMenu) -> Unit) {
    // Trailers on the server play here; trailers on the web (PARITY "Online trailers") open in another app.
    val local = details.trailers
    // Those are other apps, without the age limit: never for kids (C4).
    val online = if (LocalKids.current) emptyList() else details.onlineTrailers
    FoyarrButton(
        stringResource(R.string.details_trailer),
        {
            when {
                local.size + online.size > 1 -> onMenu(DetailsMenu.TRAILERS)
                local.size == 1 -> actions.playExtra(local.first())
                else -> actions.openTrailer(online.first()) { onMenu(DetailsMenu.Notice(R.string.trailer_no_app)) }
            }
        },
        Modifier.testTag("details-trailer"),
        primary = false,
    )
}

/** "41 min left, ends at 22:41", then the audio and subtitle choice. */
@Composable
private fun InfoLine(state: DetailsState, onMenu: (DetailsMenu) -> Unit) {
    val item = state.item ?: return
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.railRow().testTag("details-info")) {
        val remaining = if (item.resumable) item.remainingTicks else item.runTimeTicks
        if (remaining > 0) {
            val end = DateFormat.getTimeFormat(context).format(Date(System.currentTimeMillis() + remaining / TICKS_PER_MS))
            val left = if (item.resumable) timeLeft(item) else length(item.runTimeTicks).orEmpty()
            Text("$left · " + stringResource(R.string.details_ends_at, end), style = FoyarrType.Body, color = FoyarrColors.TextMuted, modifier = Modifier.testTag("details-end"))
        }
        val version = state.chosenVersion
        if (version != null && version.audio.isNotEmpty()) {
            SmallChoice(stringResource(R.string.details_audio, state.audioTrack?.let { languageName(it.language) ?: it.title }.orEmpty()), "details-audio") { onMenu(DetailsMenu.AUDIO) }
        }
        if (version != null) {
            val subtitle = state.subtitleTrack?.let { languageName(it.language) ?: it.title } ?: stringResource(R.string.details_subtitles_off)
            SmallChoice(stringResource(R.string.details_subtitles, subtitle), "details-subtitles") { onMenu(DetailsMenu.SUBTITLES) }
        }
    }
}

@Composable
private fun SmallChoice(text: String, tag: String, onClick: () -> Unit) {
    Text(
        text,
        style = FoyarrType.Body,
        color = FoyarrColors.TextMuted,
        modifier = Modifier.focusFrame().remoteClickable(onClick = onClick).padding(horizontal = 2.dp).testTag(tag),
    )
}

@Composable
private fun Seasons(
    state: DetailsState,
    images: Images,
    hideSpoilers: Boolean,
    showMissing: Boolean,
    primary: FocusRequester,
    actions: DetailsActions,
    onFocusEpisode: (MediaItem?) -> Unit,
    onMenu: (DetailsMenu) -> Unit,
) {
    val details = state.details ?: return
    if (details.seasons.isEmpty()) return
    // Entering the tabs lands on the chosen season; entering the episodes on the one to continue.
    val chosenTab = remember { FocusRequester() }
    val nextEpisode = remember { FocusRequester() }
    // Compose picks the row above or below by the distance between middles, and a row as wide as the
    // screen loses against the buttons: between tabs and episodes the way is written down.
    val tabRow = remember { FocusRequester() }
    val episodeRow = remember { FocusRequester() }
    val seasonId = state.seasonId
    // Missing and not yet released episodes only when the profile wants them (PARITY).
    val episodes = seasonId?.let { state.episodes[it] }?.filter { showMissing || !it.missing }
    // A series can have more seasons than fit on the screen: the tabs scroll, the chosen one is in sight.
    LazyRow(
        state = rememberLazyListState(initialFirstVisibleItemIndex = (state.season - TABS_BEFORE).coerceAtLeast(0)),
        contentPadding = PaddingValues(horizontal = Tiles.Margin - 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().focusRequester(tabRow).railRow().focusRestorer(chosenTab).testTag("details-seasons"),
    ) {
        itemsIndexed(details.seasons) { index, season ->
            val selected = index == state.season
            val name = season.seasonNumber?.let { if (it == 0) stringResource(R.string.details_specials) else stringResource(R.string.details_season, it) } ?: season.name
            Text(
                name,
                style = FoyarrType.RowTitle.copy(fontSize = 16.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                color = if (selected) FoyarrColors.Text else FoyarrColors.TextMuted,
                maxLines = 1,
                modifier = Modifier
                    .then(if (selected) Modifier.focusRequester(chosenTab) else Modifier)
                    .focusProperties {
                        // From any season back to "Resume", and down to its episodes: not to what is
                        // further down while those are still on their way.
                        up = primary
                        when {
                            !episodes.isNullOrEmpty() -> down = episodeRow
                            seasonId in state.coming -> down = FocusRequester.Cancel
                        }
                    }
                    .focusFrame()
                    .onFocusChanged { if (it.isFocused && index != state.season) actions.selectSeason(index) }
                    .remoteClickable { actions.selectSeason(index) }
                    .semantics { this.selected = selected }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                    .testTag("season-$index"),
            )
        }
    }
    Spacer(Modifier.height(14.dp))
    // The episode to continue with is the first one shown, so the focus lands on it.
    val start = episodes?.indexOfFirst { it.id == details.nextUp?.id }?.coerceAtLeast(0) ?: 0
    key(seasonId, episodes == null) {
        // The row starts at the first episode, as in design 10, unless the one to continue would be off screen.
        val list = rememberLazyListState(initialFirstVisibleItemIndex = (start - VISIBLE_EPISODES + 1).coerceAtLeast(0))
        LazyRow(
            state = list,
            contentPadding = PaddingValues(horizontal = Tiles.Margin, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(Tiles.Gap),
            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp).focusRequester(episodeRow).railRow().focusRestorer(nextEpisode).testTag("details-episodes"),
        ) {
            itemsIndexed(episodes.orEmpty(), key = { _, it -> it.id }) { index, episode ->
                val title = episode.episodeNumber?.let { stringResource(R.string.details_episode_title, it, episode.name) } ?: episode.name
                val subtitle = when {
                    episode.missing && (episode.premiereMs ?: 0) > System.currentTimeMillis() -> stringResource(R.string.details_not_released)
                    episode.missing -> stringResource(R.string.details_missing)
                    episode.played -> stringResource(R.string.details_watched)
                    episode.resumable -> timeLeft(episode.copy(seasonNumber = null))
                    else -> length(episode.runTimeTicks)
                }
                WideTile(
                    episode,
                    images,
                    title = title,
                    subtitle = subtitle,
                    dimmed = episode.missing,
                    onClick = { if (!episode.missing) actions.playEpisode(episode, false) },
                    onLongClick = { onMenu(DetailsMenu.Episode(episode)) },
                    modifier = Modifier
                        .then(if (index == start) Modifier.focusRequester(nextEpisode) else Modifier)
                        .focusProperties { up = tabRow }
                        .onFocusChanged { if (it.hasFocus) onFocusEpisode(episode) },
                )
            }
        }
    }
}

@Composable
private fun Sections(state: DetailsState, images: Images, actions: DetailsActions, onFocus: () -> Unit) {
    val details = state.details ?: return
    val focusOut = Modifier.onFocusChanged { if (it.hasFocus) onFocus() }
    if (details.chapters.size > 1) {
        Spacer(Modifier.height(20.dp))
        TileRow(stringResource(R.string.details_chapters), "details-chapters", focusOut) {
            itemsIndexed(details.chapters) { index, chapter ->
                val chapterItem = MediaItem(id = "${details.item.id}-chapter-$index", name = chapter.name.ifBlank { (index + 1).toString() }, kind = ItemKind.OTHER)
                WideTile(
                    chapterItem,
                    images,
                    title = chapterItem.name,
                    subtitle = clock(chapter.startTicks / TICKS_PER_MS),
                    image = chapter.image,
                    onClick = { actions.playChapter(chapter.startTicks / TICKS_PER_MS) },
                )
            }
        }
    }
    val people = details.item.people
    if (people.isNotEmpty()) {
        Spacer(Modifier.height(20.dp))
        TileRow(stringResource(R.string.details_cast), "details-cast", focusOut) {
            items(people, key = { it.id + it.type + it.role }) { credit ->
                PersonTile(credit.name, credit.role?.takeIf { it.isNotBlank() } ?: roleName(credit.type), credit.image, images, onClick = { actions.person(credit) })
            }
        }
    }
    val extras = details.trailers + details.extras
    if (extras.isNotEmpty()) {
        Spacer(Modifier.height(20.dp))
        TileRow(stringResource(R.string.details_extras), "details-extras", focusOut) {
            items(extras, key = { it.id }) { extra ->
                WideTile(extra, images, title = extra.name, subtitle = extraName(extra.extraType) ?: length(extra.runTimeTicks), image = extra.wide ?: extra.poster, onClick = { actions.playExtra(extra) })
            }
        }
    }
    if (details.similar.isNotEmpty()) {
        Spacer(Modifier.height(20.dp))
        TileRow(stringResource(R.string.details_similar), "details-similar", focusOut) {
            items(details.similar, key = { it.id }) { similar -> PosterTile(similar, images, onClick = { actions.open(similar) }, showTitle = true) }
        }
    }
}

@Composable
private fun roleName(type: String): String? = when (type) {
    "Director" -> stringResource(R.string.role_director)
    "Writer" -> stringResource(R.string.role_writer)
    "Producer" -> stringResource(R.string.role_producer)
    "Composer" -> stringResource(R.string.role_composer)
    "GuestStar" -> stringResource(R.string.role_guest_star)
    else -> null
}

@Composable
private fun extraName(type: String?): String? = when (type) {
    "Trailer" -> stringResource(R.string.details_trailer)
    "BehindTheScenes" -> stringResource(R.string.extra_behind_the_scenes)
    "DeletedScene" -> stringResource(R.string.extra_deleted_scene)
    "Interview" -> stringResource(R.string.extra_interview)
    "Featurette" -> stringResource(R.string.extra_featurette)
    "Scene", "Clip", "Sample", "Short" -> stringResource(R.string.extra_clip)
    else -> null
}

fun clock(ms: Long): String {
    val total = ms / 1000
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds) else String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
}

/** The menus of the details page. */
sealed interface DetailsMenu {
    data object MORE : DetailsMenu
    data object VERSIONS : DetailsMenu
    data object AUDIO : DetailsMenu
    data object SUBTITLES : DetailsMenu
    data object TRAILERS : DetailsMenu
    data object DELETE : DetailsMenu
    data object SEASONS : DetailsMenu
    data class Notice(val text: Int) : DetailsMenu
    data class Episode(val episode: MediaItem) : DetailsMenu
}

@Composable
private fun DetailsMenuView(menu: DetailsMenu, state: DetailsState, outside: OutsideState?, hideSpoilers: Boolean, actions: DetailsActions, onMenu: (DetailsMenu) -> Unit, onDismiss: () -> Unit) {
    val item = state.item ?: return onDismiss()
    val version = state.chosenVersion
    val kids = LocalKids.current
    when (menu) {
        DetailsMenu.MORE -> ItemMenu(
            title = item.name,
            actions = buildList {
                when (item.kind) {
                    ItemKind.SERIES -> {
                        add(MenuAction(stringResource(R.string.details_play_all), "more-play-all") { actions.playSeries(true) })
                        add(MenuAction(stringResource(R.string.details_shuffle), "more-shuffle") { actions.shuffle() })
                        add(MenuAction(stringResource(R.string.setting_hide_spoilers), "more-spoilers", ticked = hideSpoilers) { actions.hideSpoilers(!hideSpoilers) })
                        if (outside?.details?.requestable == true && !outside.sending) {
                            // One season missing, or only the whole series can be asked for: nothing to choose.
                            val chooses = outside.refusal != null || outside.choice.size > 1
                            add(
                                MenuAction(stringResource(R.string.request_seasons), "more-seasons", keepOpen = chooses) {
                                    if (chooses) onMenu(DetailsMenu.SEASONS) else actions.requestSeasons(outside.choice.singleOrNull()?.let { listOf(it.number) })
                                },
                            )
                        }
                    }
                    ItemKind.BOX_SET, ItemKind.PLAYLIST -> add(MenuAction(stringResource(R.string.details_shuffle), "more-shuffle") { actions.shuffle() })
                    else -> Unit
                }
                if (item.kind != ItemKind.BOX_SET && item.kind != ItemKind.PLAYLIST) {
                    add(MenuAction(stringResource(if (item.played) R.string.action_mark_unwatched else R.string.action_mark_watched), "more-watched") { actions.setPlayed(!item.played) })
                }
                addAll(ratingActions(item) { _, likes -> actions.setLikes(likes) })
                playlistAction(item)?.let(::add)
                if (item.kind == ItemKind.EPISODE && item.seriesId != null) {
                    add(MenuAction(stringResource(R.string.details_go_to_series), "more-series") { actions.open(MediaItem(item.seriesId!!, item.seriesName.orEmpty(), ItemKind.SERIES, backdrop = item.backdrop, logo = item.logo)) })
                }
                // Only for profiles the server lets delete (PARITY "Delete items"), and always asked first.
                if (item.canDelete && !kids) add(MenuAction(stringResource(R.string.action_delete), "more-delete", keepOpen = true) { onMenu(DetailsMenu.DELETE) })
            },
            onDismiss = onDismiss,
        )
        DetailsMenu.SEASONS -> {
            val refusal = outside?.refusal
            when {
                outside == null -> onDismiss()
                refusal != null -> ItemMenu(title = outcomeText(refusal), actions = listOf(MenuAction(stringResource(R.string.request_ok), "notice-ok") {}), wide = true, onDismiss = onDismiss)
                else -> SeasonMenu(outside, onRequest = actions.requestSeasons, onDismiss = onDismiss)
            }
        }
        DetailsMenu.VERSIONS -> ItemMenu(
            title = stringResource(R.string.details_choose_version),
            actions = state.details?.versions.orEmpty().mapIndexed { index, v ->
                MenuAction(v.name, "version-$index", selected = index == state.version) { actions.chooseVersion(index) }
            },
            onDismiss = onDismiss,
        )
        DetailsMenu.AUDIO -> ItemMenu(
            title = stringResource(R.string.details_choose_audio),
            actions = version?.audio.orEmpty().zip(audioNames(version?.audio.orEmpty().map { it.facts })).map { (track, name) ->
                MenuAction(name, "audio-${track.index}", selected = track.index == state.audioTrack?.index) { actions.chooseAudio(track.index) }
            },
            wide = true,
            onDismiss = onDismiss,
        )
        DetailsMenu.SUBTITLES -> ItemMenu(
            title = stringResource(R.string.details_choose_subtitles),
            actions = listOf(MenuAction(stringResource(R.string.details_subtitles_off), "subtitle-off", selected = state.subtitleTrack == null) { actions.chooseSubtitle(SUBTITLES_OFF) }) +
                version?.subtitles.orEmpty().zip(subtitleNames(version?.subtitles.orEmpty().map { it.facts })).map { (track, name) ->
                    MenuAction(name, "subtitle-${track.index}", selected = track.index == state.subtitleTrack?.index) { actions.chooseSubtitle(track.index) }
                },
            wide = true,
            onDismiss = onDismiss,
        )
        DetailsMenu.TRAILERS -> ItemMenu(
            title = stringResource(R.string.details_trailer),
            actions = state.details?.trailers.orEmpty().mapIndexed { index, trailer -> MenuAction(trailer.name, "trailer-$index") { actions.playExtra(trailer) } } +
                state.details?.onlineTrailers.orEmpty().filter { !kids }.mapIndexed { index, trailer ->
                    MenuAction(stringResource(R.string.details_trailer_online, trailer.name), "trailer-online-$index", keepOpen = true) {
                        onDismiss()
                        actions.openTrailer(trailer) { onMenu(DetailsMenu.Notice(R.string.trailer_no_app)) }
                    }
                },
            onDismiss = onDismiss,
        )
        DetailsMenu.DELETE -> ItemMenu(
            title = stringResource(R.string.delete_confirm, item.name),
            actions = listOf(
                MenuAction(stringResource(R.string.delete_no), "delete-no") {},
                MenuAction(stringResource(R.string.delete_yes), "delete-yes", keepOpen = true) {
                    onDismiss()
                    actions.delete { onMenu(DetailsMenu.Notice(R.string.delete_failed)) }
                },
            ),
            onDismiss = onDismiss,
        )
        is DetailsMenu.Notice -> ItemMenu(
            title = stringResource(menu.text),
            actions = listOf(MenuAction(stringResource(R.string.action_ok), "notice-ok") {}),
            onDismiss = onDismiss,
        )
        is DetailsMenu.Episode -> {
            val episode = menu.episode
            ItemMenu(
                title = episode.name,
                actions = buildList {
                    if (!episode.missing) {
                        add(MenuAction(stringResource(if (episode.resumable) R.string.action_resume else R.string.action_play), "menu-play") { actions.playEpisode(episode, false) })
                        if (episode.resumable) add(MenuAction(stringResource(R.string.action_start_over), "menu-start-over") { actions.playEpisode(episode, true) })
                    }
                    add(MenuAction(stringResource(R.string.action_details), "menu-details") { actions.open(episode) })
                    add(MenuAction(stringResource(if (episode.played) R.string.action_mark_unwatched else R.string.action_mark_watched), "menu-watched") { actions.setEpisodePlayed(episode, !episode.played) })
                    if (!episode.missing) playlistAction(episode)?.let(::add)
                },
                onDismiss = onDismiss,
            )
        }
    }
}
