package io.github.blackrelaxoo.foyarr.common

import io.github.blackrelaxoo.foyarr.core.designsystem.pageTop
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusOverlay
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import io.github.blackrelaxoo.foyarr.rail.BlockRail
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType

/** One line of the small menu on long OK. */
/**
 * One line of a small menu. [selected] marks the current choice of a list (it gets the focus);
 * [ticked] marks a switch that is on (it does not take the focus from the first line).
 */
data class MenuAction(
    val label: String,
    val tag: String,
    val selected: Boolean = false,
    val keepOpen: Boolean = false,
    val ticked: Boolean = false,
    val onClick: () -> Unit,
)

/** The arrows never lead out of an overlay to what lies behind it. */
fun Modifier.keepFocusInside(): Modifier = focusProperties {
    onExit = { if (requestedFocusDirection in ARROWS) cancelFocusChange() }
}.focusGroup()

private val ARROWS = setOf(FocusDirection.Left, FocusDirection.Right, FocusDirection.Up, FocusDirection.Down)

/**
 * The small menu that holding OK opens on a title: a dark panel on the right with one button per
 * action, the first focused. Back closes it; choosing an action closes it too. [wide]: for long
 * lines, such as the names of tracks. [text]: a few lines under the title. [focus]: the tag of the
 * line to start on, when Back leads here from the menu behind that line.
 * The pane's title is said by a screen reader, and covers for it what lies behind the menu.
 */
@Composable
fun ItemMenu(title: String, actions: List<MenuAction>, wide: Boolean = false, text: String? = null, focus: String? = null, onDismiss: () -> Unit) = FocusOverlay {
    val first = remember { FocusRequester() }
    BackHandler(onBack = onDismiss)
    BlockRail()
    Box(Modifier.keepFocusInside().fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).semantics { paneTitle = title }.testTag("item-menu")) {
        FocusFrameHost(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = FoyarrDimens.SideMargin)
                .width(if (wide) 500.dp else 300.dp)
                .background(FoyarrColors.PinKey, RoundedCornerShape(FoyarrDimens.TileRadius * 2))
                .padding(20.dp),
        ) {
            // Long lists (genres, tracks) scroll; the focused line is always in view.
            val scroll = rememberScrollState()
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = FoyarrType.RowTitle, color = FoyarrColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                text?.let { Text(it, style = FoyarrType.Small, color = FoyarrColors.TextSecondary, maxLines = 8, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.height(4.dp))
                val focusIndex = (actions.indexOfFirst { it.tag == focus }.takeIf { it >= 0 } ?: actions.indexOfFirst { it.selected }).coerceAtLeast(0)
                actions.forEachIndexed { index, action ->
                    FoyarrButton(
                        text = if (action.selected || action.ticked) "✓  ${action.label}" else action.label,
                        onClick = {
                            if (!action.keepOpen) onDismiss()
                            action.onClick()
                        },
                        primary = false,
                        modifier = Modifier.fillMaxWidth().then(if (index == 0) Modifier.pageTop(scroll) else Modifier).testTag(action.tag).then(if (index == focusIndex) Modifier.focusRequester(first) else Modifier),
                    )
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

/**
 * Thumbs up and down (IDEAS N4), stored in Jellyfin as the user's rating so every device knows
 * it. Choosing the marked one again takes the rating away.
 */
@Composable
fun ratingActions(item: MediaItem, setLikes: (MediaItem, Boolean?) -> Unit): List<MenuAction> {
    if (item.kind == ItemKind.FOLDER) return emptyList()
    return listOf(
        MenuAction(stringResource(R.string.action_like), "menu-like", ticked = item.likes == true) { setLikes(item, if (item.likes == true) null else true) },
        MenuAction(stringResource(R.string.action_dislike), "menu-dislike", ticked = item.likes == false) { setLikes(item, if (item.likes == false) null else false) },
    )
}

/** The long-OK menu of a title anywhere outside the home rows. */
@Composable
fun itemMenuActions(
    item: MediaItem,
    onPlay: (MediaItem, Boolean) -> Unit,
    onDetails: (MediaItem) -> Unit,
    setPlayed: (MediaItem, Boolean) -> Unit,
    setFavorite: (MediaItem, Boolean) -> Unit,
    setLikes: ((MediaItem, Boolean?) -> Unit)? = null,
): List<MenuAction> = buildList {
    if (item.kind == ItemKind.CHANNEL) {
        add(MenuAction(stringResource(R.string.live_watch_channel), "menu-details") { onDetails(item) })
        return@buildList
    }
    if (item.playable) {
        add(MenuAction(stringResource(if (item.resumable) R.string.action_resume else R.string.action_play), "menu-play") { onPlay(item, false) })
    }
    add(MenuAction(stringResource(R.string.action_details), "menu-details") { onDetails(item) })
    if (item.resumable) add(MenuAction(stringResource(R.string.action_start_over), "menu-start-over") { onPlay(item, true) })
    if (item.kind != ItemKind.BOX_SET && item.kind != ItemKind.FOLDER) {
        add(
            MenuAction(stringResource(if (item.played) R.string.action_mark_unwatched else R.string.action_mark_watched), "menu-watched") {
                setPlayed(item, !item.played)
            },
        )
    }
    add(
        MenuAction(stringResource(if (item.favorite) R.string.action_remove_from_list else R.string.action_add_to_list), "menu-list") {
            setFavorite(item, !item.favorite)
        },
    )
    playlistAction(item)?.let(::add)
    if (setLikes != null) addAll(ratingActions(item, setLikes))
}
