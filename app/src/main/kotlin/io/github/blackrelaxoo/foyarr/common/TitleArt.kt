package io.github.blackrelaxoo.foyarr.common

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.asImage
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Where a title's logo stands, and how large it may get there (IDEAS D1). */
class LogoRoom(private val width: Dp, private val height: Dp, private val area: Float) {
    /** What to ask the server for, in pixels. */
    fun request(density: Density): IntSize = with(density) { IntSize(width.roundToPx(), height.roundToPx()) }

    /**
     * The size for a logo [aspect] times as wide as high: every logo covers about the same area, so a
     * long line of small letters and a tall emblem look equally large, within the room there is.
     */
    fun fit(aspect: Float): DpSize {
        val height = min(sqrt(area / aspect), min(height.value, width.value / aspect))
        return DpSize((height * aspect).dp, height.dp)
    }

    companion object {
        /** On the large picture of Home and on the details page. */
        val Large = LogoRoom(350.dp, 104.dp, 17_000f)

        /** The pause screen and the screensaver. */
        val Calm = LogoRoom(320.dp, 110.dp, 15_000f)

        /** On a small card. */
        val Card = LogoRoom(180.dp, 48.dp, 4_800f)
    }
}

/**
 * A film's or series' title: its logo from Jellyfin, or [text] when there is none, when it does not
 * load, or when it could not be read on a dark picture. A screen reader always hears [title]. [below]
 * only follows a logo: what [text] says besides the title.
 */
@Composable
fun TitleArt(title: String, url: String?, loader: ImageLoader?, room: LogoRoom, modifier: Modifier = Modifier, tag: String = "title-logo", below: @Composable () -> Unit = {}, text: @Composable () -> Unit) {
    val context = LocalContext.current
    var art by remember(url) { mutableStateOf(if (url == null || loader == null) Art.Written else Logos.known(loader, url)) }
    // A slow server: the title is written meanwhile, instead of nothing.
    var late by remember(url) { mutableStateOf(false) }
    if (art == null && url != null && loader != null) {
        LaunchedEffect(url, loader) { art = Logos.load(context, loader, url) }
        LaunchedEffect(url) {
            delay(WAIT_MS)
            late = true
        }
    }
    when (val shown = art) {
        is Art.Drawn -> {
            LogoPicture(shown.logo, room, modifier.testTag(tag).semantics { contentDescription = title })
            below()
        }
        Art.Written -> text()
        null -> if (late) text() else Box(modifier.size(room.fit(5f)).semantics { contentDescription = title })
    }
}

private const val WAIT_MS = 700L

@Composable
private fun LogoPicture(logo: ImageBitmap, room: LogoRoom, modifier: Modifier) {
    // The bitmap is larger than the logo by the soft shadow around it, which takes no room.
    val inner = remember(logo) { LogoRules.inner(IntSize(logo.width, logo.height)) }
    val size = room.fit(inner.width.toFloat() / inner.height)
    // Some air below, as a line of text has.
    Canvas(modifier.padding(bottom = 6.dp).size(size)) {
        val scale = this.size.height / inner.height
        val width = (logo.width * scale).roundToInt()
        val height = (logo.height * scale).roundToInt()
        drawImage(
            logo,
            dstOffset = IntOffset(((this.size.width - width) / 2).roundToInt(), ((this.size.height - height) / 2).roundToInt()),
            dstSize = IntSize(width, height),
            filterQuality = FilterQuality.Medium,
        )
    }
}

/** What stands for a title: its logo, or the written title. */
sealed interface Art {
    class Drawn(val logo: ImageBitmap) : Art
    data object Written : Art
}

/** Loads logos, checks them once and keeps them ready. */
object Logos {
    /** Addresses without a usable logo, so that nobody waits for them a second time. */
    private val refused = LruCache<String, Boolean>(500)

    /** Known without waiting, or null. */
    fun known(loader: ImageLoader, url: String): Art? = when {
        refused.get(url) != null -> Art.Written
        else -> (loader.memoryCache?.get(key(url))?.image?.toBitmap())?.let { Art.Drawn(it.asImageBitmap()) }
    }

    suspend fun load(context: Context, loader: ImageLoader, url: String): Art {
        known(loader, url)?.let { return it }
        // The unprepared picture stays out of the memory; the prepared one goes in below.
        val request = ImageRequest.Builder(context).data(url).size(Size.ORIGINAL).allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()
        // Not remembered as refused when it did not load: the server may just be away.
        val result = loader.execute(request) as? SuccessResult ?: return Art.Written
        return withContext(Dispatchers.Default) {
            val ready = try {
                LogoRules.prepare(result.image.toBitmap())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null // a picture this device cannot work with, or no memory for it
            }
            if (ready == null) {
                refused.put(url, true)
                Art.Written
            } else {
                loader.memoryCache?.set(key(url), MemoryCache.Value(ready.asImage()))
                Art.Drawn(ready.asImageBitmap())
            }
        }
    }

    private fun key(url: String) = MemoryCache.Key("$url#logo")
}

/** The address of [ref] as a logo for [room]. */
fun Images.logo(ref: ImageRef?, room: LogoRoom, density: Density): String? = ref?.let { room.request(density).let { size -> url(it, size.width, size.height) } }

/** What makes a logo usable on Foyarr's dark pictures. Works on pixels only. */
object LogoRules {
    /** Room for the shadow on every side, as a share of the logo's height. */
    private const val SHADOW = 0.2f
    private const val VISIBLE = 40

