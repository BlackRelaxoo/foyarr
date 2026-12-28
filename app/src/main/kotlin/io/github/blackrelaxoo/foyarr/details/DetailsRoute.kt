package io.github.blackrelaxoo.foyarr.details

import androidx.lifecycle.createSavedStateHandle
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import io.github.blackrelaxoo.foyarr.common.OnServerBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.PlayRequest
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import kotlinx.coroutines.withTimeoutOrNull

/** Images of the signed-in server, through the one HTTP client. */
@Composable
fun rememberImages(container: AppContainer, profile: Profile): Images = remember(profile.id) {
    val urls = container.images()
    Images(container.imageLoader) { ref, width, height -> urls?.url(ref, width, height) }
}

/** Opens a title: films, episodes, series and collections get the details page, folders My media. */
fun AppViewModel.openItem(profileId: String, item: MediaItem) = open(itemDestination(profileId, item))

/** The page of [item]; a channel has none and plays. */
fun itemDestination(profileId: String, item: MediaItem): Destination = when (item.kind) {
    ItemKind.CHANNEL -> Destination.LivePlayer(profileId, item.id)
    ItemKind.FOLDER -> if (item.collectionType == "music") Destination.Music(profileId) else Destination.MyMedia(profileId, item)
    ItemKind.ALBUM, ItemKind.ARTIST, ItemKind.MUSIC_GENRE -> Destination.MusicItem(profileId, item.id, item)
    ItemKind.PLAYLIST -> if (item.audio) Destination.MusicItem(profileId, item.id, item) else Destination.Details(profileId, item.id, item)
    ItemKind.PERSON -> Destination.Person(profileId, item.id, item.name)
    else -> Destination.Details(profileId, item.id, item)
}

@Composable
fun DetailsRoute(container: AppContainer, app: AppViewModel, profile: Profile, destination: Destination.Details) {
    val model: DetailsViewModel = viewModel(
        key = "details-${profile.id}-${destination.itemId}",
        factory = viewModelFactory { initializer { DetailsViewModel(container.library(profile), destination.itemId, destination.preview, createSavedStateHandle()) } },
    )
    val state by model.state.collectAsStateWithLifecycle()
    val settings by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    val images = rememberImages(container, profile)

    LaunchedEffect(Unit) {
        // After playback, wait (briefly) for the stop report so positions are current.
        withTimeoutOrNull(5_000) { app.lastPlayback?.join() }
        model.load()
    }
    OnServerBack(container.serverBack) { model.load() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun play(request: PlayRequest?) = request?.let { app.play(profile.id, it) }
    DetailsScreen(
        state = state,
        images = images,
        hideSpoilers = settings.hideSpoilers,
        showMissing = settings.missingEpisodes,
        actions = DetailsActions(
            play = { fromStart -> play(model.request(fromStart)) },
            playSeries = { fromBeginning -> play(model.seriesRequest(fromBeginning)) },
            playCollection = { play(model.collectionRequest()) },
            shuffle = { play(model.shuffleRequest()) },
            playEpisode = { episode, fromStart -> play(model.episodeRequest(episode, fromStart)) },
            playChapter = { ms -> play(model.request(fromStart = false, startMs = ms)) },
            playExtra = { extra -> play(PlayRequest(extra.id, extra.name, 0)) },
            open = { app.openItem(profile.id, it) },
            person = { credit -> app.open(Destination.Person(profile.id, credit.id, credit.name)) },
            setFavorite = model::setFavorite,
            setLikes = model::setLikes,
            setPlayed = model::setPlayed,
            setEpisodePlayed = model::setEpisodePlayed,
            selectSeason = model::selectSeason,
            chooseVersion = model::chooseVersion,
            chooseAudio = model::chooseAudio,
            chooseSubtitle = model::chooseSubtitle,
            hideSpoilers = { on -> container.settings.updateProfile(profile.id) { it.copy(hideSpoilers = on) } },
            openTrailer = { trailer, onFailed ->
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trailer.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: ActivityNotFoundException) {
                    onFailed()
                }
            },
            delete = { onFailed -> scope.launch { if (model.delete()) app.back(profile.id) else onFailed() } },
        ),
    )
    BackHandler { app.back(profile.id) }
}
