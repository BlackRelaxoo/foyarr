package io.github.blackrelaxoo.foyarr.profiles

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.designsystem.focusFrame
import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.core.designsystem.remoteClickable
import kotlinx.coroutines.launch

/**
 * Foyarr's own profile pictures (IDEAS D3). First the picture, then the colour behind it; the
 * second step saves, so one wrong press never replaces a picture somebody has in Jellyfin.
 */
@Composable
fun AvatarScreen(
    profile: Profile,
    kids: Boolean,
    /** Right after adding the profile: "Not now" is offered. */
    added: Boolean,
    onChoose: suspend (AvatarChoice) -> AvatarSaved,
    onDone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val now = remember(profile.id) { AvatarChoice.of(profile.avatar) }
    val groups = remember(kids) {
        val offered = Avatar.entries.filter { !kids || it.forKids }.groupBy { it.group }
        (if (kids) listOf(AvatarGroup.KIDS, AvatarGroup.CALM) else AvatarGroup.entries).mapNotNull { group -> offered[group]?.let { group to it } }
    }
    var picked by rememberSaveable { mutableStateOf<Avatar?>(null) }
    var focused by rememberSaveable { mutableStateOf(now?.avatar?.takeIf { avatar -> groups.any { avatar in it.second } } ?: groups.first().second.first()) }
    var saving by remember { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<AvatarSaved?>(null) }
    val first = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    val shape = RoundedCornerShape(FoyarrDimens.TileRadius)
    Loading(saving)
    BackHandler {
        when {
            saving -> Unit
            problem != null -> onDone()
            picked != null -> picked = null
            else -> onDone()
        }
    }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background).testTag("avatars"), memory = memory) {
        val chosen = picked
        val told = problem
        when {
            told != null -> Column(Modifier.padding(start = FoyarrDimens.SideMargin, top = 150.dp)) {
                Box(Modifier.size(120.dp).clip(shape)) { AvatarChoice.of(profile.avatar)?.let { AvatarPicture(it) } }
                Text(
                    stringResource(if (told == AvatarSaved.ONLY_HERE) R.string.avatar_only_here else R.string.avatar_no_answer),
                    style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(vertical = 22.dp).widthIn(max = 560.dp).testTag("avatar-problem"),
                )
                FoyarrButton(stringResource(R.string.avatar_done), onDone, Modifier.focusRequester(first).testTag("avatar-done"))
            }
            chosen != null -> Column(Modifier.padding(start = FoyarrDimens.SideMargin, top = 110.dp)) {
                Text(stringResource(R.string.avatar_ground), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text)
                Spacer(Modifier.height(26.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    AvatarGround.entries.forEach { ground ->
                        val choice = AvatarChoice(chosen, ground)
                        val label = stringResource(nameOf(ground))
                        Column {
                            Box(
                                Modifier
                                    .then(if (ground == (now?.takeIf { it.avatar == chosen }?.ground ?: AvatarGround.BLACK)) Modifier.focusRequester(first) else Modifier)
                                    .testTag("ground-${ground.name}")
                                    .semantics { contentDescription = label }
                                    .size(140.dp)
                                    .focusFrame(FoyarrDimens.TileRadius)
                                    .remoteClickable {
                                        if (!saving) {
                                            saving = true
                                            scope.launch {
                                                val saved = onChoose(choice)
                                                saving = false
                                                if (saved == AvatarSaved.EVERYWHERE) onDone() else problem = saved
                                            }
                                        }
                                    }
                                    .clip(shape),
                            ) { AvatarPicture(choice) }
                            Text(label, style = FoyarrType.Small, color = FoyarrColors.TextMuted, modifier = Modifier.padding(top = 9.dp))
                        }
                    }
                }
                Text(
                    stringResource(if (profile.imageTag != null && profile.avatarTag != profile.imageTag) R.string.avatar_replaces else R.string.avatar_hint),
                    style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(top = 26.dp).widthIn(max = 640.dp).testTag("avatar-hint"),
                )
            }
            else -> Row(Modifier.fillMaxSize()) {
                val scroll = rememberScrollState()
                Column(Modifier.weight(1f).verticalScroll(scroll).padding(start = FoyarrDimens.SideMargin, top = 30.dp, bottom = 40.dp, end = 20.dp)) {
                    Text(if (added) stringResource(R.string.avatar_title_for, profile.name) else stringResource(R.string.avatar_title), style = FoyarrType.ScreenTitle, color = FoyarrColors.Text, modifier = Modifier.testTag("avatar-title"))
                    if (added) FoyarrButton(stringResource(R.string.avatar_later), onDone, Modifier.padding(top = 14.dp).testTag("avatar-later"), primary = false)
                    groups.forEach { (group, avatars) ->
                        Text(stringResource(headingOf(group)), style = FoyarrType.RowTitle, color = FoyarrColors.TextSecondary, modifier = Modifier.padding(top = 18.dp, bottom = 9.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            avatars.chunked(COLUMNS).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    row.forEach { avatar ->
                                        val label = stringResource(nameOf(avatar))
                                        Box(
                                            Modifier
                                                .then(if (avatar == focused) Modifier.focusRequester(first) else Modifier)
                                                .onFocusChanged { if (it.isFocused) focused = avatar }
                                                .testTag("avatar-${avatar.name}")
                                                .semantics { contentDescription = label }
                                                .size(TILE)
                                                .focusFrame(FoyarrDimens.TileRadius)
                                                .remoteClickable { picked = avatar }
                                                .clip(shape),
                                        ) { AvatarPicture(AvatarChoice(avatar)) }
                                    }
                                }
                            }
                        }
                    }
                }
                // The picture of the focus, as large as on "Who's watching?".
                Column(Modifier.width(230.dp).padding(top = 150.dp, end = FoyarrDimens.SideMargin)) {
                    Box(Modifier.size(180.dp).clip(shape)) { AvatarPicture(AvatarChoice(focused, now?.takeIf { it.avatar == focused }?.ground ?: AvatarGround.BLACK)) }
                    Text(stringResource(nameOf(focused)), style = FoyarrType.RowTitle, color = FoyarrColors.Text, modifier = Modifier.padding(top = 14.dp).testTag("avatar-name"))
                }
            }
        }
    }
    InitialFocus(first, picked, problem, memory = memory)
}

private fun headingOf(group: AvatarGroup) = when (group) {
    AvatarGroup.CALM -> R.string.avatar_group_calm
    AvatarGroup.FUNNY -> R.string.avatar_group_funny
    AvatarGroup.KIDS -> R.string.avatar_group_kids
}

private const val COLUMNS = 8
private val TILE = 66.dp
