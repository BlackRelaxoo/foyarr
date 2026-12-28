package io.github.blackrelaxoo.foyarr.core.data.remote

import kotlinx.serialization.json.JsonObject
import org.jellyfin.sdk.model.api.GeneralCommandType

/** What the dashboard or another Jellyfin app asks this TV to do. */
sealed interface RemoteCommand {
    /** Play [itemIds] now, from [startIndex] on, the first one from [startMs]. */
    data class Play(
        val itemIds: List<String>,
        val startIndex: Int = 0,
        val startMs: Long = 0,
        val mediaSourceId: String? = null,
        val audioIndex: Int? = null,
        /** -1: no subtitles. */
        val subtitleIndex: Int? = null,
    ) : RemoteCommand

    /** [itemIds] after what plays now ([next]), or at the end of the queue. */
    data class Queue(val itemIds: List<String>, val next: Boolean) : RemoteCommand

    data object Pause : RemoteCommand
    data object Resume : RemoteCommand
    data object TogglePause : RemoteCommand
    data object Stop : RemoteCommand
    data object Next : RemoteCommand
    data object Previous : RemoteCommand
    data object Rewind : RemoteCommand
    data object FastForward : RemoteCommand
    data class Seek(val positionMs: Long) : RemoteCommand
    data class Audio(val index: Int) : RemoteCommand

    /** Null: subtitles off. */
    data class Subtitle(val index: Int?) : RemoteCommand
    data class Show(val itemId: String) : RemoteCommand
    data class TypeText(val text: String) : RemoteCommand

    /** "Send message": [timeoutMs] is null when the sender leaves it to the TV. */
    data class Message(val header: String?, val text: String, val timeoutMs: Long?) : RemoteCommand {
        /** Messages are private; they never reach a log. */
        override fun toString(): String = "Message(<redacted>)"
    }

    data class Volume(val change: Change, val percent: Int? = null) : RemoteCommand {
        enum class Change { UP, DOWN, SET, MUTE, UNMUTE, TOGGLE_MUTE }
    }

    companion object {
        /** The commands Foyarr handles; the volume only on a TV that lets apps change it. */
        fun supported(volume: Boolean): List<GeneralCommandType> = buildList {
            add(GeneralCommandType.PLAY)
            add(GeneralCommandType.PLAY_STATE)
            add(GeneralCommandType.PLAY_NEXT)
            add(GeneralCommandType.DISPLAY_MESSAGE)
            add(GeneralCommandType.DISPLAY_CONTENT)
            add(GeneralCommandType.SET_AUDIO_STREAM_INDEX)
            add(GeneralCommandType.SET_SUBTITLE_STREAM_INDEX)
            add(GeneralCommandType.SEND_STRING)
            if (volume) {
                add(GeneralCommandType.VOLUME_UP)
                add(GeneralCommandType.VOLUME_DOWN)
                add(GeneralCommandType.SET_VOLUME)
                add(GeneralCommandType.MUTE)
                add(GeneralCommandType.UNMUTE)
                add(GeneralCommandType.TOGGLE_MUTE)
            }
        }

        /** The command in [message]; null for every other message and for commands the app does not know. */
        fun of(message: ServerMessage): RemoteCommand? {
            val data = message.data as? JsonObject ?: return null
            return when (message.type) {
                "Play" -> play(data)
                "Playstate" -> playstate(data)
                "GeneralCommand" -> general(data.text("Name"), data["Arguments"] as? JsonObject ?: JsonObject(emptyMap()))
                else -> null
            }
        }

        private fun play(data: JsonObject): RemoteCommand? {
            val ids = data.ids("ItemIds")
            if (ids.isEmpty()) return null
            return when (data.text("PlayCommand")) {
                "PlayNext" -> Queue(ids, next = true)
                "PlayLast" -> Queue(ids, next = false)
                // The server puts a shuffle and an instant mix in order itself and sends "PlayNow".
                "PlayNow", "PlayShuffle", "PlayInstantMix", null -> Play(
                    itemIds = ids,
                    startIndex = (data.number("StartIndex") ?: 0).coerceIn(0, ids.lastIndex.toLong()).toInt(),
                    startMs = (data.number("StartPositionTicks") ?: 0).coerceAtLeast(0) / TICKS_PER_MS,
                    mediaSourceId = data.text("MediaSourceId")?.takeIf { it.isNotBlank() },
                    audioIndex = data.number("AudioStreamIndex")?.toInt()?.takeIf { it >= 0 },
                    subtitleIndex = data.number("SubtitleStreamIndex")?.toInt()?.coerceAtLeast(-1),
                )
                else -> null
            }
        }

        private fun playstate(data: JsonObject): RemoteCommand? = when (data.text("Command")) {
            "Stop" -> Stop
            "Pause" -> Pause
            "Unpause" -> Resume
            "PlayPause" -> TogglePause
            "NextTrack" -> Next
            "PreviousTrack" -> Previous
            "Rewind" -> Rewind
            "FastForward" -> FastForward
            "Seek" -> data.number("SeekPositionTicks")?.let { Seek(it.coerceAtLeast(0) / TICKS_PER_MS) }
            else -> null
        }

        private fun general(name: String?, arguments: JsonObject): RemoteCommand? = when (name) {
            "DisplayMessage" -> arguments.text("Text")?.trim()?.takeIf { it.isNotEmpty() }?.let { text ->
                Message(arguments.text("Header")?.trim()?.takeIf { it.isNotEmpty() }, text, arguments.number("TimeoutMs")?.takeIf { it > 0 })
            }
            "DisplayContent" -> arguments.id("ItemId")?.let(::Show)
            "SetAudioStreamIndex" -> arguments.number("Index")?.toInt()?.takeIf { it >= 0 }?.let(::Audio)
            "SetSubtitleStreamIndex" -> arguments.number("Index")?.toInt()?.let { index -> Subtitle(index.takeIf { it >= 0 }) }
            "SendString" -> arguments.text("String")?.takeIf { it.isNotBlank() }?.let(::TypeText)
            "VolumeUp" -> Volume(Volume.Change.UP)
            "VolumeDown" -> Volume(Volume.Change.DOWN)
            "SetVolume" -> arguments.number("Volume")?.let { Volume(Volume.Change.SET, it.coerceIn(0, 100).toInt()) }
            "Mute" -> Volume(Volume.Change.MUTE)
            "Unmute" -> Volume(Volume.Change.UNMUTE)
            "ToggleMute" -> Volume(Volume.Change.TOGGLE_MUTE)
            else -> null
        }

        private const val TICKS_PER_MS = 10_000L
    }
}
