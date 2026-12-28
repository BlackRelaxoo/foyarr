package io.github.blackrelaxoo.foyarr.together

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.PlayRequest
import io.github.blackrelaxoo.foyarr.ProfileScreen
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.ItemMenu
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.remote.RemoteCommand
import io.github.blackrelaxoo.foyarr.core.data.together.GroupInfo
import io.github.blackrelaxoo.foyarr.core.data.together.GroupState
import io.github.blackrelaxoo.foyarr.core.data.together.TogetherAccess
import io.github.blackrelaxoo.foyarr.core.designsystem.Loading
import io.github.blackrelaxoo.foyarr.core.player.together.WatchTogether
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Watching together, over every screen of a profile: the menu with the groups, short notices about
 * the group, and opening what the group watches.
 */
@Composable
fun TogetherHost(container: AppContainer, app: AppViewModel) {
    val together = container.together
    val destination by app.destination.collectAsStateWithLifecycle()
    val opening by together.opening.collectAsStateWithLifecycle()
    val profiles by container.profiles.profiles.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val profile = (destination as? ProfileScreen)?.let { screen -> profiles.firstOrNull { it.id == screen.profileId } }
    fun say(@StringRes text: Int, name: String? = null) {
        val words = if (name == null) resources.getString(text) else resources.getString(text, name)
        container.remote.notices.show(RemoteCommand.Message(null, words, null))
    }
    val notice by rememberUpdatedState<(Int, String?) -> Unit>(::say)

    // Not over the proxy's sign-in; it waits for the way back.
    LaunchedEffect(opening, profile != null) {
        val wanted = opening ?: return@LaunchedEffect
        if (profile != null && !follow(container, app, profile, wanted)) {
            together.standAside()
            notice(R.string.together_not_here, null)
        }
    }
    LaunchedEffect(together) {
        together.events.collect { event ->
            when (event) {
                is WatchTogether.Event.MemberJoined -> notice(R.string.together_member_joined, event.name)
                is WatchTogether.Event.MemberLeft -> notice(R.string.together_member_left, event.name)
                WatchTogether.Event.Ended -> notice(if (app.destination.value is Destination.Player) R.string.together_ended_playing else R.string.together_ended, null)
                WatchTogether.Event.NotForEverybody -> notice(R.string.together_not_for_all, null)
                WatchTogether.Event.NoAnswer -> notice(R.string.together_no_answer, null)
                // The player knows whether that was just the end of the film.
                WatchTogether.Event.Stopped -> Unit
            }
        }
    }
    if (app.togetherMenu) {
        val access = profile?.let(container::mayTogether) ?: TogetherAccess.NONE
        if (profile == null || access == TogetherAccess.NONE) {
            LaunchedEffect(Unit) { app.togetherMenu = false }
        } else {
            TogetherMenu(container, profile, access, say = { notice(it, null) }) { app.togetherMenu = false }
        }
    }
}

/** Opens what the group watches; false when it is nothing this TV plays. */
private suspend fun follow(container: AppContainer, app: AppViewModel, profile: Profile, wanted: WatchTogether.Opening): Boolean {
    val item = try {
        container.library(profile)?.item(wanted.item.itemId)
    } catch (_: ProxyExpiredException) {
        return true // the app asks to sign in once more by itself; then this comes again
    }
    // Without an answer the player tries, and says what is wrong.
    if (item != null && !item.playable) return false
    return app.playFromAfar(Destination.Player(profile.id, PlayRequest(wanted.item.itemId, item?.name.orEmpty(), wanted.startMs, introsChecked = true, group = wanted.number)))
}

