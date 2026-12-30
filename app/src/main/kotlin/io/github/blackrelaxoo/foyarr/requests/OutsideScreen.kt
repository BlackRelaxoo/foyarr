package io.github.blackrelaxoo.foyarr.requests

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.BackdropScrims
import io.github.blackrelaxoo.foyarr.common.FilmColour
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.LocalLook
import io.github.blackrelaxoo.foyarr.common.Look
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.common.Tiles
import io.github.blackrelaxoo.foyarr.common.backdropStyle
import io.github.blackrelaxoo.foyarr.common.genreName
import io.github.blackrelaxoo.foyarr.common.length
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrDownload
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrState
import io.github.blackrelaxoo.foyarr.core.designsystem.AlbertSans
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.details.rememberImages
import io.github.blackrelaxoo.foyarr.playRequest
import io.github.blackrelaxoo.foyarr.rail.railRow
import java.util.Locale
import kotlinx.coroutines.launch

/** What the page of a title from Seerr asks the app to do. */
class OutsideActions(
    val request: (seasons: List<Int>?) -> Unit = {},
    val play: () -> Unit = {},
    val open: () -> Unit = {},
    val retry: () -> Unit = {},
    val back: () -> Unit = {},
)

/** Plays a title of the library of which only the id is known, where it stopped; if that fails, its page says why. */
suspend fun AppViewModel.playFromLibrary(container: AppContainer, profile: Profile, itemId: String) {
    val item = try {
        container.library(profile)?.details(itemId)?.item
    } catch (_: ProxyExpiredException) {
        return // The app asks to sign in once more.
    }
    if (item?.playable == true) play(profile.id, item.playRequest()) else open(Destination.Details(profile.id, itemId, item))
}

@Composable
fun OutsideRoute(container: AppContainer, app: AppViewModel, profile: Profile, destination: Destination.Outside) {
    val source = rememberSeerr(container, profile)
    val model: OutsideViewModel = viewModel(
        key = "outside-${profile.id}-${destination.kind}-${destination.id}-${source?.hashCode()}",
        factory = viewModelFactory { initializer { OutsideViewModel(source, destination.kind, destination.id, destination.preview) } },
    )
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.load() }
    EveryMinute(state.details?.state?.moving == true, model::load)
    val scope = rememberCoroutineScope()
    OutsideScreen(
        state = state,
        images = rememberImages(container, profile),
        actions = OutsideActions(
            request = model::request,
            play = { state.itemId?.let { scope.launch { app.playFromLibrary(container, profile, it) } } },
            open = { state.itemId?.let { app.open(Destination.Details(profile.id, it)) } },
            retry = model::retry,
            back = { app.back(profile.id) },
        ),
    )
    BackHandler { app.back(profile.id) }
}

/** The one button the page starts on: what a person most likely wants now. */
private enum class First(val tag: String) { PLAY("outside-play"), OPEN("outside-open"), REQUEST("outside-request"), RETRY("outside-retry"), DONE("outside-back") }

/**
 * A title the server does not have (or not all of it), laid out like the page of a film: what it is,
 * what became of it (S1, S2, S4), and one button for what can be done now.
 */
