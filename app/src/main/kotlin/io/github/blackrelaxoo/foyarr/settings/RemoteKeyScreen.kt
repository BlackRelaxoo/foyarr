package io.github.blackrelaxoo.foyarr.settings

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import io.github.blackrelaxoo.foyarr.rail.BlockRail
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType

/** Remote keys and what they are called; keys the app needs for moving around cannot be given away. */
object RemoteKeys {
    /** Arrows, OK, Back, Home, Menu, Info, play and pause, seeking, volume and power. */
    private val RESERVED = setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_POWER,
        KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_SETTINGS, KeyEvent.KEYCODE_TV_POWER,
    )

    fun allowed(keyCode: Int): Boolean = keyCode != KeyEvent.KEYCODE_UNKNOWN && keyCode !in RESERVED

    /** The string for keys with a well-known name, null for the rest. */
    private fun known(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_PROG_RED -> R.string.key_red
        KeyEvent.KEYCODE_PROG_GREEN -> R.string.key_green
        KeyEvent.KEYCODE_PROG_YELLOW -> R.string.key_yellow
        KeyEvent.KEYCODE_PROG_BLUE -> R.string.key_blue
        KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> R.string.key_audio_track
        KeyEvent.KEYCODE_CAPTIONS -> R.string.key_captions
        KeyEvent.KEYCODE_MEDIA_NEXT -> R.string.key_next_track
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> R.string.key_previous_track
        else -> null
    }

    /** "Captions", "Red", "Audio track", else Android's own name ("Button 1"). */
    @Composable
    fun name(keyCode: Int): String = known(keyCode)?.let { stringResource(it) }
        ?: KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
}

/**
 * Assign a remote button: the next button pressed is taken, unless the app needs it for moving
 * around. OK on "No button" removes the assignment; Back leaves without a change.
 */
@Composable
fun RemoteKeyScreen(title: String, current: Int?, onChosen: (Int?) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    BlockRail()
    val button = remember { FocusRequester() }
    FocusFrameHost(
        Modifier
            .fillMaxSize()
            .background(FoyarrColors.Background)
            .onPreviewKeyEvent { event ->
                val code = event.nativeKeyEvent.keyCode
                if (!RemoteKeys.allowed(code)) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyUp) onChosen(code)
                true
            }
            .testTag("remote-key"),
    ) {
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = FoyarrDimens.SideMargin)) {
            Text(title, style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.remote_key_text),
                style = FoyarrType.Step,
                color = FoyarrColors.TextSecondary,
                modifier = Modifier.widthIn(max = 640.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                current?.let { stringResource(R.string.remote_key_current, RemoteKeys.name(it)) } ?: stringResource(R.string.remote_key_none_now),
                style = FoyarrType.Body,
                color = FoyarrColors.TextMuted,
                modifier = Modifier.testTag("remote-key-current"),
            )
            Spacer(Modifier.height(24.dp))
            FoyarrButton(stringResource(R.string.remote_key_clear), { onChosen(null) }, Modifier.focusRequester(button).testTag("remote-key-clear"))
        }
    }
    LaunchedEffect(Unit) { runCatching { button.requestFocus() } }
}
