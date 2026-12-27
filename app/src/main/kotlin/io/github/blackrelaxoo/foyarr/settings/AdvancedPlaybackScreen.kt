package io.github.blackrelaxoo.foyarr.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.settings.AdvancedPlayback
import io.github.blackrelaxoo.foyarr.core.data.settings.BufferSize
import io.github.blackrelaxoo.foyarr.core.player.HdrFormat
import java.util.Locale

/**
 * "Advanced playback" (PARITY): picture, sound and loading overrides for this TV. Everything is
 * automatic until changed; only what the TV reports is offered (HDR formats, bitstream formats).
 * Each line steps through its choices with OK, like the other settings.
 */
@Composable
fun AdvancedPlaybackScreen(
    advanced: AdvancedPlayback,
    /** What the TV reports, before any override: its HDR formats and bitstream formats. */
    hdr: Set<HdrFormat>,
    passthrough: Set<String>,
    /** Sound formats the TV has a decoder for (`MediaCodecList`); only these can be "TV decodes". */
    decoders: Set<String> = emptySet(),
    change: ((AdvancedPlayback) -> AdvancedPlayback) -> Unit,
    onBack: () -> Unit,
    /** Opens the sound check (W8); offered when the TV reports any bitstream format. */
    onSoundCheck: () -> Unit = {},
) {
    val on = stringResource(R.string.setting_on)
    val off = stringResource(R.string.setting_off)
    val automatic = stringResource(R.string.setting_automatic)
    val decodeOnly = advanced.stereo || advanced.nightMode
    SettingsList(
        title = stringResource(R.string.setting_advanced),
        groups = listOf(
            SettingGroup(
                stringResource(R.string.advanced_group_picture),
                buildList {
                    add(
                        SettingLine(
                            label = stringResource(R.string.advanced_resolution),
                            value = stringResource(if (advanced.tvScales) R.string.advanced_resolution_film else R.string.advanced_resolution_keep),
                            tag = "setting-tv-scales",
                            description = stringResource(R.string.advanced_resolution_text),
                        ) { change { it.copy(tvScales = !it.tvScales) } },
                    )
                    add(
                        SettingLine(
                            label = stringResource(R.string.advanced_start_delay),
                            value = if (advanced.startDelaySeconds == 0) off else stringResource(R.string.setting_seconds, advanced.startDelaySeconds),
                            tag = "setting-start-delay",
                            description = stringResource(R.string.advanced_start_delay_text),
                        ) { change { it.copy(startDelaySeconds = it.startDelaySeconds.nextOf(AdvancedPlayback.START_DELAYS)) } },
                    )
                    HdrFormat.entries.filter { it in hdr }.forEach { format ->
                        add(
                            SettingLine(
                                label = hdrName(format),
                                value = if (format.name in advanced.hdrOff) off else automatic,
                                tag = "setting-hdr-${format.name.lowercase()}",
                                description = stringResource(if (format == HdrFormat.DOLBY_VISION) R.string.advanced_dolby_vision_text else R.string.advanced_hdr_text),
                            ) { change { it.copy(hdrOff = it.hdrOff.toggle(format.name)) } },
                        )
                    }
                    add(
                        SettingLine(
                            label = stringResource(R.string.advanced_h264_level),
                            value = advanced.h264Level?.let { level -> String.format(Locale.ROOT, "%d.%d", level / 10, level % 10) } ?: automatic,
                            tag = "setting-h264-level",
                            description = stringResource(R.string.advanced_level_text),
                        ) { change { it.copy(h264Level = it.h264Level.nextOf(AdvancedPlayback.H264_LEVELS)) } },
                    )
                    add(
                        SettingLine(
                            label = stringResource(R.string.advanced_hevc_level),
                            value = advanced.hevcLevel?.let { level -> String.format(Locale.ROOT, "%d.%d", level / 30, level % 30 / 3) } ?: automatic,
                            tag = "setting-hevc-level",
                            description = stringResource(R.string.advanced_level_text),
                        ) { change { it.copy(hevcLevel = it.hevcLevel.nextOf(AdvancedPlayback.HEVC_LEVELS)) } },
                    )
                    add(
                        SettingLine(
                            label = stringResource(R.string.advanced_software),
                            value = if (advanced.softwareDecoders) on else off,
                            tag = "setting-software-decoders",
                            description = stringResource(R.string.advanced_software_text),
                        ) { change { it.copy(softwareDecoders = !it.softwareDecoders) } },
                    )
                },
            ),
            SettingGroup(
                stringResource(R.string.advanced_group_sound),
                buildList {
                    add(
                        SettingLine(
                            label = stringResource(R.string.advanced_audio_output),
                            value = stringResource(if (advanced.stereo) R.string.advanced_audio_stereo else R.string.advanced_audio_direct),
                            tag = "setting-audio-output",
                            description = stringResource(R.string.advanced_audio_output_text),
                        ) { change { it.copy(stereo = !it.stereo) } },
                    )
                    add(
                        SettingLine(
                            label = stringResource(R.string.advanced_night_mode),
                            value = if (advanced.nightMode) on else off,
                            tag = "setting-night-mode",
                            description = stringResource(R.string.advanced_night_mode_text),
                        ) { change { it.copy(nightMode = !it.nightMode) } },
                    )
                    if (passthrough.isNotEmpty()) {
                        add(
                            SettingLine(
                                label = stringResource(R.string.setting_sound_check),
                                value = null,
                                tag = "setting-sound-check",
                                description = stringResource(R.string.setting_sound_check_text),
                                onClick = onSoundCheck,
                            ),
                        )
                    }
                    PASSTHROUGH_NAMES.filter { (format, _) -> format in passthrough }.forEach { (format, name) ->
                        val route = SoundRoute.of(advanced, format, decoders)
                        add(
                            SettingLine(
                                label = name,
                                value = if (decodeOnly && route == SoundRoute.RECEIVER) off else soundRouteName(route),
                                tag = "setting-passthrough-$format",
                                description = stringResource(if (decodeOnly) R.string.advanced_passthrough_decoded else R.string.advanced_passthrough_text),
                            ) {
                                // From the current settings: the line's own value may be from an older frame.
                                change { it.with(format, SoundRoute.of(it, format, decoders).next(format in decoders)) }
                            },
                        )
                    }
                },
            ),
            SettingGroup(
                stringResource(R.string.advanced_group_loading),
                listOf(
                    SettingLine(
                        label = stringResource(R.string.advanced_buffer),
                        value = stringResource(
                            when (advanced.buffer) {
                                BufferSize.AUTO -> R.string.setting_automatic
                                BufferSize.LARGE -> R.string.advanced_buffer_large
                                BufferSize.VERY_LARGE -> R.string.advanced_buffer_very_large
                            },
                        ),
                        tag = "setting-buffer",
                        description = stringResource(R.string.advanced_buffer_text),
                    ) { change { it.copy(buffer = BufferSize.entries[(it.buffer.ordinal + 1) % BufferSize.entries.size]) } },
                    SettingLine(
                        label = stringResource(R.string.advanced_reset),
                        value = null,
                        tag = "setting-advanced-reset",
                        description = stringResource(R.string.advanced_reset_text),
                    ) { change { AdvancedPlayback() } },
                ),
            ),
        ),
        onBack = onBack,
    )
}

