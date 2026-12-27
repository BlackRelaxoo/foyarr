package io.github.blackrelaxoo.foyarr.profiles

import io.github.blackrelaxoo.foyarr.common.BackdropScrims
import io.github.blackrelaxoo.foyarr.common.LocalLook
import io.github.blackrelaxoo.foyarr.common.backdropStyle
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrMotion
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberAnimationsEnabled
import okhttp3.HttpUrl

/**
 * Name and one line under it, placed like docs/design/04: name cap height from 390 px, the line
 * at 518 px, both above the row title at 610 px.
 */
@Composable
fun ProfileHeader(title: String, subtitle: String?, modifier: Modifier = Modifier) {
    Column(modifier.padding(start = FoyarrDimens.SideMargin, top = 184.dp)) {
        Text(title, style = FoyarrType.ProfileName, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("header-title"))
        Spacer(Modifier.height(6.dp))
        Box(Modifier.height(22.dp)) {
            if (subtitle != null) {
                Text(subtitle, style = FoyarrType.RowTitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = FoyarrColors.TextSecondary, maxLines = 1, modifier = Modifier.widthIn(max = 640.dp).testTag("header-subtitle"))
            }
        }
    }
}

/**
 * The full-screen background: the image fades in over 450 ms when it changes, with a dark wash on
 * the left and at the bottom so the text stays readable. Black while nothing is loaded.
 */
@Composable
fun Backdrop(url: HttpUrl?, imageLoader: ImageLoader, modifier: Modifier = Modifier) {
    val animate = rememberAnimationsEnabled()
    val look = LocalLook.current
    Box(modifier.fillMaxSize().background(FoyarrColors.Background)) {
        Crossfade(
            targetState = url?.takeIf { look.shown }?.let(look::url),
            animationSpec = if (animate) tween(FoyarrMotion.BACKGROUND_CROSSFADE_MS, easing = FoyarrMotion.Standard) else snap(),
            label = "backdrop",
        ) { target ->
            if (target != null) {
                Box(Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = target.toString(),
                        imageLoader = imageLoader,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopEnd,
                        modifier = Modifier.fillMaxSize().backdropStyle(look).testTag("backdrop"),
                    )
                    BackdropScrims(look) {
                        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black, 0.55f to Color.Black.copy(alpha = 0.55f), 1f to Color.Transparent)))
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black)))
                    }
                }
            }
        }
    }
}

/** The small padlock after a locked profile's name. */
@Composable
fun LockIcon(modifier: Modifier = Modifier, size: Dp = 11.dp, color: Color = FoyarrColors.Text) {
    Canvas(modifier.size(width = size, height = size * 1.15f)) {
        val stroke = this.size.width * 0.14f
        val bodyTop = this.size.height * 0.45f
        drawRoundRect(color, topLeft = Offset(stroke / 2, bodyTop), size = Size(this.size.width - stroke, this.size.height - bodyTop - stroke / 2), cornerRadius = CornerRadius(stroke), style = Stroke(stroke))
        val shackle = this.size.width * 0.62f
        drawArc(
            color, startAngle = 180f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset((this.size.width - shackle) / 2, stroke / 2), size = Size(shackle, bodyTop * 1.3f), style = Stroke(stroke),
        )
    }
}

@Composable
fun remainingText(ms: Long): String {
    val minutes = ((ms + 59_999) / 60_000).toInt()
    return if (minutes >= 60) stringResource(R.string.duration_hours_minutes, minutes / 60, minutes % 60) else stringResource(R.string.duration_minutes, minutes)
}
