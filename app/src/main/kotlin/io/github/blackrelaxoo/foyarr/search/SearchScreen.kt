package io.github.blackrelaxoo.foyarr.search

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.createSavedStateHandle
import io.github.blackrelaxoo.foyarr.core.designsystem.pageTop
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import io.github.blackrelaxoo.foyarr.common.OutsideTile
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrTitle
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrStatus
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrRequest
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.AskedFor
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import io.github.blackrelaxoo.foyarr.rail.railRow
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.PersonTile
import io.github.blackrelaxoo.foyarr.common.PosterTile
import io.github.blackrelaxoo.foyarr.common.TileRow
import io.github.blackrelaxoo.foyarr.common.Tiles
import io.github.blackrelaxoo.foyarr.common.WideTile
import io.github.blackrelaxoo.foyarr.common.episodeNumber
import io.github.blackrelaxoo.foyarr.common.itemMenuActions
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTextField
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.details.openItem
import io.github.blackrelaxoo.foyarr.music.CoverTile
import io.github.blackrelaxoo.foyarr.music.musicModel
import io.github.blackrelaxoo.foyarr.music.musicTargets
import io.github.blackrelaxoo.foyarr.music.musicItemActions
import io.github.blackrelaxoo.foyarr.music.songActions
import io.github.blackrelaxoo.foyarr.core.data.music.Song
import androidx.compose.foundation.lazy.itemsIndexed
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.details.rememberImages
import io.github.blackrelaxoo.foyarr.signin.QrCode

/** What the search screen asks the app to do. */
class SearchActions(
    val type: (String) -> Unit = {},
    val searchNow: () -> Unit = {},
    val open: (MediaItem) -> Unit = {},
    val play: (MediaItem, Boolean) -> Unit = { _, _ -> },
    val setPlayed: (MediaItem, Boolean) -> Unit = { _, _ -> },
    val setFavorite: (MediaItem, Boolean) -> Unit = { _, _ -> },
    val setLikes: (MediaItem, Boolean?) -> Unit = { _, _ -> },
    /** Null where the TV has no speech recognition. */
    val voice: (() -> Unit)? = null,
    val phone: (Boolean) -> Unit = {},
    /** Jellyseerr (IDEAS C5). */
    val showRequestable: () -> Unit = {},
    val request: (SeerrTitle) -> Unit = {},
    val poster: (SeerrTitle) -> String? = { null },
    val answerSeen: () -> Unit = {},
    /** Plays the songs found, from this one. */
    val playSong: (Int) -> Unit = {},
    val songMenu: (Song) -> Unit = {},
    val musicMenu: (MediaItem) -> Unit = {},
)

