package io.github.blackrelaxoo.foyarr

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Where someone was when Android closed the app in the background (docs/AUDIT.md, L11): the screen,
 * those Back leads to, and the names their scroll position and focus are saved under. Android keeps
 * it in memory for as long as the app is among the recent ones, and only for this app. It holds the
 * ids of titles and what was searched for, never a token or an address.
 */
@Serializable
internal data class Place(
    val profileId: String,
    val screen: Destination,
    val history: List<Destination>,
    val dropped: Int,
    val keys: List<Key>,
) {
    /** The name of the saved state of [screen], which lies [depth] screens deep. */
    @Serializable
    data class Key(val depth: Int, val screen: Destination, val name: String)

    /** Without what a screen loads again anyway: Android limits how much an app may leave with it. */
    fun slim() = copy(screen = screen.slim(), history = history.map { it.slim() }, keys = keys.map { it.copy(screen = it.screen.slim()) })

    companion object {
        private const val NAME = "place"
        private val json = Json { ignoreUnknownKeys = true }

        /** Hands [place] to Android whenever it asks, also "nobody was in": see [closed]. */
        fun keep(saved: SavedStateHandle, place: () -> Place?) = saved.setSavedStateProvider(NAME) {
            Bundle().apply { place()?.let { putString(NAME, json.encodeToString(serializer(), it.slim())) } }
        }

        /** Android closed the app, and the person comes back; false for a start from nothing. */
        fun closed(saved: SavedStateHandle?): Boolean = saved?.contains(NAME) == true

        /** Null when nobody was in, and after an update that knows other screens. */
        fun of(saved: SavedStateHandle?): Place? = saved?.get<Bundle>(NAME)?.getString(NAME)
            ?.let { text -> runCatching { json.decodeFromString(serializer(), text) }.getOrNull() }
    }
}

private fun Destination.slim(): Destination = when (this) {
    is Destination.Details -> copy(preview = null)
    is Destination.MusicItem -> copy(preview = null)
    is Destination.Outside -> copy(preview = null)
    is Destination.SeerrSignIn -> copy(returnTo = returnTo.slim())
    is Destination.Settings -> copy(returnTo = returnTo.slim())
    is Destination.Diagnostics -> copy(returnTo = returnTo.slim())
    else -> this
}
