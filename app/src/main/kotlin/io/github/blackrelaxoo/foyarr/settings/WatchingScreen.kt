package io.github.blackrelaxoo.foyarr.settings

import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.blackrelaxoo.foyarr.core.designsystem.pageTop
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.Progress
import io.github.blackrelaxoo.foyarr.core.data.library.NowWatching
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable
import io.github.blackrelaxoo.foyarr.player.codecName
import io.github.blackrelaxoo.foyarr.player.formatTime
import io.github.blackrelaxoo.foyarr.player.mbit
import io.github.blackrelaxoo.foyarr.player.reasonText
import kotlinx.coroutines.delay

private const val REFRESH_MS = 5_000L

/** Who is watching (IDEAS A1), asked again every few seconds while the screen is open. */
@Composable
fun WatchingRoute(load: suspend () -> List<NowWatching>?, onBack: () -> Unit) {
    var watching by remember { mutableStateOf<List<NowWatching>?>(null) }
    var failed by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = try {
                    load()
                } catch (_: ProxyExpiredException) {
                    null // The app asks to sign in once more.
                }
                failed = now == null
                if (now != null) watching = now
                delay(REFRESH_MS)
            }
        }
    }
    WatchingScreen(watching, failed, onBack)
}

@Composable
fun WatchingScreen(watching: List<NowWatching>?, failed: Boolean, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val first = remember { FocusRequester() }
    val locale = LocalConfiguration.current.locales[0]
    val list = watching.orEmpty()
    Loading(watching == null && !failed)
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("watching")) {
        val page = rememberLazyListState()
        LazyColumn(Modifier.fillMaxSize(), page, contentPadding = PaddingValues(horizontal = 48.dp, vertical = 36.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.watching_title), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
                    val total = list.sumOf { (it.bitrate ?: 0).toLong() }
                    val text = when {
                        failed -> stringResource(R.string.watching_failed)
                        watching == null -> stringResource(R.string.watching_loading)
                        list.isEmpty() -> stringResource(R.string.watching_nobody)
                        else -> pluralStringResource(R.plurals.watching_total, list.size, list.size, stringResource(R.string.player_bitrate, mbit(total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), locale)))
                    }
                    Text(text, style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.testTag("watching-total"))
                }
            }
            itemsIndexed(list, key = { _, it -> it.sessionId }) { index, one ->
                Column(
                    // Focusable only so the list scrolls with the remote.
                    Modifier
                        .then(if (index == 0) Modifier.focusRequester(first).pageTop(page) else Modifier)
                        .focusFrame(8.dp)
                        .remoteClickable(onClick = {})
                        .background(FoyarrColors.PinKey, RoundedCornerShape(8.dp))
                        .width(640.dp)
                        .padding(14.dp)
                        .testTag("watching-${one.user}"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(listOf(one.user, one.device, one.client).filter { it.isNotBlank() }.joinToString(" · "), style = FoyarrType.Small, color = FoyarrColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(titleOf(one), style = FoyarrType.RowTitle, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(howOf(one), style = FoyarrType.Body, color = FoyarrColors.Text)
                    if (one.reasons.isNotEmpty()) {
                        Text(stringResource(R.string.watching_reason, one.reasons.map { reasonText(it) }.joinToString(", ")), style = FoyarrType.Small, color = FoyarrColors.TextSecondary)
                    }
                    val time = one.runTimeMs?.let { "${formatTime(one.positionMs)} / ${formatTime(it)}" } ?: formatTime(one.positionMs)
                    Text(if (one.paused) stringResource(R.string.watching_paused, time) else time, style = FoyarrType.Small, color = FoyarrColors.TextSecondary)
                    one.runTimeMs?.takeIf { it > 0 }?.let { Progress((one.positionMs.toFloat() / it).coerceIn(0f, 1f)) }
                }
            }
        }
    }
    LaunchedEffect(list.isNotEmpty()) {
        if (list.isEmpty()) return@LaunchedEffect
        withFrameNanos {}
        runCatching { first.requestFocus() }
    }
}

@Composable
private fun titleOf(one: NowWatching): String {
    val episode = if (one.season != null && one.episode != null) stringResource(R.string.episode_number, one.season!!, one.episode!!) else null
    return listOfNotNull(one.seriesName, episode, one.title).joinToString(" · ")
}

/** "Transcoding (picture and sound) · HEVC 3840×2160 → H.264 · 8 Mbit/s". */
@Composable
private fun howOf(one: NowWatching): String {
    val locale = LocalConfiguration.current.locales[0]
    val delivery = when (one.delivery) {
        NowWatching.Delivery.DIRECT_PLAY -> stringResource(R.string.player_delivery_direct_play)
        NowWatching.Delivery.DIRECT_STREAM -> stringResource(R.string.player_delivery_direct_stream)
        NowWatching.Delivery.SOUND_ONLY -> stringResource(R.string.watching_sound_only)
        NowWatching.Delivery.TRANSCODE -> stringResource(if (one.hardware) R.string.watching_transcode_hardware else R.string.player_delivery_transcode)
    }
    val source = listOfNotNull(one.videoCodec?.let(::codecName), if (one.width != null && one.height != null) "${one.width}×${one.height}" else null).joinToString(" ")
    val target = one.targetCodec?.let(::codecName)?.takeIf { one.delivery == NowWatching.Delivery.TRANSCODE }
    return listOfNotNull(
        delivery,
        (if (target != null) "$source → $target" else source).ifBlank { null },
        one.bitrate?.let { stringResource(R.string.player_bitrate, mbit(it, locale)) },
    ).joinToString(" · ")
}
