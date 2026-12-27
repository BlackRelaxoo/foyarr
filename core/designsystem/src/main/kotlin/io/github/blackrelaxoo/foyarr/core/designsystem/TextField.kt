package io.github.blackrelaxoo.foyarr.core.designsystem

import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text

/**
 * Where text typed on a phone goes (IDEAS C1): into the field with the focus. Fields register
 * themselves while they have it.
 */
object PhoneText {
    private var field: ((String) -> Unit)? = null
    private var keyboard: BackClosesKeyboard? = null

    internal fun attach(field: (String) -> Unit, keyboard: BackClosesKeyboard) {
        this.field = field
        this.keyboard = keyboard
    }

    internal fun detach(field: (String) -> Unit) {
        if (this.field !== field) return
        this.field = null
        keyboard = null
    }

    /** Main thread. False when no text field has the focus. */
    fun type(text: String): Boolean = field?.let { it(text); true } ?: false

    /** Back on the phone, which no keyboard sees: true when it closed the TV's. Main thread. */
    fun closeKeyboard(): Boolean = keyboard?.close() ?: false
}

/**
 * A single-line text field for the remote: dark box, button height, the shared focus frame. The only
 * text field of the app, so that every one can be left on every TV:
 *
 * - Back closes the keyboard and the focus stays here; the next Back goes back ([BackClosesKeyboard]).
 * - The keyboard's own button ("Next", "Done", "Go") closes it, does [onImeAction], and the focus goes
 *   on to the next field, where the keyboard opens again, or to the next button.
 *
 * [goesOn] false: the focus stays, the screen decides itself where it goes (search).
 */
@Composable
fun FoyarrTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
    goesOn: Boolean = true,
    password: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val back = remember(view) { BackClosesKeyboard(view) }
    val leftEdge = LocalLeftEdge.current
    // The cursor is kept here, so Left at the very start can leave the field.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val change by rememberUpdatedState(onValueChange)
    val fromPhone = remember {
        { text: String ->
            field = TextFieldValue(text, TextRange(text.length))
            change(text)
        }
    }
    DisposableEffect(Unit) { onDispose { PhoneText.detach(fromPhone) } }
    val shown = if (field.text == value) field else TextFieldValue(value, TextRange(value.length))
    BasicTextField(
        value = shown,
        onValueChange = {
            val changed = it.text != value
            field = it
            if (changed) onValueChange(it.text)
        },
        singleLine = true,
        textStyle = FoyarrType.Step.copy(color = FoyarrColors.Text),
        cursorBrush = SolidColor(FoyarrColors.Text),
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType, imeAction = imeAction, autoCorrectEnabled = false),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardActions = leavingActions(
            // Hidden first: a text field that gets the focus next shows it again before it is gone.
            forward = {
                keyboard?.hide()
                onImeAction()
                if (goesOn) focusManager.moveFocus(FocusDirection.Next)
            },
            back = { keyboard?.hide() },
        ),
        modifier = modifier
            .height(FoyarrDimens.ButtonHeight)
            .onFocusChanged {
                back.mayOpen()
                if (it.isFocused) PhoneText.attach(fromPhone, back) else PhoneText.detach(fromPhone)
            }
            .onPreInterceptKeyBeforeSoftKeyboard { back.onKey(it.nativeKeyEvent) }
            .focusFrame(FoyarrDimens.ButtonRadius)
            .remembersFocus()
            // One line has no up and down: the D-pad leaves the field instead of getting stuck.
            .onPreviewKeyEvent { event ->
                if (event.key != Key.Back) back.mayOpen()
                if (event.key == Key.DirectionLeft && shown.selection == TextRange.Zero) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) leftEdge()
                    return@onPreviewKeyEvent true
                }
                val direction = when (event.key) {
                    Key.DirectionDown -> FocusDirection.Down
                    Key.DirectionUp -> FocusDirection.Up
                    else -> null
                } ?: return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(direction)
                true
            },
        decorationBox = { inner ->
            Box(
                Modifier.background(FoyarrColors.PinKey, RoundedCornerShape(FoyarrDimens.ButtonRadius)).padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty() && placeholder != null) Text(placeholder, style = FoyarrType.Step, color = FoyarrColors.TextMuted)
                inner()
            }
        },
    )
}

/**
 * Each action by its name, never `onAny`: that one also gets "Previous", which is Back on a Fire TV,
 * and it takes the place of what Compose does for "Next" and "Done". A keyboard may send another
 * action than the field asked for, so all but "Previous" mean the same.
 */
private fun leavingActions(forward: () -> Unit, back: () -> Unit) = KeyboardActions(
    onDone = { forward() },
    onGo = { forward() },
    onNext = { forward() },
    onSearch = { forward() },
    onSend = { forward() },
    onPrevious = { back() },
)
