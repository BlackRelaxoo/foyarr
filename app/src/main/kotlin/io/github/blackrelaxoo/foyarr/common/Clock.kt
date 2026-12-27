package io.github.blackrelaxoo.foyarr.common

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.core.data.settings.ClockMode
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import kotlinx.coroutines.delay
import java.util.Date

/** Whether the clock shows in the menus or in the player, as chosen in the settings. */
fun ClockMode.inMenus(): Boolean = this == ClockMode.MENUS || this == ClockMode.ALWAYS

fun ClockMode.inVideo(): Boolean = this == ClockMode.VIDEO || this == ClockMode.ALWAYS

/** The time of day in the TV's own format (24 hours or AM/PM), updated on the minute. */
@Composable
fun Clock(modifier: Modifier = Modifier, now: () -> Long = System::currentTimeMillis) {
    val context = LocalContext.current
    var time by remember { mutableLongStateOf(now()) }
    LaunchedEffect(Unit) {
        while (true) {
            time = now()
            delay(MINUTE_MS - time % MINUTE_MS)
        }
    }
    val text = remember(time) { DateFormat.getTimeFormat(context).format(Date(time)) }
    Text(text, style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = modifier.testTag("clock"))
}

private const val MINUTE_MS = 60_000L

/** The clock at the top right of a menu screen, at the right margin. */
@Composable
fun BoxScope.MenuClock() {
    Box(Modifier.align(Alignment.TopEnd).padding(end = CLOCK_END).height(CLOCK_ROW), contentAlignment = Alignment.Center) {
        Clock()
    }
}

/** Same line as the page's buttons (centre 38 dp). */
private val CLOCK_ROW = 76.dp
private val CLOCK_END = 48.dp
