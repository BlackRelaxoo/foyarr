package io.github.blackrelaxoo.foyarr.core.player

import kotlinx.serialization.json.Json
import org.jellyfin.sdk.model.api.DeviceProfile

/**
 * "Report playback capabilities" (PARITY): a text document for the server's log folder with what
 * this TV decodes and the device profile Foyarr sends, so a server admin can see why something
 * was converted. Nothing personal: no server address, no user, no token.
 */
object PlaybackReport {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = false
    }

    fun text(about: String, caps: DeviceCapabilities, profile: DeviceProfile): String = buildString {
        appendLine("Foyarr playback capabilities")
        appendLine(about)
        appendLine()
        appendLine("Decoders and output: ${caps.summary()}")
        appendLine("Video range types: ${caps.rangeTypes.joinToString(", ")}")
        appendLine()
        appendLine("Device profile sent to the server:")
        append(json.encodeToString(DeviceProfile.serializer(), profile))
        appendLine()
    }
}