    /** Against black: the page's dark gradient and the logo's own shadow lie behind it. */
    private const val CONTRAST = 3f

    /** So much of the logo, and of its width, has to stand out: thin letters on a black plate do, black ones with a red star do not. */
    private const val SHARE = 0.12f
    private const val SPREAD = 0.6f
    private const val STRIPS = 20

    /**
     * Cuts off the transparent edge and puts a soft dark shadow behind the logo, for a bright place
     * of the picture. Null when it cannot be read on a dark background (many logos are black, made for paper).
     */
    fun prepare(source: Bitmap): Bitmap? {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height).also { source.getPixels(it, 0, width, 0, 0, width, height) }
        var left = width
        var right = -1
        var top = height
        var bottom = -1
        for (y in 0 until height) for (x in 0 until width) {
            if (pixels[y * width + x] ushr 24 >= VISIBLE) {
                left = min(left, x); right = max(right, x); top = min(top, y); bottom = max(bottom, y)
            }
        }
        val w = right - left + 1
        val h = bottom - top + 1
        // Nothing to see, or a line.
        if (w < 8 || h < 8) return null
        if (!readable(w, h) { x, y -> pixels[(top + y) * width + left + x] }) return null
        return withShadow(w, h) { x, y -> pixels[(top + y) * width + left + x] }
    }

    /** The size of the logo itself in a bitmap made by [prepare]. */
    fun inner(whole: IntSize): IntSize {
        val height = (whole.height / (1 + 2 * SHADOW)).roundToInt().coerceAtLeast(1)
        return IntSize((whole.width - (whole.height - height)).coerceAtLeast(1), height)
    }

    fun readable(width: Int, height: Int, pixel: (Int, Int) -> Int): Boolean {
        var seen = 0f
        var bright = 0f
        // Strips of the width, wide enough that the gap between two letters does not count.
        val any = BooleanArray(STRIPS)
        val stands = BooleanArray(STRIPS)
        val step = max(1, height / 64)
        for (x in 0 until width step max(1, width / 256)) {
            val strip = x * STRIPS / width
            for (y in 0 until height step step) {
                val color = pixel(x, y)
                val alpha = color ushr 24
                if (alpha < VISIBLE) continue
                any[strip] = true
                seen += alpha
                // A half transparent pixel is darker by as much.
                if ((luminance(color, alpha) + 0.05f) / 0.05f >= CONTRAST) {
                    bright += alpha
                    stands[strip] = true
                }
            }
        }
        return seen > 0 && bright / seen >= SHARE && stands.count { it } >= any.count { it } * SPREAD
    }

    /** As the screen shows it on black: colours are mixed before they are made linear. */
    private fun luminance(color: Int, alpha: Int): Float {
        fun linear(channel: Int): Float = LINEAR[(channel and 0xff) * alpha / 255]
        return 0.2126f * linear(color shr 16) + 0.7152f * linear(color shr 8) + 0.0722f * linear(color)
    }

    private val LINEAR = FloatArray(256) {
        val value = it / 255f
        if (value <= 0.04045f) value / 12.92f else Math.pow((value + 0.055) / 1.055, 2.4).toFloat()
    }

    /** The shadow is worked out small and drawn large, which also makes it soft. */
    private fun withShadow(w: Int, h: Int, pixel: (Int, Int) -> Int): Bitmap {
        val pad = (h * SHADOW).roundToInt()
        val outWidth = w + 2 * pad
        val outHeight = h + 2 * pad
        val cell = max(1, h / 32)
        val columns = (outWidth + cell - 1) / cell
        val rows = (outHeight + cell - 1) / cell
        var mask = FloatArray(columns * rows)
        for (y in 0 until h) for (x in 0 until w) {
            val index = (y + pad) / cell * columns + (x + pad) / cell
            mask[index] = mask[index] + (pixel(x, y) ushr 24)
        }
        for (i in mask.indices) mask[i] /= 255f * cell * cell
        repeat(3) { mask = blur(mask, columns, rows) }
        val small = Bitmap.createBitmap(IntArray(mask.size) { (min(1f, mask[it] * STRENGTH) * DARK * 255).roundToInt() shl 24 }, columns, rows, Bitmap.Config.ARGB_8888)
        val out = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        val smooth = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(small, null, android.graphics.RectF(0f, 0f, (columns * cell).toFloat(), (rows * cell).toFloat()), smooth)
        val letters = IntArray(w * h) { pixel(it % w, it / w) }
        canvas.drawBitmap(Bitmap.createBitmap(letters, w, h, Bitmap.Config.ARGB_8888), pad.toFloat(), pad.toFloat(), null)
        return out
    }

    private const val STRENGTH = 5f
    private const val DARK = 0.78f

    /** A box of 5 × 5 cells, first along, then down. */
    private fun blur(mask: FloatArray, columns: Int, rows: Int): FloatArray {
        val across = FloatArray(mask.size)
        for (y in 0 until rows) for (x in 0 until columns) {
            var sum = 0f
            for (d in -2..2) if (x + d in 0 until columns) sum += mask[y * columns + x + d]
            across[y * columns + x] = sum / 5
        }
        val down = FloatArray(mask.size)
        for (y in 0 until rows) for (x in 0 until columns) {
            var sum = 0f
            for (d in -2..2) if (y + d in 0 until rows) sum += across[(y + d) * columns + x]
            down[y * columns + x] = sum / 5
        }
        return down
    }
}