@Composable
fun SearchRoute(container: AppContainer, app: AppViewModel, profile: Profile, query: String? = null) {
    // Never in a kids' profile: Jellyseerr knows every film there is, whatever its age rating.
    val seerr = remember(profile.id) { container.seerr(profile).takeUnless { container.settings.profile(profile.id).value.kids } }
    val withMusic = remember(profile.id) { container.settings.profile(profile.id).value.let { it.music && !it.kids } }
    val model: SearchViewModel = viewModel(
        key = "search-${profile.id}-${seerr != null}-${withMusic}",
        factory = viewModelFactory {
            initializer {
                SearchViewModel(container.library(profile), seerr = seerr, music = if (withMusic) container.musicLibrary(profile) else null, onRequested = { title ->
                    val asked = AskedFor(title.kind, title.id, title.name, System.currentTimeMillis())
                    container.seerrStore.updateAsked(profile.id) { list -> if (list.any { it.kind == asked.kind && it.id == asked.id }) list else list + asked }
                }, saved = createSavedStateHandle())
            }
        },
    )
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val phone = remember { PhoneTyping(context.applicationContext, container, scope, reason = "search", onText = model::type, onSubmit = model::searchNow) }
    val phoneState by phone.state.collectAsStateWithLifecycle()
    var phoneOpen by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { phone.stop() } }
    // Sent by the TV's own search: typed in already. Only once, so Back finds what was typed since.
    var typed by rememberSaveable(query) { mutableStateOf(false) }
    LaunchedEffect(query) {
        if (query == null || typed) return@LaunchedEffect
        typed = true
        model.type(query)
        model.searchNow()
    }

    val speech = remember { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM) }
    val canListen = remember { speech.resolveActivity(context.packageManager) != null }
    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !heard.isNullOrBlank()) {
            model.type(heard)
            model.searchNow()
        }
    }

    val songs = musicModel(container, profile)
    val targets = musicTargets(app, profile)
    var songMenu by remember { mutableStateOf<Song?>(null) }
    var musicMenu by remember { mutableStateOf<MediaItem?>(null) }
    SearchScreen(
        state = state,
        images = rememberImages(container, profile),
        phone = phoneState.takeIf { phoneOpen },
        actions = SearchActions(
            type = model::type,
            searchNow = model::searchNow,
            open = { app.openItem(profile.id, it) },
            play = { item, fromStart -> app.play(profile, item, fromStart) },
            setPlayed = model::setPlayed,
            setFavorite = model::setFavorite,
            setLikes = model::setLikes,
            showRequestable = model::showRequestable,
            request = model::request,
            poster = { seerr?.poster(it) },
            answerSeen = model::answerSeen,
            playSong = { songs.play(state.music.songs, it, started = targets.nowPlaying) },
            songMenu = { songMenu = it },
            musicMenu = { musicMenu = it },
            voice = if (canListen) ({ runCatching { listen.launch(speech) } }) else null,
            phone = { on ->
                phoneOpen = on
                if (on) phone.start() else phone.stop()
            },
        ),
    )
    songMenu?.let { song -> ItemMenu(song.name, songActions(song, songs, targets), text = song.artist, onDismiss = { songMenu = null }) }
    musicMenu?.let { item -> ItemMenu(item.name, musicItemActions(item, songs, targets), onDismiss = { musicMenu = null }) }
    BackHandler {
        if (phoneOpen) {
            phoneOpen = false
            phone.stop()
        } else {
            app.back(profile.id)
        }
    }
}

/** Frames until the first result can have the focus; without any the focus stays in the field. */
private const val RESULT_FRAMES = 10

/** Search: results while typing, films, series, episodes and people each in their own row. */
@Composable
fun SearchScreen(state: SearchState, images: Images, phone: PhoneTypingState?, actions: SearchActions) {
    val field = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    val scroll = rememberScrollState()
    var menu by remember { mutableStateOf<MediaItem?>(null) }
    var asking by remember { mutableStateOf<SeerrTitle?>(null) }
    // The keyboard's search button: the focus goes to the first result as soon as it is there.
    val found = remember { FocusRequester() }
    var toResults by remember { mutableStateOf(false) }
    LaunchedEffect(toResults, state) {
        if (!toResults || !state.settled) return@LaunchedEffect
        repeat(RESULT_FRAMES) {
            withFrameNanos {} // lazy rows have their tiles after the first layout
            if (runCatching { found.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
        toResults = false
    }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("search"), memory) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(scroll)) {
                Row(
                    Modifier.pageTop(scroll).railRow().padding(start = Tiles.Margin, end = Tiles.Margin, top = 32.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FoyarrTextField(
                        value = state.text,
                        onValueChange = {
                            toResults = false
                            actions.type(it)
                        },
                        placeholder = stringResource(R.string.search_hint),
                        imeAction = ImeAction.Search,
                        onImeAction = {
                            actions.searchNow()
                            toResults = true
                        },
                        goesOn = false,
                        // Whoever moves on meanwhile is not pulled back.
                        modifier = Modifier.weight(1f).focusRequester(field).onFocusChanged { if (!it.isFocused) toResults = false }.testTag("search-field"),
                    )
                    actions.voice?.let { voice -> FoyarrButton(stringResource(R.string.search_voice), voice, Modifier.testTag("search-voice"), primary = false) }
                    FoyarrButton(
                        stringResource(if (phone == null) R.string.search_phone else R.string.search_phone_close),
                        { actions.phone(phone == null) },
                        Modifier.testTag("search-phone"),
                        primary = false,
                    )
                }
                Box(Modifier.focusRequester(found)) {
                    Results(state, images, actions, onMenu = { menu = it }, onRequest = { asking = it })
                }
            }
            if (phone != null) PhonePanel(phone)
        }
    }
    InitialFocus(field, memory = memory, complete = state.results != null || state.failed || state.text.isBlank())
    asking?.let { title -> RequestMenu(title, actions, onDismiss = { asking = null }) }
    state.requestAnswer?.let { answer ->
        val text = when (answer) {
            SeerrRequest.SENT -> R.string.request_sent
            SeerrRequest.ALREADY -> R.string.request_already
            SeerrRequest.NOT_ALLOWED -> R.string.request_not_allowed
            SeerrRequest.NO_USER -> R.string.request_no_user
            SeerrRequest.FAILED -> R.string.request_failed
        }
        ItemMenu(title = stringResource(text), actions = listOf(MenuAction(stringResource(R.string.request_ok), "request-ok") {}), wide = true, onDismiss = actions.answerSeen)
    }
    menu?.let { item ->
        ItemMenu(
            title = item.name,
            actions = itemMenuActions(item, onPlay = actions.play, onDetails = actions.open, setPlayed = actions.setPlayed, setFavorite = actions.setFavorite, setLikes = actions.setLikes),
            onDismiss = { menu = null },
        )
    }
}

