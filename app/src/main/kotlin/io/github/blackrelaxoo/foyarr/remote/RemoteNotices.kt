package io.github.blackrelaxoo.foyarr.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.remote.RemoteCommand
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalReduceMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One message on the screen; [id] tells two with the same text apart. */
data class RemoteNotice(val id: Long, val header: String?, val text: String, val showMs: Long) {
    override fun toString(): String = "RemoteNotice(<redacted>)"
}

/** The messages sent to this TV, one after the other. */
class RemoteNotices {
    private val waiting = MutableStateFlow<List<RemoteNotice>>(emptyList())
    private val mutableCurrent = MutableStateFlow<RemoteNotice?>(null)
    val current: StateFlow<RemoteNotice?> = mutableCurrent.asStateFlow()
    private var nextId = 0L

    fun show(message: RemoteCommand.Message) {
        val notice = RemoteNotice(nextId++, message.header, message.text, showFor(message))
        if (current.value == null) mutableCurrent.value = notice else waiting.update { (it + notice).takeLast(MAX_WAITING) }
    }

    /** The time of [shown] is over. */
    fun done(shown: RemoteNotice) {
        if (current.value != shown) return
        mutableCurrent.value = waiting.value.firstOrNull()
        waiting.update { it.drop(1) }
    }

    fun clear() {
        waiting.value = emptyList()
        mutableCurrent.value = null
    }

    companion object {
        private const val MAX_WAITING = 20
        private const val SHORTEST_MS = 2_000L
        private const val LONGEST_MS = 5 * 60_000L

        /** As long as the sender says; otherwise long enough to read it. */
        fun showFor(message: RemoteCommand.Message): Long =
            message.timeoutMs?.coerceIn(SHORTEST_MS, LONGEST_MS) ?: (3_000L + 60L * (message.text.length + (message.header?.length ?: 0))).coerceIn(6_000L, 20_000L)

        /** What Jellyfin puts over a message without a header of its own. */
        const val SERVER_HEADER = "Message from Server"
    }
}

/** The message at the top, over everything. It takes no focus, so whatever a person presses goes where it always goes. */
@Composable
fun BoxScope.RemoteNoticeOverlay(notices: RemoteNotices, phoneConnected: Boolean) {
    val current by notices.current.collectAsStateWithLifecycle()
    LaunchedEffect(current) {
        val shown = current ?: return@LaunchedEffect
        delay(shown.showMs)
        notices.done(shown)
    }
    RemoteNoticeView(current, Modifier.align(Alignment.TopCenter).padding(top = if (phoneConnected) 44.dp else 27.dp))
}

@Composable
fun RemoteNoticeView(notice: RemoteNotice?, modifier: Modifier = Modifier) {
    val still = LocalReduceMotion.current
    // What fades out is still there to be drawn.
    var last by remember { mutableStateOf(notice) }
    if (notice != null) last = notice
    AnimatedVisibility(notice != null, modifier, enter = fadeIn(if (still) snap() else tween(FADE_MS)), exit = fadeOut(if (still) snap() else tween(FADE_MS))) {
        val shown = last ?: return@AnimatedVisibility
        Column(
            Modifier.widthIn(max = 620.dp).background(Color.Black.copy(alpha = 0.82f), RoundedCornerShape(10.dp)).padding(horizontal = 22.dp, vertical = 14.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag("remote-notice"),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val header = if (shown.header == RemoteNotices.SERVER_HEADER) stringResource(R.string.remote_message_header) else shown.header
            if (header != null) Text(header, style = FoyarrType.Small, color = FoyarrColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(shown.text, style = FoyarrType.Body, color = FoyarrColors.Text, maxLines = MAX_LINES, overflow = TextOverflow.Ellipsis)
        }
    }
}

private const val FADE_MS = 250
private const val MAX_LINES = 8
