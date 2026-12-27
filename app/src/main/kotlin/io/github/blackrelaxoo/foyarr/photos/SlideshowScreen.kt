package io.github.blackrelaxoo.foyarr.photos

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.details.rememberImages
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading

/** How long a photo may stay, in seconds. */
val SLIDESHOW_SECONDS = listOf(3, 5, 8, 12, 20, 30, 60)

/**
 * Photos on the whole screen: one after the other by themselves, or with Left and Right. OK pauses
 * and goes on, Down or Menu opens the options. Music plays on underneath.
 */
@Composable
fun SlideshowRoute(container: AppContainer, app: AppViewModel, profile: Profile, destination: Destination.Slideshow) {
    val settings by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    val device by container.settings.device.collectAsStateWithLifecycle()
    val library = remember(profile.id) { container.library(profile) }
    val images = rememberImages(container, profile)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var photos by remember { mutableStateOf<List<MediaItem>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var index by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(destination.startId == null) }
    var menu by remember { mutableStateOf(false) }
    /** Counts key presses; the info stays a moment after the last one. */
    var touched by remember { mutableIntStateOf(0) }
    var info by remember { mutableStateOf(true) }
    var infoStays by remember { mutableStateOf(false) }
    var shownId by remember { mutableStateOf<String?>(null) }

    BackHandler { app.back(profile.id) }
    LaunchedEffect(Unit) {
        val found = try {
            library?.photos(destination.folderId, recursive = destination.startId == null)
        } catch (_: ProxyExpiredException) {
            return@LaunchedEffect // the app asks to sign in once more and comes back here
        }
        failed = found == null
        val list = if (destination.startId == null && settings.slideshowRandom) found?.shuffled() else found
        index = list?.indexOfFirst { it.id == destination.startId }?.coerceAtLeast(0) ?: 0
        photos = list
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val list = photos.orEmpty()
    val photo = list.getOrNull(index)
    fun step(by: Int) {
        if (list.isNotEmpty()) index = (index + by).mod(list.size)
    }
    // The time counts from when the photo is on screen, so a slow server never skips one.
    LaunchedEffect(index, running, menu, shownId == photo?.id, settings.slideshowSeconds, list.size) {
        if (!running || menu || list.size < 2 || shownId != photo?.id) return@LaunchedEffect
        delay(settings.slideshowSeconds * 1_000L)
        step(1)
    }
    LaunchedEffect(touched, infoStays) {
        info = true
        if (infoStays) return@LaunchedEffect
        delay(INFO_MS)
        info = false
    }
    fun url(item: MediaItem) = item.poster?.let { images.url(it, 1920) }
    // The next one is there before it is needed.
    LaunchedEffect(index, list.size) {
        list.getOrNull((index + 1).mod(list.size.coerceAtLeast(1)))?.let(::url)?.let { container.imageLoader.enqueue(ImageRequest.Builder(context).data(it).build()) }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).testTag("slideshow")
            .semantics { contentDescription = photo?.name.orEmpty() }
            .focusRequester(focus)
            .onKeyEvent { event ->
                val action: () -> Unit = when (event.key) {
                    Key.DirectionLeft, Key.MediaPrevious, Key.MediaRewind -> ({ step(-1) })
                    Key.DirectionRight, Key.MediaNext, Key.MediaFastForward -> ({ step(1) })
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause -> ({ running = !running })
                    Key.MediaPlay -> ({ running = true })
                    Key.MediaPause -> ({ running = false })
                    Key.DirectionUp, Key.Info -> ({ infoStays = !infoStays })
                    Key.DirectionDown, Key.Menu -> ({ menu = true })
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                    touched++
                    action()
                }
                true
            }
            .focusable()
            .then(if (running) Modifier.keepScreenOn() else Modifier),
    ) {
        Crossfade(photo, animationSpec = tween(if (device.reduceMotion) 0 else FADE_MS), label = "photo") { shown ->
            val address = shown?.let(::url)
            if (address != null) {
                AsyncImage(
                    address, contentDescription = null, imageLoader = images.loader, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                    // A photo that does not load counts as shown too, so the show goes on.
                    onSuccess = { shownId = shown.id }, onError = { shownId = shown.id },
                )
            }
        }
        Loading(photos == null && !failed)
        val message = when {
            failed -> R.string.details_failed
            photos == null -> R.string.watching_loading
            list.isEmpty() -> R.string.photos_none
            else -> null
        }
        message?.let { Text(stringResource(it), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.align(Alignment.Center)) }
        if (photo != null && (info || infoStays)) {
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                    .padding(start = 48.dp, end = 48.dp, top = 40.dp, bottom = 28.dp).testTag("photo-info"),
            ) {
                Text(photo.name, style = FoyarrType.Step, color = FoyarrColors.Text)
                val state = stringResource(if (running) R.string.photos_running else R.string.photos_paused)
                val date = photo.premiereMs?.let { DateFormat.getDateInstance(DateFormat.LONG).format(Date(it)) }
                Text(listOfNotNull(date, stringResource(R.string.photos_position, index + 1, list.size), state).joinToString(" · "), style = FoyarrType.Small, color = FoyarrColors.TextSecondary)
                Text(stringResource(R.string.photos_keys), style = FoyarrType.Small, color = FoyarrColors.TextMuted, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
    if (menu && photo != null) {
        var choosing by remember { mutableStateOf(false) }
        var chose by remember { mutableStateOf(false) }
        fun close() {
            menu = false
            runCatching { focus.requestFocus() }
        }
        key(choosing) {
            if (choosing) {
                ItemMenu(
                    title = stringResource(R.string.photos_seconds_title),
                    actions = SLIDESHOW_SECONDS.map { seconds ->
                        MenuAction(pluralStringResource(R.plurals.photos_seconds, seconds, seconds), "seconds-$seconds", selected = seconds == settings.slideshowSeconds) {
                            container.settings.updateProfile(profile.id) { it.copy(slideshowSeconds = seconds) }
                            running = true
                            close()
                        }
                    },
                    // Back returns to the options; a choice closes both.
                    onDismiss = { choosing = false },
                )
            } else {
                ItemMenu(
                    title = photo.name,
                    focus = "photos-duration".takeIf { chose },
                    actions = listOf(
                        MenuAction(stringResource(if (running) R.string.photos_pause else R.string.photos_start), "photos-toggle") { running = !running },
                        MenuAction(stringResource(R.string.photos_duration, pluralStringResource(R.plurals.photos_seconds, settings.slideshowSeconds, settings.slideshowSeconds)), "photos-duration", keepOpen = true) { choosing = true; chose = true },
                        MenuAction(stringResource(R.string.photos_random), "photos-random", ticked = settings.slideshowRandom) {
                            val random = !settings.slideshowRandom
                            container.settings.updateProfile(profile.id) { it.copy(slideshowRandom = random) }
                            // The photo on screen stays; only the order around it changes.
                            photos = if (random) list.shuffled() else list.sortedWith(compareBy({ it.premiereMs ?: Long.MAX_VALUE }, { it.name.lowercase() }))
                            index = photos.orEmpty().indexOfFirst { it.id == photo.id }.coerceAtLeast(0)
                        },
                        MenuAction(stringResource(if (photo.favorite) R.string.music_unfavourite else R.string.music_favourite), "photos-favourite") {
                            val favorite = !photo.favorite
                            scope.launch {
                                val done = try {
                                    library?.setFavorite(photo.id, favorite)
                                } catch (_: ProxyExpiredException) {
                                    false
                                }
                                if (done == true) photos = photos?.map { if (it.id == photo.id) it.copy(favorite = favorite) else it }
                            }
                        },
                    ),
                    onDismiss = ::close,
                )
            }
        }
    }
}

private const val INFO_MS = 4_000L
private const val FADE_MS = 700
