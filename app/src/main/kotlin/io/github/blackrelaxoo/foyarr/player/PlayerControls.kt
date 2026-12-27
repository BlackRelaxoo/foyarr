package io.github.blackrelaxoo.foyarr.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.keepFocusInside
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable

/** What "previous" and "next" in the control row mean here, and whether there is one. */
data class Steps(val kind: Kind, val previous: Boolean, val next: Boolean) {
    enum class Kind { EPISODE, CHAPTER }
}

/** The icons under the timeline, from left to right. */
enum class PlayerControl(val tag: String) {
    PLAY("control-play"), PREVIOUS("control-previous"), NEXT("control-next"), TRACKS("control-tracks"), EPISODES("control-episodes"), MORE("control-more"),
}

/**
 * The row of icons under the timeline, each with its name. The focused one is white. Only what
 * this title has is there; the first and last episode keep a dim icon the focus passes over.
 */
@Composable
fun ControlRow(
    playing: Boolean,
    steps: Steps?,
    episodes: Boolean,
    panels: Boolean,
    requesters: Map<PlayerControl, FocusRequester>,
    onFocus: (PlayerControl?) -> Unit,
    onClick: (PlayerControl) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.keepFocusInside().onFocusChanged { if (!it.hasFocus) onFocus(null) }.testTag("control-row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PlayerControl.entries.forEach { control ->
            val shown = when (control) {
                PlayerControl.PLAY -> true
                PlayerControl.PREVIOUS, PlayerControl.NEXT -> steps != null
                PlayerControl.EPISODES -> episodes && panels
                PlayerControl.TRACKS, PlayerControl.MORE -> panels
            }
            if (!shown) return@forEach
            val enabled = when (control) {
                PlayerControl.PREVIOUS -> steps?.previous == true
                PlayerControl.NEXT -> steps?.next == true
                else -> true
            }
            val chapter = steps?.kind == Steps.Kind.CHAPTER
            val label = when (control) {
                PlayerControl.PLAY -> if (playing) R.string.control_pause else R.string.control_play
                PlayerControl.PREVIOUS -> if (chapter) R.string.control_previous_chapter else R.string.control_previous_episode
                PlayerControl.NEXT -> if (chapter) R.string.control_next_chapter else R.string.control_next_episode
                PlayerControl.TRACKS -> R.string.control_tracks
                PlayerControl.EPISODES -> R.string.menu_episodes
                PlayerControl.MORE -> R.string.control_more
            }
            var focused by remember { mutableStateOf(false) }
            val color = if (focused) FoyarrColors.OnPrimaryButton else FoyarrColors.Text
            Row(
                Modifier
                    .focusRequester(requesters.getValue(control))
                    .onFocusChanged {
                        focused = it.isFocused
                        if (it.isFocused) onFocus(control)
                    }
                    .remoteClickable(enabled) { onClick(control) }
                    .height(CONTROL_HEIGHT)
                    .alpha(if (enabled) 1f else 0.35f)
                    .clip(RoundedCornerShape(CONTROL_HEIGHT / 2))
                    .background(if (focused) FoyarrColors.PrimaryButton else Color.Transparent)
                    .padding(horizontal = 12.dp)
                    .testTag(control.tag),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ControlIcon(control, playing, color)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(label), style = FoyarrType.Button, color = color, maxLines = 1)
            }
        }
    }
}

/** Foyarr's own icons on a 24×24 grid: filled shapes for playing, lines for what opens a panel. */
@Composable
private fun ControlIcon(control: PlayerControl, playing: Boolean, color: Color) {
    val filled = control == PlayerControl.PLAY || control == PlayerControl.PREVIOUS || control == PlayerControl.NEXT
    val lines = when (control) {
        PlayerControl.PLAY -> if (playing) "M6,4 H10 V20 H6 Z M14,4 H18 V20 H14 Z" else "M6,3.5 L20,12 L6,20.5 Z"
        PlayerControl.PREVIOUS -> "M4,5 H6.5 V19 H4 Z M20,5 V19 L8.5,12 Z"
        PlayerControl.NEXT -> "M17.5,5 H20 V19 H17.5 Z M4,5 L15.5,12 L4,19 Z"
        PlayerControl.TRACKS -> "M3,5 H21 V17.5 H12 L8,21 V17.5 H3 Z M7,9.5 H17 M7,13.2 H13"
        PlayerControl.EPISODES -> "M3,9 H21 V20.5 H3 Z M5.5,5.8 H18.5 M8,2.8 H16"
        PlayerControl.MORE -> "M5.4,12 H5.5 M12,12 H12.1 M18.6,12 H18.7"
    }
    val path = remember(lines) { PathParser().parsePathString(lines).toPath() }
    val state = if (control != PlayerControl.PLAY) Modifier else Modifier.testTag(if (playing) "state-playing" else "state-paused")
    Canvas(Modifier.size(17.dp).then(state)) {
        scale(size.minDimension / GRID, pivot = Offset.Zero) {
            val width = if (control == PlayerControl.MORE) 4f else 2f
            drawPath(path, color, style = if (filled) Fill else Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private const val GRID = 24f
private val CONTROL_HEIGHT = 36.dp

/** The bottom of whatever sits above the control bar while that shows: subtitles, buttons and cards. */
internal val ABOVE_CONTROLS = 200.dp
