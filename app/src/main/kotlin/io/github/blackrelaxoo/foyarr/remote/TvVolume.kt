package io.github.blackrelaxoo.foyarr.remote

import android.content.Context
import android.media.AudioManager
import io.github.blackrelaxoo.foyarr.core.data.remote.RemoteCommand
import io.github.blackrelaxoo.foyarr.core.player.SoundLevel
import kotlin.math.roundToInt

/** The TV's own volume. Many boxes leave it to the TV or the receiver; then there is nothing to change. */
class TvVolume(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)

    val changeable: Boolean get() = !audio.isVolumeFixed

    /** For the reports, so the slider in other apps stands where the TV is. */
    fun level(): SoundLevel {
        val max = audio.getStreamMaxVolume(STREAM)
        if (!changeable || max <= 0) return SoundLevel.UNKNOWN
        return SoundLevel((audio.getStreamVolume(STREAM) * 100f / max).roundToInt(), audio.isStreamMute(STREAM))
    }

    fun change(command: RemoteCommand.Volume) {
        if (!changeable) return
        when (command.change) {
            RemoteCommand.Volume.Change.UP -> adjust(AudioManager.ADJUST_RAISE)
            RemoteCommand.Volume.Change.DOWN -> adjust(AudioManager.ADJUST_LOWER)
            RemoteCommand.Volume.Change.MUTE -> adjust(AudioManager.ADJUST_MUTE)
            RemoteCommand.Volume.Change.UNMUTE -> adjust(AudioManager.ADJUST_UNMUTE)
            RemoteCommand.Volume.Change.TOGGLE_MUTE -> adjust(AudioManager.ADJUST_TOGGLE_MUTE)
            RemoteCommand.Volume.Change.SET -> {
                val percent = command.percent ?: return
                audio.setStreamVolume(STREAM, (percent * audio.getStreamMaxVolume(STREAM) / 100f).roundToInt(), AudioManager.FLAG_SHOW_UI)
            }
        }
    }

    private fun adjust(direction: Int) = audio.adjustStreamVolume(STREAM, direction, AudioManager.FLAG_SHOW_UI)

    private companion object {
        const val STREAM = AudioManager.STREAM_MUSIC
    }
}
