package io.github.blackrelaxoo.foyarr.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.library.LastWatched
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.AlbertSans
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrMotion
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import okhttp3.HttpUrl

/** "Who's watching?" (docs/design/04 and 05). Draws no background itself: see [Backdrop]. */
@Composable
fun ProfilesScreen(
    entries: List<PickerEntry>,
    lastWatched: Map<String, LastWatched?>,
    focusId: String?,
    /** The server a profile's picture comes from. */
    imageServer: (Profile) -> ServerAddress?,
    imageLoader: ImageLoader,
    onChoose: (Profile) -> Unit,
    onOptions: (Profile) -> Unit,
    onAdd: () -> Unit,
    onDiagnostics: () -> Unit,
    onBackdrop: (HttpUrl?) -> Unit,
    /** What opens once somebody is chosen: "Then: Perihel" (the TV's own search). */
    then: String? = null,
) {
    val profiles = entries.map { it.profile }
    // With several servers the servers' names stand where "Who's watching?" stands otherwise,
    // each above its first tile, and move with the row.
    val grouped = entries.any { it.group != null }
    var focused by remember { mutableStateOf<String?>(focusId ?: profiles.firstOrNull()?.id ?: NEW_PROFILE) }
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    fun requester(key: String) = requesters.getOrPut(key) { FocusRequester() }

    val current = profiles.firstOrNull { it.id == focused }
    // The background follows focus only after it rested for 130 ms; locked profiles show nothing.
    val backdrop = current?.takeUnless { it.locked }?.let { lastWatched[it.id]?.backdrop }
    val onBackdropChange by rememberUpdatedState(onBackdrop)
    LaunchedEffect(backdrop) {
        delay(FoyarrMotion.BACKGROUND_FOCUS_DELAY_MS)
        onBackdropChange(backdrop)
    }

    FocusFrameHost(Modifier.fillMaxSize()) {
        val subtitle = when {
            current == null -> stringResource(R.string.profiles_new_text)
            current.locked -> stringResource(R.string.profiles_locked)
            else -> lastWatched[current.id]?.let { stringResource(R.string.profiles_last, it.name, remainingText(it.remainingMs)) }
        }
        ProfileHeader(current?.name ?: stringResource(R.string.profiles_new), subtitle)

        if (!grouped) {
            Row(Modifier.padding(start = FoyarrDimens.SideMargin, top = FoyarrDimens.RowTitleTop, end = FoyarrDimens.SideMargin), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.profiles_title), style = FoyarrType.RowTitle, color = FoyarrColors.Text, modifier = Modifier.alignByBaseline())
                if (then != null) ThenLine(then, Modifier.alignByBaseline())
            }
        }
        LazyRow(
            modifier = Modifier.padding(top = if (grouped) FoyarrDimens.RowTitleTop else FoyarrDimens.TilesTop).testTag("profiles"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = FoyarrDimens.SideMargin),
            horizontalArrangement = Arrangement.spacedBy(FoyarrDimens.ProfileTileGap),
        ) {
            items(entries, key = { it.profile.id }) { entry ->
                val profile = entry.profile
                ProfileTile(
                    group = if (grouped) entry.group.orEmpty() else null,
                    label = profile.name,
                    locked = profile.locked,
                    modifier = Modifier
                        .focusRequester(requester(profile.id))
                        .onFocusChanged { if (it.isFocused) focused = profile.id }
                        .testTag("profile-${profile.name}"),
                    onClick = { onChoose(profile) },
                    onLongPress = { onOptions(profile) },
                ) {
                    ProfileImage(profile, imageServer(profile), imageLoader)
                }
            }
            item(key = NEW_PROFILE) {
                ProfileTile(
                    group = if (grouped) "" else null,
                    label = stringResource(R.string.profiles_new),
                    locked = false,
                    modifier = Modifier
                        .focusRequester(requester(NEW_PROFILE))
                        .onFocusChanged { if (it.isFocused) focused = NEW_PROFILE }
                        .testTag("profile-new"),
                    onClick = onAdd,
                    onLongPress = onDiagnostics,
                ) {
                    Box(Modifier.fillMaxSize().background(FoyarrColors.PinKey), contentAlignment = Alignment.Center) {
                        Text("+", style = InitialStyle, color = FoyarrColors.Text)
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = FoyarrDimens.SideMargin, bottom = 28.dp, end = FoyarrDimens.SideMargin)) {
            // Several servers: their names stand where the title stands otherwise.
            if (grouped && then != null) ThenLine(then, Modifier.padding(bottom = 6.dp))
            Text(stringResource(R.string.profiles_options_hint), style = FoyarrType.Small, color = FoyarrColors.TextMuted)
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { } // lazy items are attached during the first layout
        val target = focusId?.takeIf { id -> id == NEW_PROFILE || profiles.any { it.id == id } } ?: profiles.firstOrNull()?.id ?: NEW_PROFILE
        runCatching { requester(target).requestFocus() }
    }
}

@Composable
private fun ThenLine(text: String, modifier: Modifier) =
    Text(text, style = FoyarrType.Body, color = FoyarrColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.testTag("profiles-then"))

/** A 220 px tile with the name under it. OK chooses; holding OK or the menu key opens options. */
@Composable
private fun ProfileTile(
    /** The server's name above the tile; "" keeps the line empty, null leaves it out. */
    group: String?,
    label: String,
    locked: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    content: @Composable () -> Unit,
) {
    var longPressed by remember { mutableStateOf(false) }
    Column(Modifier.width(FoyarrDimens.ProfileTile)) {
        if (group != null) {
            Text(
                group,
                style = FoyarrType.RowTitle,
                color = FoyarrColors.Text,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.height(FoyarrDimens.TilesTop - FoyarrDimens.RowTitleTop).wrapContentWidth(Alignment.Start, unbounded = true).testTag("group-$group"),
            )
        }
        Box(
            modifier
                .size(FoyarrDimens.ProfileTile)
                .onPreviewKeyEvent { event ->
                    val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                    when {
                        event.key == Key.Menu && event.type == KeyEventType.KeyUp -> { onLongPress(); true }
                        ok && event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount > 0 -> {
                            if (!longPressed) { longPressed = true; onLongPress() }
                            true
                        }
                        ok && event.type == KeyEventType.KeyUp && longPressed -> { longPressed = false; true }
                        else -> false
                    }
                }
                .focusFrame(FoyarrDimens.TileRadius)
                .remoteClickable(onClick = onClick)
                .clip(RoundedCornerShape(FoyarrDimens.TileRadius)),
        ) { content() }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = FoyarrType.Body, color = FoyarrColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (locked) LockIcon(Modifier.testTag("lock"))
        }
    }
}