/**
 * Where a bitstream format goes: to the receiver as it is, decoded by the TV (only with a decoder
 * for it), or converted by the server because neither plays it ("No" in the sound check).
 */
internal enum class SoundRoute {
    RECEIVER, TV_DECODES, SERVER_CONVERTS;

    fun next(hasDecoder: Boolean): SoundRoute = when (this) {
        RECEIVER -> if (hasDecoder) TV_DECODES else SERVER_CONVERTS
        TV_DECODES -> SERVER_CONVERTS
        SERVER_CONVERTS -> RECEIVER
    }

    companion object {
        fun of(advanced: AdvancedPlayback, format: String, decoders: Set<String>): SoundRoute = when {
            format in advanced.serverConverts -> SERVER_CONVERTS
            // "TV decodes" without a decoder is treated as converted, as the device profile does.
            format in advanced.passthroughOff -> if (format in decoders) TV_DECODES else SERVER_CONVERTS
            else -> RECEIVER
        }
    }
}

internal fun AdvancedPlayback.with(format: String, route: SoundRoute): AdvancedPlayback = copy(
    passthroughOff = if (route == SoundRoute.TV_DECODES) passthroughOff + format else passthroughOff - format,
    serverConverts = if (route == SoundRoute.SERVER_CONVERTS) serverConverts + format else serverConverts - format,
)

@Composable
internal fun soundRouteName(route: SoundRoute): String = stringResource(
    when (route) {
        SoundRoute.RECEIVER -> R.string.sound_check_to_receiver
        SoundRoute.TV_DECODES -> R.string.sound_check_on_tv
        SoundRoute.SERVER_CONVERTS -> R.string.sound_check_server
    },
)

internal val PASSTHROUGH_NAMES = listOf("ac3" to "Dolby Digital", "eac3" to "Dolby Digital Plus", "dts" to "DTS", "truehd" to "Dolby TrueHD")

private fun Set<String>.toggle(value: String) = if (value in this) this - value else this + value

private fun <T> T.nextOf(choices: List<T>): T = choices[(choices.indexOf(this) + 1) % choices.size]

private fun hdrName(format: HdrFormat) = when (format) {
    HdrFormat.HDR10 -> "HDR10"
    HdrFormat.HDR10_PLUS -> "HDR10+"
    HdrFormat.HLG -> "HLG"
    HdrFormat.DOLBY_VISION -> "Dolby Vision"
}
