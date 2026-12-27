package io.github.blackrelaxoo.foyarr.common

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The server in use does not answer (IDEAS I3): its name, when it was online last, "Try again" and,
 * where a Wake-on-LAN address is saved, "Wake the server". Never a raw error. The app keeps
 * asking by itself every 15 s, so the buttons are a shortcut.
 */
@Composable
fun ServerStatusBar(
    serverName: String,
    lastOnlineAt: Long,
    canWake: Boolean,
    onRetry: () -> Unit,
    onWake: suspend () -> Boolean,
    modifier: Modifier = Modifier,
    clock: () -> Long = System::currentTimeMillis,
) {
    // "5 minutes ago" stays right while the bar is open.
    val now by produceState(clock()) {
        while (true) {
            delay(30_000)
            value = clock()
        }
    }
    var woke by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    val text = when {
        woke == true -> stringResource(R.string.status_waking, serverName)
        woke == false -> stringResource(R.string.status_wake_failed)
        lastOnlineAt > 0 -> stringResource(
            R.string.status_unreachable_since,
            serverName,
            DateUtils.getRelativeTimeSpanString(lastOnlineAt, now.coerceAtLeast(lastOnlineAt), DateUtils.MINUTE_IN_MILLIS).toString(),
        )
        else -> stringResource(R.string.status_unreachable, serverName)
    }
    Row(
        modifier
            .background(FoyarrColors.PinKey, RoundedCornerShape(12.dp))
            .padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)
            .testTag("server-status"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text, style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.widthIn(max = 520.dp).testTag("server-status-text"))
        FoyarrButton(stringResource(R.string.problem_try_again), onRetry, Modifier.testTag("server-retry"))
        if (canWake) {
            FoyarrButton(
                stringResource(R.string.status_wake),
                { scope.launch { woke = onWake() } },
                primary = false,
                modifier = Modifier.testTag("server-wake"),
            )
        }
    }
}

/** Runs [action] each time the server in use answers again after it could not be reached. */
@Composable
fun OnServerBack(serverBack: kotlinx.coroutines.flow.StateFlow<Int>, action: () -> Unit) {
    val back by serverBack.collectAsState()
    val start = remember { serverBack.value }
    val latest by androidx.compose.runtime.rememberUpdatedState(action)
    androidx.compose.runtime.LaunchedEffect(back) { if (back != start) latest() }
}