/** The picture chosen from Foyarr's own, the Jellyfin profile picture, or the coloured tile with the initial. */
@Composable
internal fun ProfileImage(profile: Profile, server: ServerAddress?, imageLoader: ImageLoader, initial: androidx.compose.ui.unit.TextUnit = 50.sp) {
    AvatarChoice.of(profile.avatar)?.let { return AvatarPicture(it) }
    val colour = FoyarrColors.Profile[profile.colorIndex.mod(FoyarrColors.Profile.size)]
    Box(Modifier.fillMaxSize().background(colour), contentAlignment = Alignment.Center) {
        Text(profile.initial, style = InitialStyle.copy(fontSize = initial, lineHeight = initial), color = FoyarrColors.Text)
        val tag = profile.imageTag
        if (tag != null && server != null) {
            AsyncImage(
                model = server.resolve("Users/${profile.id}/Images/Primary").newBuilder()
                    .addQueryParameter("tag", tag).addQueryParameter("maxWidth", "220").build().toString(),
                imageLoader = imageLoader,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** The key of the "+" tile, for returning to it. */
const val NEW_PROFILE = "__new__"
private val InitialStyle = androidx.compose.ui.text.TextStyle(fontFamily = AlbertSans, fontWeight = FontWeight.SemiBold, fontSize = 50.sp, lineHeight = 50.sp)