@Composable
fun OutsideScreen(state: OutsideState, images: Images, actions: OutsideActions) {
    val item = state.item
    val details = state.details
    val primary = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    var choosing by remember { mutableStateOf(false) }
    val look = LocalLook.current
    // A series: whether single seasons can be asked for is known once Seerr said what the person may.
    // A press before that waits for it.
    var early by remember { mutableStateOf(false) }
    val request = {
        when {
            state.kind == SeerrKind.SERIES && state.asksForMe -> early = true
            // One season or the whole series: nothing to choose.
            state.choice.size > 1 -> choosing = true
            else -> actions.request(state.choice.singleOrNull()?.let { listOf(it.number) })
        }
    }
    LaunchedEffect(early, state.asksForMe) {
        if (!early || state.asksForMe) return@LaunchedEffect
        early = false
        if (state.requestable && !state.sending) request()
    }
    Loading((details == null && state.problem == null) || state.sending || early)

    BoxWithConstraints(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("outside")) {
        val density = LocalDensity.current
        val width = with(density) { maxWidth.roundToPx() }
        val backdrop = item?.backdrop?.takeIf { look.shown }?.let { images.url(it, look.width(width)) }
        var loaded by remember { mutableStateOf<String?>(null) }
        if (backdrop != null) {
            AsyncImage(backdrop, contentDescription = null, imageLoader = images.loader, onState = { if (it is AsyncImagePainter.State.Success) loaded = backdrop }, contentScale = ContentScale.Crop, alignment = Alignment.TopEnd, modifier = Modifier.fillMaxSize().backdropStyle(look))
        } else {
            // Many titles that are not out yet have only a poster.
            item?.poster?.let { images.url(it, with(density) { POSTER.roundToPx() }) }?.let { poster ->
                AsyncImage(
                    poster, contentDescription = null, imageLoader = images.loader, contentScale = ContentScale.Crop,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = Tiles.Margin * 2).size(POSTER, POSTER * 1.5f).clip(RoundedCornerShape(FoyarrDimens.TileRadius)).testTag("outside-poster"),
                )
            }
        }
        if (backdrop != null) {
            BackdropScrims(look) {
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.85f), 0.5f to Color.Black.copy(alpha = 0.35f), 0.8f to Color.Transparent)))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 0.75f to Color.Black.copy(alpha = 0.8f), 1f to Color.Black)))
            }
        }
        val colourOf = backdrop ?: (item?.backdrop ?: item?.poster)?.let { images.url(it, Look.SOFT_WIDTH) }
        if (item != null) FilmColour(colourOf, images.loader, ready = backdrop == null || loaded == backdrop)
        FocusFrameHost(Modifier.fillMaxSize(), memory) {
            Column(Modifier.align(Alignment.BottomStart).padding(start = Tiles.Margin, bottom = 58.dp)) {
                Text(
                    item?.let { outsideName(it) }.orEmpty(),
                    style = FoyarrType.ScreenTitle.copy(fontFamily = AlbertSans, fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 50.sp, letterSpacing = (-0.5).sp),
                    color = FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 700.dp).testTag("outside-title"),
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.testTag("outside-facts")) {
                    facts(state).forEach { Text(it, style = FoyarrType.Body.copy(fontSize = 14.sp), color = FoyarrColors.TextSecondary, maxLines = 1) }
                }
                item?.overview?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        it, style = FoyarrType.Body.copy(fontSize = 14.sp, lineHeight = 20.sp), color = FoyarrColors.TextSecondary,
                        maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(500.dp).testTag("outside-overview"),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Status(state)
                Spacer(Modifier.height(18.dp))
                Buttons(state, primary, actions, request)
            }
        }
    }
    if (choosing) SeasonMenu(state, onRequest = actions.request, onDismiss = { choosing = false })
    InitialFocus(primary, state.details != null, memory = memory, complete = details != null || state.problem != null)
}

/** Year, seasons or length, genres and rating. */
@Composable
private fun facts(state: OutsideState): List<String> {
    val item = state.item ?: return emptyList()
    val details = state.details
    val locale: Locale = LocalConfiguration.current.locales[0]
    return buildList {
        item.year?.let { add(it.toString()) }
        details?.seasons?.count { it.number > 0 }?.takeIf { it > 0 }?.let { add(pluralStringResource(R.plurals.seasons, it, it)) }
        details?.runtimeMinutes?.takeIf { state.kind == SeerrKind.FILM }?.let { minutes -> length(minutes * TICKS_PER_MINUTE)?.let { add(it) } }
        details?.genres?.take(2)?.forEach { add(genreName(it)) }
        details?.rating?.let { add("★ " + String.format(locale, "%.1f", it)) }
    }
}

