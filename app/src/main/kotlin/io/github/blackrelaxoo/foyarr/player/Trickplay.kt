package io.github.blackrelaxoo.foyarr.player

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.ImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.size.Size
import coil3.toBitmap
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.player.TrickplayFrame

/** The last few trickplay sheets. One takes 10 to 15 MB, so a long film's must not all stay in memory. */
class TrickplaySheets(private val load: suspend (url: String) -> ImageBitmap?) {
    private val kept = LinkedHashMap<String, ImageBitmap>(KEPT, 0.75f, true)

    fun kept(url: String): ImageBitmap? = kept[url]

    suspend fun get(url: String): ImageBitmap? = kept[url] ?: load(url)?.also {
        kept[url] = it
        while (kept.size > KEPT) kept.remove(kept.keys.first())
    }

    private companion object {
        const val KEPT = 3
    }
}

/** The preview picture at [frame] of the sheet at [url], which is loaded once. */
@Composable
fun TrickplayPreview(url: String, frame: TrickplayFrame, sheets: TrickplaySheets) {
    // Keyed: without it the state keeps the sheet before, and its pictures repeat on every later sheet.
    val sheet = key(url) {
        val loaded by produceState(sheets.kept(url)) { if (value == null) value = sheets.get(url) }
        loaded
    }
    TrickplayFrameView(sheet, frame)
}

@Composable
fun TrickplayFrameView(sheet: ImageBitmap?, frame: TrickplayFrame) {
    Canvas(
        Modifier
            .fillMaxWidth()
            .aspectRatio(frame.width.coerceAtLeast(1).toFloat() / frame.height.coerceAtLeast(1))
            .clip(RoundedCornerShape(6))
            .testTag("trickplay-frame"),
    ) {
        drawRect(FoyarrColors.PinKey)
        if (sheet != null) {
            val width = sheet.width / frame.columns
            val height = sheet.height / frame.rows
            drawImage(
                sheet,
                srcOffset = IntOffset(frame.column * width, frame.row * height),
                srcSize = IntSize(width, height),
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            )
        }
    }
}

/** Through the app's image loader: its sign-in and its disk cache, but not its memory, which is for posters. */
internal suspend fun loadSheet(context: Context, loader: ImageLoader, url: String): ImageBitmap? {
    val request = ImageRequest.Builder(context).data(url).size(Size.ORIGINAL).allowHardware(false)
        .bitmapConfig(Bitmap.Config.RGB_565).memoryCachePolicy(CachePolicy.DISABLED).build()
    return (loader.execute(request) as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
}
