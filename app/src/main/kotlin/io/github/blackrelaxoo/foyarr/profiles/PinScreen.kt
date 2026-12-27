package io.github.blackrelaxoo.foyarr.profiles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.profiles.PinCheck
import io.github.blackrelaxoo.foyarr.core.data.profiles.PinHasher
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.AlbertSans
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the PIN pad shows under the keys. */
private sealed interface PinMessage {
    data class Wrong(val triesBeforeLock: Int) : PinMessage
    data class Locked(val untilElapsed: Long) : PinMessage
    data object Mismatch : PinMessage
}

/**
 * The PIN pad (docs/design/06): digits 0-9 in one row, also the remote's number keys. Back deletes
 * the last digit, or leaves when there is none. With [choosing] it asks for a new PIN twice.
 */
@Composable
fun PinScreen(
    profile: Profile,
    choosing: Boolean,
    check: (String) -> PinCheck,
    onUnlocked: () -> Unit,
    onChosen: (String) -> Unit,
    onBack: () -> Unit,
    onForgot: (() -> Unit)? = null,
    /** Whose PIN is asked for, when it is not the profile's own. */
    hint: String? = null,
) {
    var digits by remember { mutableStateOf("") }
    var first by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<PinMessage?>(null) }
    var busy by remember { mutableStateOf(false) }
    var now by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val firstKey = remember { FocusRequester() }

    val locked = (message as? PinMessage.Locked)?.let { it.untilElapsed > android.os.SystemClock.elapsedRealtime() } == true

    fun submit(pin: String) {
        if (choosing) {
            val previous = first
            when {
                previous == null -> { first = pin; digits = ""; message = null }
                previous == pin -> onChosen(pin)
                else -> { first = null; digits = ""; message = PinMessage.Mismatch }
            }
            return
        }
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.Default) { check(pin) }
            busy = false
            digits = ""
            when (result) {
                PinCheck.Right -> onUnlocked()
                is PinCheck.Wrong -> message = if (result.lockedForMs > 0) {
                    PinMessage.Locked(android.os.SystemClock.elapsedRealtime() + result.lockedForMs)
                } else {
                    PinMessage.Wrong(result.triesBeforeLock)
                }
                is PinCheck.LockedOut -> message = PinMessage.Locked(android.os.SystemClock.elapsedRealtime() + result.remainingMs)
            }
        }
    }

    fun press(digit: Char) {
        if (busy || locked || digits.length >= 4) return
        digits += digit
        if (digits.length == 4 && PinHasher.isValidPin(digits)) submit(digits)
    }

    BackHandler {
        if (digits.isNotEmpty()) digits = digits.dropLast(1) else onBack()
    }

    // Counts the lockout down once a second.
    LaunchedEffect(message) {
        val until = (message as? PinMessage.Locked)?.untilElapsed ?: return@LaunchedEffect
        while (android.os.SystemClock.elapsedRealtime() < until) {
            delay(1_000)
            now++
        }
        now++
    }

    FocusFrameHost(
        Modifier.fillMaxSize().background(FoyarrColors.Background).onPreviewKeyEvent { event ->
            val digit = numberKey(event.key)
            if (digit != null && event.type == KeyEventType.KeyUp) press(digit)
            digit != null
        },
    ) {
        ProfileHeader(profile.name, if (choosing) null else hint ?: stringResource(R.string.profiles_locked))
        Row(
            Modifier.padding(start = FoyarrDimens.SideMargin, top = FoyarrDimens.RowTitleTop),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.5.dp),
        ) {
            val title = when {
                !choosing -> R.string.pin_enter
                first == null -> R.string.pin_choose
                else -> R.string.pin_confirm
            }
            Text(stringResource(title), style = FoyarrType.RowTitle, color = FoyarrColors.Text, modifier = Modifier.padding(end = 2.dp))
            repeat(4) { index ->
                val filled = index < digits.length
                Box(
                    Modifier.size(11.dp).clip(CircleShape)
                        .background(if (filled) LocalAccent.current else FoyarrColors.Background)
                        .border(1.5.dp, if (filled) LocalAccent.current else FoyarrColors.Text, CircleShape)
                        .testTag(if (filled) "dot-filled" else "dot-empty"),
                )
            }
        }
        Row(
            Modifier.padding(start = FoyarrDimens.SideMargin, top = FoyarrDimens.TilesTop),
            horizontalArrangement = Arrangement.spacedBy(FoyarrDimens.ProfileTileGap),
        ) {
            ('0'..'9').forEach { digit ->
                Box(
                    Modifier
                        .then(if (digit == '0') Modifier.focusRequester(firstKey) else Modifier)
                        .size(60.dp)
                        .focusFrame(FoyarrDimens.TileRadius)
                        .remoteClickable { press(digit) }
                        .clip(RoundedCornerShape(FoyarrDimens.TileRadius))
                        .background(FoyarrColors.PinKey)
                        .testTag("key-$digit"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(digit.toString(), style = KeyStyle, color = FoyarrColors.Text)
                }
            }
        }
        val text = when (val m = message) {
            is PinMessage.Wrong -> if (m.triesBeforeLock > 0) pluralStringResource(R.plurals.pin_wrong, m.triesBeforeLock, m.triesBeforeLock) else stringResource(R.string.pin_wrong_plain)
            is PinMessage.Locked -> {
                // Reads the ticker, so this is recomposed every second.
                val seconds = if (now >= 0) ((m.untilElapsed - android.os.SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0) else 0
                if (seconds > 0) stringResource(R.string.pin_locked, seconds.toInt()) else null
            }
            PinMessage.Mismatch -> stringResource(R.string.pin_mismatch)
            null -> null
        }
        if (text != null) {
            Text(text, style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.padding(start = FoyarrDimens.SideMargin, top = 418.dp).testTag("pin-message"))
        }
        if (!choosing && onForgot != null) {
            FoyarrButton(
                stringResource(R.string.pin_forgot),
                onForgot,
                primary = false,
                modifier = Modifier.padding(start = FoyarrDimens.SideMargin, top = 456.dp).testTag("pin-forgot"),
            )
        }
    }
    LaunchedEffect(Unit) { runCatching { firstKey.requestFocus() } }
}

private fun numberKey(key: Key): Char? = when (key) {
    Key.Zero, Key.NumPad0 -> '0'
    Key.One, Key.NumPad1 -> '1'
    Key.Two, Key.NumPad2 -> '2'
    Key.Three, Key.NumPad3 -> '3'
    Key.Four, Key.NumPad4 -> '4'
    Key.Five, Key.NumPad5 -> '5'
    Key.Six, Key.NumPad6 -> '6'
    Key.Seven, Key.NumPad7 -> '7'
    Key.Eight, Key.NumPad8 -> '8'
    Key.Nine, Key.NumPad9 -> '9'
    else -> null
}

private val KeyStyle = androidx.compose.ui.text.TextStyle(fontFamily = AlbertSans, fontWeight = FontWeight.Medium, fontSize = 24.sp, lineHeight = 28.sp)
