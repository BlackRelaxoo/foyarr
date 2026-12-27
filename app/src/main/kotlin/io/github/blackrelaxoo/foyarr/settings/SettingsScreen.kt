package io.github.blackrelaxoo.foyarr.settings

import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.core.designsystem.pageTop
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.LocalAccent
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable

/** One line of a settings list: OK changes it (switches, or steps to the next choice). */
data class SettingLine(val label: String, val value: String?, val tag: String, val description: String? = null, val onClick: () -> Unit)

/** A heading between groups of settings. */
data class SettingGroup(val title: String?, val lines: List<SettingLine>)

/** A plain list of settings with a title, as used by Settings and the player's options. */
@Composable
fun SettingsList(
    title: String,
    groups: List<SettingGroup>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    preview: (@Composable () -> Unit)? = null,
    /** The line to focus (again), for example after a menu on it closed; the number repeats a request. */
    focus: Pair<String, Int>? = null,
) {
    BackHandler(onBack = onBack)
    val first = remember { FocusRequester() }
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    val list = rememberLazyListState()
    val memory = rememberFocusMemory()
    FocusFrameHost(modifier.fillMaxSize().background(FoyarrColors.Background), memory = memory) {
        Row(Modifier.fillMaxSize()) {
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(start = FoyarrDimens.SideMargin, top = 48.dp, bottom = 48.dp, end = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.width(520.dp).testTag("settings"),
            ) {
                item { Text(title, style = FoyarrType.ScreenTitle, color = FoyarrColors.Text, modifier = Modifier.padding(bottom = 16.dp)) }
                val firstTag = groups.flatMap { it.lines }.firstOrNull()?.tag
                groups.forEach { group ->
                    group.title?.let { heading ->
                        item { Text(heading, style = FoyarrType.RowTitle, color = FoyarrColors.TextMuted, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)) }
                    }
                    items(group.lines, key = { it.tag }) { line ->
                        val requester = remember(line.tag) { FocusRequester() }
                        requesters[line.tag] = requester
                        SettingRow(line, Modifier.focusRequester(requester).then(if (line.tag == firstTag) Modifier.focusRequester(first).pageTop(list) else Modifier))
                    }
                }
            }
            if (preview != null) {
                Box(Modifier.fillMaxSize().padding(48.dp), contentAlignment = Alignment.Center) { preview() }
            }
        }
    }
    InitialFocus(first, memory = memory)
    LaunchedEffect(focus) {
        val tag = focus?.first ?: return@LaunchedEffect
        withFrameNanos {}
        // A line far down exists only once the list is scrolled to it.
        if (list.layoutInfo.visibleItemsInfo.none { it.key == tag }) {
            val index = groups.itemIndex(tag) ?: return@LaunchedEffect
            list.scrollToItem(index)
            withFrameNanos {}
        }
        runCatching { requesters[tag]?.requestFocus() }
    }
}

/** Where the line [tag] is in the list: after the title, the headings and the lines before it. */
private fun List<SettingGroup>.itemIndex(tag: String): Int? =
    (listOf(null) + flatMap { group -> listOfNotNull(group.title).map { null } + group.lines.map { it.tag } }).indexOf(tag).takeIf { it >= 0 }

@Composable
private fun SettingRow(line: SettingLine, modifier: Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .focusFrame(FoyarrDimens.ButtonRadius)
            .remoteClickable(onClick = line.onClick)
            .background(FoyarrColors.PinKey, RoundedCornerShape(FoyarrDimens.ButtonRadius))
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(line.tag),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(line.label, style = FoyarrType.Body, color = FoyarrColors.Text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            line.value?.let {
                // A switch that is on is active.
                val color = if (it == stringResource(R.string.setting_on)) LocalAccent.current else FoyarrColors.TextSecondary
                Text(it, style = FoyarrType.Body, color = color, modifier = Modifier.testTag("${line.tag}-value"))
            }
        }
        line.description?.let {
            Spacer(Modifier.height(2.dp))
            Text(it, style = FoyarrType.Small, color = FoyarrColors.TextMuted)
        }
    }
}
