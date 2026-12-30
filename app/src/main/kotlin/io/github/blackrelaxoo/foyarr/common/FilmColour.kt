package io.github.blackrelaxoo.foyarr.common

import android.content.Context
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import coil3.ImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrMotion
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalReduceMotion
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberAnimationsEnabled
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The colour from the film (IDEAS D2): a very dark gradient in the main colour of a title's picture,
 * over the picture and its dark gradients, behind everything there is to read.
 *
 * It is laid over them, so a place is afterwards never brighter than before, or than the tint itself,
 * whichever is brighter. Text on the tint keeps more than 4.5:1 (`FilmColourTest`), so no text gets
 * harder to read than it was.
 */
@Composable
fun FilmColour(
    /** The picture's address; null: a title without one, which gets no colour. */
    url: String?,
    loader: ImageLoader,
    /** The picture is on the screen, so reading it again costs no request. */
    ready: Boolean,
    reduceMotion: Boolean = LocalReduceMotion.current,
) {
    if (!LocalLook.current.colour || LocalKids.current) return
    val context = LocalContext.current
    var target by remember { mutableStateOf(url?.let(FilmColours::known) ?: Color.Black) }
    // Until the next picture's colour is known, the last one stays: no blink of black in between.
    LaunchedEffect(url, ready) {
        target = when {
            url == null -> Color.Black
            else -> FilmColours.known(url) ?: if (ready) FilmColours.load(context, loader, url) else return@LaunchedEffect
        }
    }
    val animate = rememberAnimationsEnabled() && !reduceMotion
    val colour = animateColorAsState(target, if (animate) tween(FoyarrMotion.BACKGROUND_CROSSFADE_MS, easing = FoyarrMotion.Standard) else snap(), label = "film-colour")
    val shown = rememberUpdatedState(target)
    Box(
        Modifier
            .fillMaxSize()
            .testTag("film-colour")
            .semantics { this[FilmColourKey] = shown.value }
            // The colour is only read while drawing: a change draws this one layer again and nothing else.
            .drawWithCache {
                val now = colour.value
                val top = size.height * TOP
                val brush = Brush.verticalGradient(0f to now.copy(alpha = 0f), 0.55f to now.copy(alpha = 0.7f), 1f to now, startY = top, endY = size.height)
                onDrawBehind { if (now != Color.Black) drawRect(brush, topLeft = Offset(0f, top), size = Size(size.width, size.height - top)) }
            },
    )
}

/** For a page without a large picture, such as a grid: the colour of [item] once the focus rests on it. */
@Composable
fun FilmColour(item: MediaItem?, images: Images) {
    var rested by remember { mutableStateOf(item) }
    LaunchedEffect(item?.id, item) {
        if (item == null) return@LaunchedEffect
        if (rested != null) delay(FoyarrMotion.BACKGROUND_FOCUS_DELAY_MS)
        rested = item
    }
    val picture = rested?.let { it.backdrop ?: it.poster }
    FilmColour(picture?.let { images.url(it, Look.SOFT_WIDTH) }, images.loader, ready = true)
}

/** Where the colour begins, as a share of the height; above it is the picture. */
private const val TOP = 0.3f

/** For tests: the colour this page is going to. */
val FilmColourKey = SemanticsPropertyKey<Color>("FilmColour")

/** Works out the colours away from the main thread, once per picture. */
object FilmColours {
    private val known = LruCache<String, Color>(1_000)

    fun known(url: String): Color? = known.get(url)

    /** Black when the picture does not load or has no colour. */
    suspend fun load(context: Context, loader: ImageLoader, url: String): Color {
        known(url)?.let { return it }
        // Read small from the disk; the picture in the memory is large and often lives on the graphics chip.
        val request = ImageRequest.Builder(context).data(url).size(SMALL, SMALL).allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()
        // Not remembered when it did not load: the server may just be away.
        val result = loader.execute(request) as? SuccessResult ?: return Color.Black
        return withContext(Dispatchers.Default) {
            val colour = try {
                val bitmap = result.image.toBitmap()
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                tint(pixels)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                Color.Black
            }
            known.put(url, colour)
            colour
        }
    }

    private const val SMALL = 48
    private const val HUES = 24

    /** The brightest channel of a tint, about 38 of 255: dark enough for all text, light enough to see. */
    const val BRIGHTEST = 0.15f

    /** How colourful a tint may be: a poster's pure red would glow. */
    private const val COLOURFUL = 0.72f

    /** A picture with less colour than this on average is black and white, and stays black. */
    private const val GREY = 0.035f

    /**
     * The main colour of [pixels], very dark. Main is the hue that covers most, where strong colours
     * count more than pale ones and nearly black places hardly at all.
     */
    fun tint(pixels: IntArray): Color {
        val weight = FloatArray(HUES)
        val red = FloatArray(HUES)
        val green = FloatArray(HUES)
        val blue = FloatArray(HUES)
        for (pixel in pixels) {
            val r = (pixel shr 16 and 0xff) / 255f
            val g = (pixel shr 8 and 0xff) / 255f
            val b = (pixel and 0xff) / 255f
            val high = max(r, max(g, b))
            val chroma = high - min(r, min(g, b))
            if (chroma < 0.04f) continue
            val hue = when (high) {
                r -> ((g - b) / chroma + 6) % 6
                g -> (b - r) / chroma + 2
                else -> (r - g) / chroma + 4
            }
            val bin = (hue / 6 * HUES).toInt().coerceIn(0, HUES - 1)
            weight[bin] += chroma
            red[bin] += r * chroma
            green[bin] += g * chroma
            blue[bin] += b * chroma
        }
        if (weight.sum() < GREY * pixels.size) return Color.Black
        // With its neighbours, so that a colour on the edge of two hues is not split in half.
        fun near(values: FloatArray, bin: Int) = values[(bin + HUES - 1) % HUES] + values[bin] + values[(bin + 1) % HUES]
        val main = (0 until HUES).maxBy { near(weight, it) }
        return dark(near(red, main), near(green, main), near(blue, main))
    }

    private fun dark(r: Float, g: Float, b: Float): Color {
        val high = max(r, max(g, b))
        if (high <= 0f) return Color.Black
        val low = min(r, min(g, b))
        val saturation = (high - low) / high
        // Pale colours become a little stronger, or they would only look like grey.
        val wanted = min(COLOURFUL, max(saturation, 0.45f))
        fun channel(value: Float) = BRIGHTEST * (1 - (high - value) / (high - low).coerceAtLeast(0.0001f) * wanted)
        return if (abs(high - low) < 0.0001f) Color.Black else Color(channel(r), channel(g), channel(b))
    }
}
