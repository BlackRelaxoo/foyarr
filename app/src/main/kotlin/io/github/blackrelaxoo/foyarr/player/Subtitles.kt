package io.github.blackrelaxoo.foyarr.player

import android.graphics.Typeface
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleBackground
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleEdge
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleSize
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleStyle
import kotlin.math.roundToInt

/**
 * Draws subtitles in the person's style: text cues at the chosen size, colour, edge, background
 * and height; picture cues (PGS, DVD) where the film puts them. Text placed at the top by the film
 * (signs, songs in ASS) stays at the top.
 */
@Composable
fun Subtitles(cues: List<Cue>, style: SubtitleStyle, modifier: Modifier = Modifier, raised: Boolean = false, above: Dp = 150.dp) {
    // Beside a narrow panel the lines stay readable, for example while their style is changed.
    val panel = LocalPanelWidth.current.value.takeIf { it <= NARROW_PANEL } ?: 0.dp
    BoxWithConstraints(modifier.fillMaxSize().padding(end = panel).testTag("subtitles")) {
        val height = maxHeight
        val width = maxWidth
        val pictures = cues.filter { it.bitmap != null }
        val texts = cues.filter { it.bitmap == null && !it.text.isNullOrBlank() }
        pictures.forEach { PictureCue(it, width, height) }
        val (top, bottom) = texts.partition { it.lineType == Cue.LINE_TYPE_FRACTION && it.line != Cue.DIMEN_UNSET && it.line < 0.4f }
        if (top.isNotEmpty()) {
            CueColumn(top, style, height, Modifier.align(Alignment.TopCenter).padding(top = height * 0.06f))
        }
        // Above the control bar while it shows, so the two never overlap.
        val lift by animateDpAsState(if (raised) maxOf(height * (style.bottomPercent / 100f), above) else height * (style.bottomPercent / 100f), label = "subtitle-lift")
        if (bottom.isNotEmpty()) {
            CueColumn(bottom, style, height, Modifier.align(Alignment.BottomCenter).padding(bottom = lift))
        }
    }
}

/** A sample line in [style], for the settings preview. */
@OptIn(UnstableApi::class)
@Composable
fun SubtitleSample(text: String, style: SubtitleStyle, height: Dp, modifier: Modifier = Modifier) {
    val cues = remember(text) { listOf(Cue.Builder().setText(text).build()) }
    Box(modifier) { CueColumn(cues, style, height, Modifier.align(Alignment.BottomCenter).padding(bottom = height * (style.bottomPercent / 100f))) }
}

@Composable
private fun CueColumn(cues: List<Cue>, style: SubtitleStyle, screenHeight: Dp, modifier: Modifier) {
    val density = LocalDensity.current
    val fontSize = with(density) { (screenHeight * sizeFraction(style.size)).toSp() }
    val color = Color(style.color.toInt())
    val base = TextStyle(
        fontSize = fontSize,
        lineHeight = fontSize * 1.18f,
        fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Medium,
        textAlign = TextAlign.Center,
        shadow = if (style.edge == SubtitleEdge.DROP_SHADOW) Shadow(Color.Black.copy(alpha = 0.9f), androidx.compose.ui.geometry.Offset(2f, 3f), 6f) else null,
    )
    val box = when (style.background) {
        SubtitleBackground.NONE -> Color.Transparent
        SubtitleBackground.TRANSLUCENT -> Color.Black.copy(alpha = 0.5f)
        SubtitleBackground.SOLID -> Color.Black.copy(alpha = 0.88f)
    }
    Column(modifier.fillMaxWidth(0.84f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        cues.forEach { cue ->
            val text = remember(cue) { annotated(cue.text ?: "") }
            Box(Modifier.background(box, RoundedCornerShape(4.dp)).padding(horizontal = if (box == Color.Transparent) 0.dp else 8.dp, vertical = 1.dp)) {
                if (style.edge == SubtitleEdge.OUTLINE) {
                    Text(text, style = base.copy(color = Color.Black, shadow = null, drawStyle = Stroke(width = with(density) { fontSize.toPx() } * 0.14f, join = StrokeJoin.Round)))
                }
                Text(text, style = base.copy(color = color), modifier = Modifier.testTag("subtitle-line"))
            }
        }
    }
}

/** A picture subtitle at the place and size the film gives, in fractions of the picture. */
@Composable
private fun PictureCue(cue: Cue, width: Dp, height: Dp) {
    val bitmap = cue.bitmap ?: return
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val w = if (cue.size != Cue.DIMEN_UNSET) width * cue.size else width * 0.5f
    val h = if (cue.bitmapHeight != Cue.DIMEN_UNSET) height * cue.bitmapHeight else w * (bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1))
    var x = if (cue.position != Cue.DIMEN_UNSET) width * cue.position else (width - w) / 2
    var y = if (cue.line != Cue.DIMEN_UNSET && cue.lineType == Cue.LINE_TYPE_FRACTION) height * cue.line else height * 0.85f - h
    if (cue.positionAnchor == Cue.ANCHOR_TYPE_MIDDLE) x -= w / 2 else if (cue.positionAnchor == Cue.ANCHOR_TYPE_END) x -= w
    if (cue.lineAnchor == Cue.ANCHOR_TYPE_MIDDLE) y -= h / 2 else if (cue.lineAnchor == Cue.ANCHOR_TYPE_END) y -= h
    val density = LocalDensity.current
    Image(
        image,
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier = Modifier
            .offset { with(density) { IntOffset(x.toPx().roundToInt(), y.toPx().roundToInt()) } }
            .size(w, h)
            .testTag("subtitle-picture"),
    )
}

private fun sizeFraction(size: SubtitleSize): Float = when (size) {
    SubtitleSize.SMALL -> 0.042f
    SubtitleSize.MEDIUM -> 0.053f
    SubtitleSize.LARGE -> 0.066f
    SubtitleSize.EXTRA_LARGE -> 0.082f
}

/** Keeps italic, bold and underline from the file; colours and fonts come from the person's style. */
private fun annotated(text: CharSequence): AnnotatedString {
    if (text !is Spanned) return AnnotatedString(text.toString())
    return buildAnnotatedString {
        append(text.toString())
        text.getSpans(0, text.length, Any::class.java).forEach { span ->
            val start = text.getSpanStart(span)
            val end = text.getSpanEnd(span)
            when (span) {
                is StyleSpan -> addStyle(
                    SpanStyle(
                        fontStyle = if (span.style and Typeface.ITALIC != 0) FontStyle.Italic else null,
                        fontWeight = if (span.style and Typeface.BOLD != 0) FontWeight.Bold else null,
                    ),
                    start,
                    end,
                )
                is UnderlineSpan -> addStyle(SpanStyle(textDecoration = TextDecoration.Underline), start, end)
            }
        }
    }
}

private val NARROW_PANEL = 400.dp
