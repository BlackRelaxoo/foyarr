package io.github.blackrelaxoo.foyarr.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text

/** OK on the remote, Enter on a keyboard. */
private val ActivationKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

/**
 * Makes an item focusable at all times (also before the first key press) and activates it with
 * OK, Enter or a tap. Unlike `clickable`, focus does not depend on touch mode. With [onLongClick],
 * holding OK (or the menu key, or a long tap) opens it instead, and releasing OK then does nothing.
 *
 * Only a press that started here counts: when holding OK opens a menu or a screen, the release
 * (and the repeats before it) reach that screen's first button, which must not act on them
 * (device test of 0.2.0-alpha.1: holding OK on a profile went straight to "Set PIN").
 */
fun Modifier.remoteClickable(enabled: Boolean = true, onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val press = remember { PressState() }
    this
        .semantics(mergeDescendants = true) {
            role = Role.Button
            if (enabled) {
                onClick { onClick(); true }
                if (onLongClick != null) onLongClick { onLongClick(); true }
            } else {
                disabled()
            }
        }
        .onFocusChanged { if (!it.isFocused) press.reset() }
        .onKeyEvent { event ->
            val activation = event.key in ActivationKeys
            val down = event.type == KeyEventType.KeyDown
            when {
                !enabled -> activation
                onLongClick != null && event.key == Key.Menu && event.type == KeyEventType.KeyUp -> { onLongClick(); true }
                activation && down && event.nativeKeyEvent.repeatCount == 0 -> {
                    press.down = true
                    press.held = false
                    true
                }
                activation && down -> {
                    if (onLongClick != null && press.down && !press.held) {
                        press.held = true
                        onLongClick()
                    }
                    true
                }
                activation && event.type == KeyEventType.KeyUp -> {
                    val click = press.down && !press.held
                    press.reset()
                    if (click) onClick()
                    true
                }
                else -> activation // swallow other activation events too, so they are not handled twice
            }
        }
        .remembersFocus()
        .focusable(enabled)
        .pointerInput(enabled) { if (enabled) detectTapGestures(onLongPress = onLongClick?.let { { _ -> it() } }) { onClick() } }
}

/** Whether OK went down on this item, and whether holding it already opened the long-press action. */
private class PressState {
    var down = false
    var held = false

    fun reset() {
        down = false
        held = false
    }
}

/** Primary (white) or secondary (grey) button from the spec: 76 px high, radius 8. */
@Composable
fun FoyarrButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(FoyarrDimens.ButtonRadius)
    val click by rememberUpdatedState(onClick)
    Box(
        modifier = modifier
            .height(FoyarrDimens.ButtonHeight)
            .focusFrame(FoyarrDimens.ButtonRadius)
            .remoteClickable(enabled) { click() }
            .clip(shape)
            .background(if (primary) FoyarrColors.PrimaryButton else FoyarrColors.SecondaryButton)
            .padding(horizontal = 19.dp),
        contentAlignment = Alignment.Center,
    ) {
        // A button is one line high; a long label (a server name) ends with "…" instead of wrapping.
        Text(
            text = text,
            style = FoyarrType.Button,
            color = if (primary) FoyarrColors.OnPrimaryButton else FoyarrColors.Text,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

