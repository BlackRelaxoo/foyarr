package io.github.blackrelaxoo.foyarr.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import kotlinx.coroutines.launch

/** The answers to "How much time do you have?", in minutes; 0 is any length. */
val SURPRISE_MINUTES = listOf(30, 60, 90, 0)

/**
 * Surprise me (IDEAS N3). With [ask] the question "How much time do you have?" comes first, the
 * last answer focused; without, the last answer is used at once. A found title opens its details;
 * if nothing fits, the question comes (back) with a note.
 */
@Composable
fun SurpriseMenu(
    ask: Boolean,
    lastMinutes: Int,
    find: suspend (minutes: Int) -> MediaItem?,
    onFound: (MediaItem, minutes: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var asking by remember { mutableStateOf(ask) }
    var nothingFor by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun pick(minutes: Int) {
        if (busy) return
        busy = true
        scope.launch {
            val item = find(minutes)
            busy = false
            if (item != null) {
                onDismiss()
                onFound(item, minutes)
            } else {
                nothingFor = minutes
                asking = true
            }
        }
    }
    LaunchedEffect(Unit) { if (!ask) pick(lastMinutes) }
    if (!asking) return
    ItemMenu(
        title = if (nothingFor != null) stringResource(R.string.surprise_nothing) else stringResource(R.string.surprise_question),
        actions = SURPRISE_MINUTES.map { minutes ->
            MenuAction(surpriseLabel(minutes), "surprise-$minutes", selected = minutes == (nothingFor ?: lastMinutes), keepOpen = true) { pick(minutes) }
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun surpriseLabel(minutes: Int): String = when (minutes) {
    0 -> stringResource(R.string.surprise_any)
    30 -> stringResource(R.string.surprise_30)
    60 -> stringResource(R.string.surprise_60)
    else -> stringResource(R.string.surprise_90)
}
