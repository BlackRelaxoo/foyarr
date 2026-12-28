package io.github.blackrelaxoo.foyarr.requests

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.ProfileScreen
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.home.HomeRequests
import io.github.blackrelaxoo.foyarr.core.data.home.HomeRow
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.remote.RemoteCommand
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrAbility
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrAnswer
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrNews
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrProblem
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrQuota
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrSource
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrWatch
import io.github.blackrelaxoo.foyarr.home.HomeNavigation
import kotlinx.coroutines.delay

/** The way to Seerr for [profile] on screen: it appears as soon as the plugin was found, and goes when it is gone. */
@Composable
fun rememberSeerr(container: AppContainer, profile: Profile): SeerrSource? {
    val plugins by container.seerrStore.plugins.collectAsStateWithLifecycle()
    val configs by container.seerrStore.configs.collectAsStateWithLifecycle()
    val settings by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    return remember(profile.id, plugins, configs, settings.kids) { container.seerr(profile) }
}

/** The row "Your requests" (S1); null without an answer, so what is on screen stays. */
suspend fun AppContainer.requestsRow(profile: Profile): List<MediaItem>? {
    val seerr = seerr(profile)?.takeIf { SeerrAbility.REQUESTS in it.can } ?: return emptyList()
    return when (val answer = seerr.mine()) {
        is SeerrAnswer.Yes -> SeerrWatch.row(answer.value, seerrStore.profiles.value[profile.id], System.currentTimeMillis())
        // Nobody Seerr knows has requests; anything else says nothing about them.
        is SeerrAnswer.No -> if (answer.problem == SeerrProblem.USER_UNKNOWN || answer.problem == SeerrProblem.NOT_SET_UP) emptyList() else null
    }
}

fun AppContainer.homeRequests(profile: Profile) = HomeRequests(
    on = { seerr(profile)?.can.orEmpty().contains(SeerrAbility.REQUESTS) },
    load = { requestsRow(profile) },
)

/** Asks again every minute while something downloads and the row "Your requests" is on screen. */
@Composable
fun KeepRequestsFresh(rows: List<HomeRow>, navigation: HomeNavigation, refresh: () -> Unit) {
    val index = rows.indexOfFirst { it.spec == RowSpec.Requests }
    val moving = index >= 0 && rows[index].items.any { it.outside?.state?.moving == true }
    // The row with the focus and the one below it are to be seen.
    val seen = navigation.row == index || navigation.row == index - 1
    EveryMinute(moving && seen, refresh)
}

/** [ask] once a minute while [on], but never while the TV shows something else. */
@Composable
fun EveryMinute(on: Boolean, ask: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(ask)
    LaunchedEffect(on, owner) {
        if (!on) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(MINUTE_MS)
                latest()
            }
        }
    }
}

/**
 * Follows the requests of the profile on screen (S3): looks for the plugin when the profile opens,
 * then asks every few minutes what arrived, and says so in a quiet notice, also over a film. What
 * was not seen there waits on the home screen.
 */
@Composable
fun SeerrHost(container: AppContainer, app: AppViewModel) {
    val destination by app.destination.collectAsStateWithLifecycle()
    val profiles by container.profiles.profiles.collectAsStateWithLifecycle()
    val profile = (destination as? ProfileScreen)?.profileId?.let { id -> profiles.firstOrNull { it.id == id } } ?: return
    val settings by container.settings.profile(profile.id).collectAsStateWithLifecycle()
    val source = rememberSeerr(container, profile)
    val owner = LocalLifecycleOwner.current
    var arrived by remember(profile.id) { mutableStateOf<List<SeerrNews>>(emptyList()) }
    if (settings.kids) return
    LaunchedEffect(profile.id, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { container.checkPlugin(profile) }
    }
    LaunchedEffect(profile.id, source, owner) {
        val watch = SeerrWatch(container.seerrStore, profile.id, source ?: return@LaunchedEffect)
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val news = watch.check().filter { !it.declined }.take(AT_ONCE)
                if (news.isNotEmpty()) arrived = news
                delay(WATCH_MS)
            }
        }
    }
    if (arrived.isNotEmpty()) {
        val texts = arrived.map { newsText(it) }
        LaunchedEffect(arrived) {
            texts.forEach { container.remote.notices.show(RemoteCommand.Message(null, it, null)) }
            arrived = emptyList()
        }
    }
}

/** What came of one press on "Request": [problem] null means that it was sent. */
data class RequestOutcome(val kind: SeerrKind, val problem: SeerrProblem? = null, val quota: SeerrQuota? = null) {
    /** It is on its way, whether by this press or an earlier one. */
    val asked: Boolean get() = problem == null || problem == SeerrProblem.ALREADY_ASKED
}

suspend fun SeerrSource.ask(kind: SeerrKind, id: Int, seasons: List<Int>? = null): RequestOutcome = when (val answer = request(kind, id, seasons)) {
    is SeerrAnswer.Yes -> RequestOutcome(kind)
    is SeerrAnswer.No -> RequestOutcome(kind, answer.problem, answer.quota)
}

@Composable
fun outcomeText(outcome: RequestOutcome): String =
    outcome.problem?.let { problemText(it, outcome.kind, outcome.quota) } ?: androidx.compose.ui.res.stringResource(R.string.request_sent)

private const val MINUTE_MS = 60_000L
private const val WATCH_MS = 5 * 60_000L

/** Notices one after the other; the rest waits on the home screen. */
private const val AT_ONCE = 3