@Composable
private fun Results(state: SearchState, images: Images, actions: SearchActions, onMenu: (MediaItem) -> Unit, onRequest: (SeerrTitle) -> Unit) {
    val results = state.results
    val term = state.text.trim()
    Loading(results == null && !state.failed && term.length >= SearchViewModel.MIN_LENGTH)
    when {
        term.length < SearchViewModel.MIN_LENGTH -> Hint(stringResource(R.string.search_start))
        state.failed && results == null -> Hint(stringResource(R.string.details_failed))
        results == null -> Hint(stringResource(R.string.search_searching))
        results.isEmpty && state.music.isEmpty -> Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Hint(stringResource(R.string.search_nothing, state.searched))
            if (state.canRequest) Requestable(state, images, actions, onRequest)
        }
        else -> Column(verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.testTag("search-results")) {
            if (results.films.isNotEmpty()) PosterRow(stringResource(R.string.search_films), "results-films", results.films, images, actions, onMenu)
            if (results.series.isNotEmpty()) PosterRow(stringResource(R.string.search_series), "results-series", results.series, images, actions, onMenu)
            if (results.episodes.isNotEmpty()) {
                TileRow(stringResource(R.string.search_episodes), "results-episodes") {
                    items(results.episodes, key = { it.id }) { episode ->
                        WideTile(
                            episode,
                            images,
                            title = episode.seriesName ?: episode.name,
                            subtitle = listOfNotNull(episodeNumber(episode), episode.name.takeIf { episode.seriesName != null }).joinToString(" · "),
                            onClick = { actions.open(episode) },
                            onLongClick = { onMenu(episode) },
                        )
                    }
                }
            }
            if (results.people.isNotEmpty()) {
                TileRow(stringResource(R.string.search_people), "results-people") {
                    items(results.people, key = { it.id }) { person ->
                        PersonTile(person.name, null, person.poster, images, onClick = { actions.open(person) })
                    }
                }
            }
            val music = state.music
            if (music.songs.isNotEmpty()) {
                TileRow(stringResource(R.string.search_songs), "results-songs") {
                    itemsIndexed(music.songs, key = { _, song -> song.id }) { index, song ->
                        CoverTile(song.name, song.artist, song.cover, images, "song-${song.name}", onLongClick = { actions.songMenu(song) }) { actions.playSong(index) }
                    }
                }
            }
            if (music.albums.isNotEmpty()) MusicRow(stringResource(R.string.music_albums), "results-albums", music.albums, images, actions)
            if (music.artists.isNotEmpty()) MusicRow(stringResource(R.string.music_artists), "results-artists", music.artists, images, actions)
            if (results.other.isNotEmpty()) PosterRow(stringResource(R.string.search_other), "results-other", results.other, images, actions, onMenu)
            if (state.canRequest) {
                if (state.requestable != null || state.requestSearching || state.requestFailed) {
                    Requestable(state, images, actions, onRequest)
                } else {
                    FoyarrButton(stringResource(R.string.request_other), actions.showRequestable, Modifier.padding(start = Tiles.Margin).testTag("request-other"), primary = false)
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

/** What is not in the library but could be asked for. */
@Composable
private fun Requestable(state: SearchState, images: Images, actions: SearchActions, onRequest: (SeerrTitle) -> Unit) {
    val titles = state.requestable
    when {
        state.requestSearching -> Hint(stringResource(R.string.request_searching))
        state.requestFailed -> Hint(stringResource(R.string.request_no_answer))
        titles.isNullOrEmpty() -> Hint(stringResource(R.string.request_nothing))
        else -> TileRow(stringResource(R.string.request_title), "results-requestable") {
            items(titles, key = { it.key }) { title ->
                OutsideTile(title.name, requestLine(title), actions.poster(title), "request-${title.key}", images, onClick = { onRequest(title) })
            }
        }
    }
}

/** The year, or how far the request is. */
@Composable
private fun requestLine(title: SeerrTitle): String? = when (title.status) {
    SeerrStatus.NONE -> title.year?.toString()
    SeerrStatus.REQUESTED -> stringResource(R.string.request_state_requested)
    SeerrStatus.PARTLY_HERE -> stringResource(R.string.request_state_partly)
    SeerrStatus.HERE -> stringResource(R.string.request_state_here)
    SeerrStatus.BLOCKED -> stringResource(R.string.request_state_blocked)
}

@Composable
private fun RequestMenu(title: SeerrTitle, actions: SearchActions, onDismiss: () -> Unit) {
    val open = title.status == SeerrStatus.NONE || title.status == SeerrStatus.PARTLY_HERE
    val name = listOfNotNull(title.name, title.year?.toString()).joinToString(" · ")
    ItemMenu(
        title = if (open) name else name + "\n" + requestLine(title).orEmpty(),
        actions = buildList {
            if (open) add(MenuAction(stringResource(if (title.kind == SeerrKind.SERIES) R.string.request_series else R.string.request_film), "request-send") { actions.request(title) })
            add(MenuAction(stringResource(R.string.menu_cancel), "request-cancel") {})
        },
        wide = true,
        onDismiss = onDismiss,
    )
}

@Composable
private fun MusicRow(title: String, tag: String, items: List<MediaItem>, images: Images, actions: SearchActions) {
    TileRow(title, tag) {
        items(items, key = { it.id }) { item -> CoverTile(item, images, onLongClick = { actions.musicMenu(item) }) { actions.open(item) } }
    }
}

@Composable
private fun PosterRow(title: String, tag: String, items: List<MediaItem>, images: Images, actions: SearchActions, onMenu: (MediaItem) -> Unit) {
    TileRow(title, tag) {
        items(items, key = { it.id }) { item ->
            PosterTile(item, images, onClick = { actions.open(item) }, onLongClick = { onMenu(item) }, showTitle = true, subtitle = item.year?.toString())
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(start = Tiles.Margin).testTag("search-hint"))
}

/** The phone page's QR code, address and code, on the right while typing with the phone is on. */
@Composable
private fun PhonePanel(state: PhoneTypingState) {
    Column(
        Modifier.width(300.dp).fillMaxSize().background(FoyarrColors.PinKey).padding(28.dp).testTag("search-phone-panel"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.search_phone), style = FoyarrType.RowTitle, color = FoyarrColors.Text)
        when {
            state.noNetwork -> Text(stringResource(R.string.search_phone_no_network), style = FoyarrType.Body, color = FoyarrColors.TextSecondary)
            state.connected -> Text(stringResource(R.string.search_phone_connected), style = FoyarrType.Body, color = FoyarrColors.TextSecondary)
            state.qrContent != null -> {
                Box(Modifier.size(170.dp).background(FoyarrColors.Text, RoundedCornerShape(8.dp)).padding(14.dp)) {
                    QrCode(state.qrContent!!, Modifier.fillMaxSize())
                }
                Text(stringResource(R.string.search_phone_manual, state.lanAddress.orEmpty(), state.code), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.fillMaxWidth())
            }
            else -> Text(stringResource(R.string.search_searching), style = FoyarrType.Body, color = FoyarrColors.TextSecondary)
        }
    }
}
