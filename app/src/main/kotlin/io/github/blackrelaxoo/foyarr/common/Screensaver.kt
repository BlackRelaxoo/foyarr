package io.github.blackrelaxoo.foyarr.common

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.LocalDensity
import coil3.ImageLoader
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberAnimationsEnabled
import java.util.Locale
import kotlinx.coroutines.delay

/** Minutes the screensaver can wait for; 0 is never. */
val SCREENSAVER_MINUTES = listOf(1, 3, 5, 10, 15, 0)

/** Age limits for the screensaver; null is none. */
val SCREENSAVER_AGES = listOf(null, 0, 6, 12, 16, 18)

/** What the screensaver shows and which picture is on screen. */
class ScreensaverState {
    var items by mutableStateOf<List<MediaItem>>(emptyList())
    var index by mutableIntStateOf(0)
    val current: MediaItem? get() = items.takeIf { it.isNotEmpty() }?.let { it[index % it.size] }
}

/**
 * Keys while the screensaver shows: all are taken, so the screen below never moves. Back closes
 * it, any other key opens the title on screen (both on letting go). The focus stays where it was
 * below, so closing needs no focus to be found again.
 */
fun screensaverKey(event: KeyEvent, state: ScreensaverState, onOpen: (MediaItem) -> Unit, onClose: () -> Unit): Boolean {
    if (event.type == KeyEventType.KeyUp) {
        val current = state.current
        if (event.key == Key.Back || event.key == Key.Escape || current == null) onClose() else onOpen(current)
    }
    return true
}

/**
 * The screensaver (IDEAS W2): large pictures from the library crossfade slowly, with title, year,
 * rating and one line of description. The text changes corner with every picture and the picture
 * drifts slowly, so nothing stays in one place (no burn-in); with "Reduce motion" it only fades.
 * It takes no focus; the host passes keys to [screensaverKey]. Back (through the dispatcher, as
 * Android 16 sends no key for it) closes it.
 */
@Composable
fun Screensaver(state: ScreensaverState, images: Images, onClose: () -> Unit, slideMs: Long = SLIDE_MS) {
    val items = state.items
    if (items.isEmpty()) return
    val animate = rememberAnimationsEnabled()
    BackHandler(onBack = onClose)
    LaunchedEffect(items) {
        while (true) {
            delay(slideMs)
            state.index = (state.index + 1) % items.size
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("screensaver")) {
        Crossfade(targetState = state.index % items.size, animationSpec = tween(if (animate) FADE_MS else 0), label = "screensaver") { shown ->
            val item = items[shown]
            Box(Modifier.fillMaxSize()) {
                val drift = remember { Animatable(0f) }
                LaunchedEffect(Unit) { if (animate) drift.animateTo(1f, tween((slideMs + FADE_MS).toInt(), easing = LinearEasing)) }
                item.backdrop?.let { ref ->
                    AsyncImage(
                        model = images.url(ref, 1920),
                        imageLoader = images.loader,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            val scale = 1.04f + 0.06f * drift.value
                            scaleX = scale
                            scaleY = scale
                            translationX = (if (shown % 2 == 0) -1 else 1) * 24f * drift.value
                        },
                    )
                }
                val corner = if (shown % 2 == 0) Alignment.BottomStart else Alignment.BottomEnd
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))))
                Column(Modifier.align(corner).padding(horizontal = FoyarrDimens.SideMargin, vertical = 40.dp).widthIn(max = 560.dp).testTag("screensaver-title")) {
                    TitleArt(item.name, images.logo(item.logo, LogoRoom.Calm, LocalDensity.current), images.loader, LogoRoom.Calm, tag = "screensaver-logo") {
                        Text(item.name, style = FoyarrType.ScreenTitle, color = FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(saverFacts(item), style = FoyarrType.Body, color = FoyarrColors.TextSecondary, maxLines = 1)
                    item.overview?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = FoyarrType.Body, color = FoyarrColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/**
 * Loads the screensaver's pictures for [library] with the profile's options, then shows them.
 * Nothing to show (or no answer): it closes again at once.
 */
@Composable
fun ScreensaverHost(state: ScreensaverState, library: LibraryRepository?, unwatchedOnly: Boolean, maxAge: Int?, images: Images, onClose: () -> Unit) {
    LaunchedEffect(library, unwatchedOnly, maxAge) {
        val found = try {
            library?.screensaver(unwatchedOnly, maxAge)
        } catch (_: ProxyExpiredException) {
            null
        }
        if (found.isNullOrEmpty()) onClose() else {
            state.index = 0
            state.items = found
        }
    }
    Screensaver(state, images, onClose)
}

/** "2021 · FSK 12 · ★ 7.8". */
fun saverFacts(item: MediaItem): String = listOfNotNull(
    item.year?.toString(),
    item.officialRating,
    item.communityRating?.let { String.format(Locale.ROOT, "★ %.1f", it) },
).joinToString(" · ")

/** The pause screen's facts: what is playing (W1). */
data class PauseInfo(val title: String, val episode: String?, val overview: String?, val rating: String?, /** The address of its logo. */ val logo: String? = null)

/**
 * The pause screen (IDEAS W1), after 30 seconds paused: the picture dimmed, what is playing, its
 * description and rating, and when it ends if it continues now.
 */
@Composable
fun PauseScreen(info: PauseInfo, endsAt: String?, loader: ImageLoader? = null) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).testTag("pause-screen")) {
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = FoyarrDimens.SideMargin).widthIn(max = 760.dp)) {
            Text(stringResource(R.string.pause_watching), style = FoyarrType.Body, color = FoyarrColors.TextMuted)
            Spacer(Modifier.height(if (info.logo != null) 12.dp else 6.dp))
            TitleArt(
                info.title, info.logo, loader, LogoRoom.Calm, tag = "pause-logo",
                below = {
                    info.episode?.let {
                        Spacer(Modifier.height(12.dp))
                        Text(it, style = FoyarrType.Step, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
            ) {
                Text(
                    listOfNotNull(info.title, info.episode).joinToString(", "),
                    style = FoyarrType.ScreenTitle,
                    color = FoyarrColors.Text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            info.rating?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = FoyarrType.Body, color = FoyarrColors.TextSecondary)
            }
            info.overview?.let {
                Spacer(Modifier.height(14.dp))
                Text(it, style = FoyarrType.Body, color = FoyarrColors.TextSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            endsAt?.let {
                Spacer(Modifier.height(18.dp))
                Text(stringResource(R.string.pause_ends_at, it), style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.testTag("pause-ends-at"))
            }
        }
    }
}

private const val SLIDE_MS = 12_000L
private const val FADE_MS = 2_000