/** Without a group: those there are, and a new one. In a group: who is in it, what plays, and the way out. */
@Composable
private fun TogetherMenu(container: AppContainer, profile: Profile, access: TogetherAccess, say: (Int) -> Unit, onDismiss: () -> Unit) {
    val together = container.together
    val group by together.group.collectAsStateWithLifecycle()
    // Joining outlives the menu: it closes at once, and the answer comes as a notice.
    val scope = container.uiScope
    var tries by remember { mutableIntStateOf(0) }
    var asked by remember { mutableStateOf(false) }
    var groups by remember { mutableStateOf<List<GroupInfo>?>(null) }
    var playing by remember { mutableStateOf<String?>(null) }
    val here = group
    LaunchedEffect(tries) {
        asked = false
        val current = together.group.value
        if (current == null) {
            groups = withTimeoutOrNull(PATIENCE_MS) { together.groups() }
        } else if (current.state != GroupState.IDLE) {
            playing = current.current?.let { entry ->
                withTimeoutOrNull(PATIENCE_MS) {
                    try {
                        container.library(profile)?.item(entry.itemId)
                    } catch (_: ProxyExpiredException) {
                        null
                    }
                }
            }?.let { listOfNotNull(it.seriesName, it.name).joinToString(" · ") }
        }
        asked = true
    }
    Loading(!asked)
    // Opened once everything in it is known, so nothing moves under the finger.
    if (!asked) return BackHandler(onBack = onDismiss)

    fun enter(what: suspend () -> WatchTogether.Outcome, done: Int) = scope.launch {
        say(
            when (what()) {
                WatchTogether.Outcome.JOINED -> done
                WatchTogether.Outcome.GONE -> R.string.together_gone
                WatchTogether.Outcome.DENIED -> R.string.together_denied
                WatchTogether.Outcome.NO_CONNECTION -> R.string.together_no_connection
                WatchTogether.Outcome.NO_ANSWER -> R.string.together_no_answer
            },
        )
    }
    if (here != null) {
        ItemMenu(
            title = here.name,
            text = listOfNotNull(here.members.joinToString(", "), playing?.let { stringResource(R.string.together_on_now, it) }).joinToString("\n"),
            actions = buildList {
                if (!together.steers && here.current != null && here.state != GroupState.IDLE) add(MenuAction(stringResource(R.string.together_watch_along), "together-along") { together.watchAlong() })
                add(MenuAction(stringResource(R.string.together_leave), "together-leave") { together.leave() })
            },
            onDismiss = onDismiss,
        )
        return
    }
    val found = groups
    val newName = stringResource(R.string.together_group_name, profile.name)
    ItemMenu(
        title = stringResource(R.string.nav_together),
        text = stringResource(
            when {
                found == null -> R.string.together_no_answer
                found.isEmpty() && access == TogetherAccess.JOIN -> R.string.together_none
                else -> R.string.together_text
            },
        ),
        actions = buildList {
            found.orEmpty().forEachIndexed { index, info ->
                add(MenuAction(listOf(info.name, info.members.joinToString(", ")).filter { it.isNotEmpty() }.joinToString(" · "), "together-join-$index") { enter({ together.join(info.id) }, R.string.together_in) })
            }
            if (found != null && access == TogetherAccess.CREATE) {
                add(MenuAction(stringResource(R.string.together_new), "together-new") { enter({ together.create(newName) }, if (together.shows) R.string.together_ready_playing else R.string.together_ready) })
            }
            if (isEmpty()) add(MenuAction(stringResource(R.string.home_retry), "together-retry", keepOpen = true) { tries++ })
        },
        wide = found.orEmpty().isNotEmpty(),
        onDismiss = onDismiss,
    )
}

/** Back out of the film while others watch along. */
@Composable
fun LeaveQuestion(onLeave: () -> Unit, onStop: () -> Unit, onDismiss: () -> Unit) = ItemMenu(
    title = stringResource(R.string.together_leave_title),
    text = stringResource(R.string.together_leave_text),
    actions = listOf(
        MenuAction(stringResource(R.string.together_leave), "together-leave", onClick = onLeave),
        MenuAction(stringResource(R.string.together_stop_all), "together-stop", onClick = onStop),
    ),
    onDismiss = onDismiss,
)

/** How long the menu waits for the server before it says so. */
private const val PATIENCE_MS = 4_000L
