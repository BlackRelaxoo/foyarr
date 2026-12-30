package io.github.blackrelaxoo.foyarr.requests

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrAbility
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrAnswer
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrDetails
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrMe
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrProblem
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrSeason
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrSource
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrStatus
import io.github.blackrelaxoo.foyarr.core.data.seerr.toMediaItem
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OutsideState(
    val kind: SeerrKind,
    /** What is known: the tile's item at first, then Seerr's. */
    val item: MediaItem? = null,
    val details: SeerrDetails? = null,
    /** What this person may ask for; null until Seerr said so. */
    val me: SeerrMe? = null,
    /** Seerr is still being asked for [me]; it may answer after the details. */
    val asksForMe: Boolean = false,
    /** Seerr could not say more about the title. */
    val problem: SeerrProblem? = null,
    val sending: Boolean = false,
    /** What came of the last request. */
    val outcome: RequestOutcome? = null,
) {
    /** The title in the library, if this person can see it there. */
    val itemId: String? get() = if (details != null) details.title.itemId else item?.outside?.itemId

    /** Seasons that can be asked for one by one; empty where only the whole series can. */
    val choice: List<SeerrSeason> get() = if (me?.wholeSeriesOnly == true) emptyList() else details?.seasons.orEmpty().filter { it.requestable }

    /** Why asking would not work, known before the press. */
    val refusal: RequestOutcome? get() {
        val me = me ?: return null
        return when {
            !me.known -> RequestOutcome(kind, SeerrProblem.USER_UNKNOWN)
            !me.may(kind) -> RequestOutcome(kind, SeerrProblem.NOT_ALLOWED)
            me.quota(kind)?.let { it.remaining <= 0 } == true -> RequestOutcome(kind, SeerrProblem.QUOTA, me.quota(kind))
            else -> null
        }
    }

    /** Whether Seerr would take a request for it; before the details are here, what the list said about a film. */
    val requestable: Boolean get() = refusal == null && !(sending && outcome?.asked == true) && (details?.requestable ?: (problem == null && kind == SeerrKind.FILM && item?.outside?.status == SeerrStatus.NONE))
}

/** One title of Seerr's: its details, what became of it, and "Request". */
class OutsideViewModel(private val source: SeerrSource?, private val kind: SeerrKind, private val id: Int, preview: MediaItem?) : ViewModel() {
    private val mutableState = MutableStateFlow(OutsideState(kind, preview))
    val state: StateFlow<OutsideState> = mutableState.asStateFlow()

    fun load() {
        viewModelScope.launch { read() }
    }

    private suspend fun read() = coroutineScope {
        val source = source ?: return@coroutineScope mutableState.update { it.copy(problem = SeerrProblem.NOT_SET_UP) }
        mutableState.update { it.copy(asksForMe = it.me == null) }
        val me = async { if (SeerrAbility.REQUESTS in source.can) source.me().orNull else null }
        val answer = if (SeerrAbility.TITLES in source.can) source.title(kind, id) else SeerrAnswer.No(SeerrProblem.NOT_SET_UP)
        mutableState.update { old ->
            when (answer) {
                is SeerrAnswer.Yes -> old.copy(details = answer.value, item = answer.value.title.toMediaItem(), problem = null)
                // What is on the page stays; only a page without anything says why.
                is SeerrAnswer.No -> if (old.details == null) old.copy(problem = answer.problem) else old
            }
        }
        val person = me.await()
        mutableState.update { it.copy(me = person ?: it.me, asksForMe = false) }
    }

    fun retry() {
        mutableState.update { it.copy(problem = null) }
        load()
    }

    /** Asks for the film, or for [seasons] of the series; null: all that is missing. */
    fun request(seasons: List<Int>? = null) {
        val source = source ?: return
        if (state.value.sending) return
        mutableState.update { it.copy(sending = true, outcome = null) }
        viewModelScope.launch {
            val outcome = source.ask(kind, id, seasons)
            mutableState.update { it.copy(outcome = outcome) }
            // What it says about the title now; until then nothing can be asked for twice.
            read()
            mutableState.update { it.copy(sending = false) }
        }
    }
}
