package io.github.blackrelaxoo.foyarr.profiles

import io.github.blackrelaxoo.foyarr.core.designsystem.rememberFocusMemory
import io.github.blackrelaxoo.foyarr.core.designsystem.InitialFocus
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import io.github.blackrelaxoo.foyarr.KidsSwitch
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FocusFrameHost
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrDimens
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType

/** What the profile menu asks once more about. */
private enum class Confirm { PROFILE, SERVER }

/**
 * A profile's options: PIN, picture, remove the profile, remove its whole server, Diagnostics. Removing
 * asks once more. "Remove server" shows only when [serverName] is given.
 */
@Composable
fun ProfileMenuScreen(
    profile: Profile,
    onSetPin: () -> Unit,
    onRemovePin: () -> Unit,
    onRemove: () -> Unit,
    onDiagnostics: () -> Unit,
    onBack: () -> Unit,
    serverName: String? = null,
    serverProfiles: Int = 0,
    onRemoveServer: () -> Unit = {},
    kids: Boolean = false,
    onPicture: () -> Unit = {},
    onKids: suspend (on: Boolean, confirmed: Boolean) -> KidsSwitch = { _, _ -> KidsSwitch.DONE },
) {
    val scope = rememberCoroutineScope()
    var answer by remember { mutableStateOf<KidsSwitch?>(null) }
    var asking by remember { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf<Confirm?>(null) }
    // The question asked last: "Cancel" and Back return to its button.
    var asked by rememberSaveable { mutableStateOf<Confirm?>(null) }
    fun confirm(what: Confirm) {
        asked = what
        confirming = what
    }
    val first = remember { FocusRequester() }
    val removeProfile = remember { FocusRequester() }
    val removeServer = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    BackHandler { if (confirming != null) confirming = null else onBack() }
    FocusFrameHost(Modifier.fillMaxSize().background(FoyarrColors.Background), memory = memory) {
        val question = confirming
        if (question != null) {
            val server = question == Confirm.SERVER
            ProfileHeader(stringResource(R.string.remove_title, if (server) serverName.orEmpty() else profile.name), null)
            Column(Modifier.padding(start = FoyarrDimens.SideMargin, top = FoyarrDimens.RowTitleTop - 16.dp)) {
                val text = if (server) {
                    stringResource(R.string.remove_server_text, pluralStringResource(R.plurals.servers_profiles, serverProfiles, serverProfiles))
                } else {
                    stringResource(R.string.remove_text)
                }
                Text(text, style = FoyarrType.Body, color = FoyarrColors.TextSecondary, modifier = Modifier.widthIn(max = 560.dp).testTag("remove-text"))
                Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FoyarrButton(stringResource(R.string.menu_cancel), { confirming = null }, Modifier.focusRequester(first).testTag("remove-cancel"))
                    FoyarrButton(
                        stringResource(if (server) R.string.menu_remove_server else R.string.remove_confirm),
                        if (server) onRemoveServer else onRemove,
                        primary = false,
                        modifier = Modifier.testTag("remove-confirm"),
                    )
                }
            }
        } else {
            ProfileHeader(profile.name, null)
            FlowRow(
                Modifier.padding(start = FoyarrDimens.SideMargin, end = FoyarrDimens.SideMargin, top = FoyarrDimens.TilesTop),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FoyarrButton(
                    stringResource(if (profile.locked) R.string.menu_change_pin else R.string.menu_set_pin),
                    onSetPin,
                    Modifier.focusRequester(first).testTag("menu-pin"),
                    primary = false,
                )
                if (profile.locked) FoyarrButton(stringResource(R.string.menu_remove_pin), onRemovePin, primary = false, modifier = Modifier.testTag("menu-remove-pin"))
                FoyarrButton(stringResource(R.string.menu_remove_profile), { confirm(Confirm.PROFILE) }, primary = false, modifier = Modifier.focusRequester(removeProfile).testTag("menu-remove"))
                if (serverName != null) {
                    FoyarrButton(stringResource(R.string.menu_remove_server), { confirm(Confirm.SERVER) }, primary = false, modifier = Modifier.focusRequester(removeServer).testTag("menu-remove-server"))
                }
                FoyarrButton(stringResource(R.string.menu_diagnostics), onDiagnostics, primary = false, modifier = Modifier.testTag("menu-diagnostics"))
                FoyarrButton(
                    stringResource(if (kids) R.string.menu_kids_off else if (answer == KidsSwitch.NO_AGE_LIMIT) R.string.menu_kids_anyway else R.string.menu_kids_on),
                    {
                        if (!asking) {
                            asking = true
                            val confirmed = answer == KidsSwitch.NO_AGE_LIMIT
                            scope.launch {
                                answer = onKids(!kids, confirmed)
                                asking = false
                            }
                        }
                    },
                    primary = false,
                    modifier = Modifier.testTag("menu-kids"),
                )
                // Last, so that the others stay where people know them.
                FoyarrButton(stringResource(R.string.menu_picture), onPicture, primary = false, modifier = Modifier.testTag("menu-picture"))
            }
            val text = when (answer) {
                KidsSwitch.NEEDS_ADULT_PIN -> stringResource(R.string.kids_needs_adult_pin)
                KidsSwitch.NEEDS_ADMIN_PIN -> stringResource(R.string.kids_needs_admin_pin)
                KidsSwitch.NO_AGE_LIMIT -> stringResource(R.string.kids_no_age_limit, profile.name)
                KidsSwitch.NO_ANSWER -> stringResource(R.string.kids_no_answer)
                KidsSwitch.DONE, null -> stringResource(if (kids) R.string.kids_is_on else R.string.kids_text)
            }
            Text(
                text,
                style = FoyarrType.Body,
                color = FoyarrColors.TextSecondary,
                modifier = Modifier.padding(start = FoyarrDimens.SideMargin, top = FoyarrDimens.TilesTop + 108.dp).widthIn(max = 640.dp).testTag("kids-text"),
            )
        }
    }
    val start = when {
        confirming != null -> first
        asked == Confirm.PROFILE -> removeProfile
        asked == Confirm.SERVER -> removeServer
        else -> first
    }
    InitialFocus(start, confirming, memory = memory)
}
