package io.github.blackrelaxoo.foyarr.rail

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser

/** Foyarr's own line icons on a 24×24 grid, drawn as strokes, so no icon library is needed. */
private fun RailEntry.lines(): String = when (this) {
    RailEntry.HOME -> "M3.5,11.5 L12,4 L20.5,11.5 M6,9.5 V20 H18 V9.5 M10,20 V14.5 H14 V20"
    RailEntry.FILMS -> "M3.5,5 H20.5 V19 H3.5 Z M8,5 V19 M16,5 V19 M3.5,9.7 H8 M3.5,14.3 H8 M16,9.7 H20.5 M16,14.3 H20.5"
    RailEntry.SERIES -> "M3,5 H21 V16.5 H3 Z M8,20 H16"
    RailEntry.LIVE_TV -> "M3,8 H21 V20 H3 Z M8,3.5 L12,8 L16,3.5"
    RailEntry.MUSIC -> "M9,17.5 V5 L19.5,3 V15.5 M9,17.5 A2.8,2.5 0 1,1 3.4,17.5 A2.8,2.5 0 1,1 9,17.5 M19.5,15.5 A2.8,2.5 0 1,1 13.9,15.5 A2.8,2.5 0 1,1 19.5,15.5"
    RailEntry.PHOTOS -> "M3,4.5 H21 V19.5 H3 Z M3,16 L8.5,10.5 L13,15 L16,12 L21,17 M17.2,8.3 A1.4,1.4 0 1,1 14.4,8.3 A1.4,1.4 0 1,1 17.2,8.3"
    RailEntry.MY_LIST -> "M6.5,4 H17.5 V20 L12,15.8 L6.5,20 Z"
    RailEntry.MY_MEDIA -> "M3,5.5 H9.5 L11.5,8 H21 V19 H3 Z"
    RailEntry.SEARCH -> "M16.7,10.5 A6.2,6.2 0 1,1 4.3,10.5 A6.2,6.2 0 1,1 16.7,10.5 M15.1,15.1 L20.5,20.5"
    RailEntry.UPDATE -> "M12,3.5 V15 M7,10.3 L12,15.3 L17,10.3 M4,20 H20"
    RailEntry.TOGETHER -> "M12.4,8.2 A3.2,3.2 0 1,1 6,8.2 A3.2,3.2 0 1,1 12.4,8.2 M3,19.5 C3,15.5 5.8,13.8 9.2,13.8 C12.6,13.8 15.4,15.5 15.4,19.5 M15.2,5.2 A3.2,3.2 0 0,1 15.2,11.2 M17.6,14.3 C19.8,15 21,16.8 21,19.5"
    RailEntry.SETTINGS, RailEntry.PROFILE -> ""
}

@Composable
internal fun RailIcon(entry: RailEntry, color: Color, modifier: Modifier) {
    val path = remember(entry) { PathParser().parsePathString(entry.lines()).toPath() }
    Canvas(modifier) {
        scale(size.minDimension / GRID, pivot = Offset.Zero) {
            drawPath(path, color, style = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private const val GRID = 24f

/** A cog wheel: eight teeth around a ring. */
@Composable
internal fun Gear(color: Color, modifier: Modifier) {
    // Off screen, so the hole in the middle shows what is behind the wheel, not a black dot.
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val outer = size.minDimension / 2
        val ring = outer * 0.68f
        val tooth = Size(outer * 0.36f, outer * 0.42f)
        repeat(8) { index ->
            rotate(index * 45f) {
                drawRoundRect(color, topLeft = Offset(center.x - tooth.width / 2, center.y - outer), size = tooth, cornerRadius = CornerRadius(tooth.width * 0.2f))
            }
        }
        drawCircle(color, radius = ring)
        drawCircle(Color.Black, radius = ring * 0.45f, blendMode = BlendMode.Clear)
    }
}
