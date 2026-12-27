package io.github.blackrelaxoo.foyarr.player

import android.app.Activity
import android.os.Build
import kotlin.math.abs
import kotlin.math.roundToInt

/** A display mode of the TV: id, size and refresh rate. */
data class DisplayMode(val id: Int, val width: Int, val height: Int, val refreshRate: Float)

/**
 * Matches the TV's refresh rate to the film (setting, off by default): a mode of the same size whose
 * refresh rate is a whole multiple of the frame rate, the lowest such multiple first, so 23.976
 * fps plays at 23.976 Hz rather than 60 Hz with judder. With [video] ("let the TV scale"), the
 * smallest mode that holds the film's size is used instead of the current size, when there is one.
 */
object RefreshRate {
    fun pick(modes: List<DisplayMode>, current: DisplayMode, frameRate: Float, video: Pair<Int, Int>? = null): DisplayMode? {
        if (frameRate <= 1f) return null
        // The smallest size that holds the film (never larger than now), else the current size.
        val fitting = video?.let { (width, height) ->
            modes.filter { it.width >= width && it.height >= height && it.width <= current.width && it.height <= current.height }
                .sortedBy { it.width * it.height }
                .map { it.width to it.height }
                .distinct()
        }.orEmpty()
        return (fitting + (current.width to current.height)).firstNotNullOfOrNull { size -> best(modes, size, frameRate) }
    }

    private fun best(modes: List<DisplayMode>, size: Pair<Int, Int>, frameRate: Float): DisplayMode? = modes
        .filter { it.width == size.first && it.height == size.second }
        .mapNotNull { mode ->
            val multiple = (mode.refreshRate / frameRate).roundToInt()
            if (multiple < 1 || multiple > 4) return@mapNotNull null
            // Within 0.1 %: 23.976 and 24 are different rates and must not be mixed up.
            val error = abs(mode.refreshRate - frameRate * multiple) / (frameRate * multiple)
            if (error > 0.001f) null else mode to multiple
        }
        .minByOrNull { it.second }
        ?.first

    /** Switches [activity]'s window to the best mode for [frameRate]; returns true when it asked for a change. */
    fun apply(activity: Activity, frameRate: Float, video: Pair<Int, Int>? = null): Boolean {
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.display else @Suppress("DEPRECATION") activity.windowManager.defaultDisplay
        display ?: return false
        val modes = display.supportedModes.map { DisplayMode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
        val current = display.mode.let { DisplayMode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
        val best = pick(modes, current, frameRate, video) ?: return false
        if (best.id == current.id) return false
        val window = activity.window
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.id }
        return true
    }

    /** Back to the TV's own choice when playback ends. */
    fun reset(activity: Activity) {
        val window = activity.window
        if (window.attributes.preferredDisplayModeId != 0) window.attributes = window.attributes.apply { preferredDisplayModeId = 0 }
    }
}