/** What became of it; below, what came of the last press or why asking would not work. */
@Composable
private fun Status(state: OutsideState) {
    val details = state.details
    val outside = state.item?.outside
    val asked = details?.state ?: outside?.state
    val text = when {
        details != null && details.seasons.isNotEmpty() -> seasonsSentence(details.seasons)
        details != null -> stateText(details.state, details.download, details.release, details.seasons)
        else -> outside?.let { outsideStatus(it) }
    }
    val refused = state.refusal?.takeIf { details?.requestable == true || (details == null && state.kind == SeerrKind.FILM && asked == null) }
    val note = when {
        state.outcome != null -> outcomeText(state.outcome)
        details == null && state.problem != null -> problemText(state.problem, state.kind)
        refused != null -> outcomeText(refused)
        details?.requestable == true -> state.me?.quota(state.kind)?.let { stringResource(R.string.request_quota_used, quotaText(it, state.kind)) }
        else -> null
    }
    text?.let { Text(it, style = FoyarrType.Body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = FoyarrColors.Text, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 620.dp).testTag("outside-status")) }
    val download = (details?.download ?: outside?.download)?.takeIf { asked == SeerrState.DOWNLOADING && it.status != SeerrDownload.Status.QUEUED }
    if (download != null) {
        Spacer(Modifier.height(8.dp))
        Box(Modifier.width(300.dp).height(3.5.dp).background(Color.White.copy(alpha = 0.25f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(download.percent / 100f).background(LocalAccent.current).testTag("outside-progress"))
        }
    }
    note?.let {
        Spacer(Modifier.height(6.dp))
        Text(
            it, style = FoyarrType.Body.copy(fontSize = 14.sp), color = FoyarrColors.TextSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 560.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("outside-note"),
        )
    }
}

@Composable
private fun Buttons(state: OutsideState, primary: FocusRequester, actions: OutsideActions, request: () -> Unit) {
    val sending = state.sending && state.outcome == null
    val first = when {
        state.itemId != null -> if (state.kind == SeerrKind.FILM) First.PLAY else First.OPEN
        state.requestable || sending -> First.REQUEST
        state.details == null && state.problem != null -> First.RETRY
        // Series: which seasons there are comes with the details.
        state.details == null && state.refusal == null && state.kind == SeerrKind.SERIES && state.item?.outside?.state == null -> First.REQUEST
        else -> First.DONE
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.railRow().testTag("outside-buttons")) {
        // Always the same button, whatever it does now: the focus stays on it.
        FoyarrButton(
            stringResource(
                when (first) {
                    First.PLAY -> R.string.action_play
                    First.OPEN -> R.string.request_open_series
                    First.REQUEST -> if (sending) R.string.request_sending else R.string.request_action
                    First.RETRY -> R.string.home_retry
                    First.DONE -> R.string.request_ok
                },
            ),
            {
                when (first) {
                    First.PLAY -> actions.play()
                    First.OPEN -> actions.open()
                    First.REQUEST -> if (state.requestable && !state.sending) request()
                    First.RETRY -> actions.retry()
                    First.DONE -> actions.back()
                }
            },
            Modifier.focusRequester(primary).testTag(first.tag),
        )
        if (state.itemId != null && state.requestable && state.kind == SeerrKind.SERIES) {
            FoyarrButton(stringResource(if (sending) R.string.request_sending else R.string.request_seasons), { if (!state.sending) request() }, Modifier.testTag("outside-request"), primary = false)
        }
    }
}

/** All that is missing at once, or a single season. */
@Composable
fun SeasonMenu(state: OutsideState, onRequest: (List<Int>?) -> Unit, onDismiss: () -> Unit) {
    ItemMenu(
        title = stringResource(R.string.request_which_seasons),
        actions = listOf(MenuAction(stringResource(R.string.request_all_seasons), "seasons-all") { onRequest(null) }) +
            state.choice.map { season ->
                val name = if (season.number == 0) stringResource(R.string.seasons_specials) else stringResource(R.string.request_season, season.number)
                MenuAction(name, "season-${season.number}") { onRequest(listOf(season.number)) }
            },
        onDismiss = onDismiss,
    )
}

private val POSTER = 220.dp
private const val TICKS_PER_MINUTE = 600_000_000L
