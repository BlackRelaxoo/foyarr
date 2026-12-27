package io.github.blackrelaxoo.foyarr.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.core.data.settings.AdvancedPlayback
import io.github.blackrelaxoo.foyarr.core.player.SoundCheckEvent
import io.github.blackrelaxoo.foyarr.core.player.SoundCheckPlayer

/**
 * The sound check (IDEAS W8), from "Advanced playback": for each format the TV says it can send
 * to a receiver or soundbar, a short test sound goes out as a bitstream only, and the answer to
 * "Can you hear it?" sends the format to the receiver ("Yes") or has the server convert it ("No"). A device can report a format
 * its receiver does not play (DTS on some soundbars); this is how the person finds out.
 */
@Composable
fun SoundCheckScreen(
    advanced: AdvancedPlayback,
    /** The formats the TV reports for passthrough, before any override. */
    passthrough: Set<String>,
    /** Sound formats the TV has a decoder for. */
    decoders: Set<String> = emptySet(),
    player: SoundCheckPlayer,
    change: ((AdvancedPlayback) -> AdvancedPlayback) -> Unit,
    onBack: () -> Unit,
) {
    var testing by remember { mutableStateOf<String?>(null) }
    var event by remember { mutableStateOf<SoundCheckEvent?>(null) }
    var focus by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val formats = PASSTHROUGH_NAMES.filter { (format, _) -> format in passthrough }
    DisposableEffect(player) { onDispose { player.stop() } }

    fun play(format: String) {
        testing = format
        event = null
        player.play(format, "asset:///soundcheck/$format.mka") { event = it }
    }

    fun done(format: String, next: Boolean) {
        player.stop()
        testing = null
        val index = formats.indexOfFirst { it.first == format }
        val target = if (next) formats.getOrNull(index + 1)?.first ?: format else format
        focus = "soundcheck-$target" to (focus?.second ?: 0) + 1
    }

    SettingsList(
        title = stringResource(R.string.setting_sound_check),
        groups = listOf(
            SettingGroup(
                stringResource(if (formats.isEmpty()) R.string.sound_check_none else R.string.sound_check_intro),
                buildList {
                    formats.forEach { (format, name) ->
                        add(
                            SettingLine(
                                label = name,
                                value = soundRouteName(SoundRoute.of(advanced, format, decoders)),
                                tag = "soundcheck-$format",
                            ) { play(format) },
                        )
                    }
                    if (formats.isNotEmpty()) {
                        add(
                            SettingLine(
                                label = "Dolby Atmos",
                                value = null,
                                tag = "soundcheck-atmos",
                                description = stringResource(R.string.sound_check_atmos),
                            ) {},
                        )
                    }
                    if (advanced.stereo || advanced.nightMode) {
                        add(SettingLine(stringResource(R.string.sound_check_decoded), null, "soundcheck-decoded", stringResource(R.string.sound_check_decoded_text)) {})
                    }
                },
            ),
        ),
        onBack = onBack,
        focus = focus,
    )
    val format = testing ?: return
    val name = formats.firstOrNull { it.first == format }?.second ?: format
    // A format that cannot go out at all is decoded on the TV from now on, without asking.
    LaunchedEffect(format, event) {
        if (event == SoundCheckEvent.FAILED) change { it.with(format, SoundRoute.SERVER_CONVERTS) }
    }
    if (event == SoundCheckEvent.FAILED) {
        ItemMenu(
            title = stringResource(R.string.sound_check_failed, name),
            actions = listOf(MenuAction(stringResource(R.string.sound_check_ok), "soundcheck-ok") { done(format, next = true) }),
            onDismiss = { done(format, next = false) },
        )
    } else {
        ItemMenu(
            title = stringResource(R.string.sound_check_question, name),
            actions = listOf(
                MenuAction(stringResource(R.string.sound_check_yes), "soundcheck-yes") {
                    change { it.with(format, SoundRoute.RECEIVER) }
                    done(format, next = true)
                },
                MenuAction(stringResource(R.string.sound_check_no), "soundcheck-no") {
                    // Neither the receiver nor (reliably) the TV: the server converts just the sound.
                    change { it.with(format, SoundRoute.SERVER_CONVERTS) }
                    done(format, next = true)
                },
                MenuAction(stringResource(R.string.sound_check_again), "soundcheck-again", keepOpen = true) { play(format) },
            ),
            onDismiss = { done(format, next = false) },
        )
    }
}
