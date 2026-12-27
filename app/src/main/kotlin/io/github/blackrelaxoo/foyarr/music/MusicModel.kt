package io.github.blackrelaxoo.foyarr.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.music.LyricLine
import io.github.blackrelaxoo.foyarr.core.data.music.MusicDetails
import io.github.blackrelaxoo.foyarr.core.data.music.MusicLibrary
import io.github.blackrelaxoo.foyarr.core.data.music.MusicPage
import io.github.blackrelaxoo.foyarr.core.data.music.Song
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.player.music.MusicPlayer
import io.github.blackrelaxoo.foyarr.core.player.music.MusicSource
import kotlinx.coroutines.launch

/** What the short notice at the bottom says. */
enum class MusicNotice { PLAYS_NEXT, QUEUED, NOTHING, FAILED }

/**
 * Music of one profile: the page, what was opened from it, and everything that starts or changes
 * the queue. One for all music screens, so going back shows what was there at once.
 */
class MusicViewModel(val library: MusicLibrary?, private val source: MusicSource?, private val player: MusicPlayer) : ViewModel() {
    var page by mutableStateOf<MusicPage?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var notice by mutableStateOf<MusicNotice?>(null)
    val details: SnapshotStateMap<String, MusicDetails> = mutableStateMapOf()
    var detailsFailed by mutableStateOf(false)
        private set

    /** Lyrics by song; an empty list means there are none. */
    val lyrics: SnapshotStateMap<String, List<LyricLine>> = mutableStateMapOf()

    /** Favourites changed here, by id, until the lists are loaded again. */
    val favorites: SnapshotStateMap<String, Boolean> = mutableStateMapOf()

    fun favorite(song: Song): Boolean = favorites[song.id] ?: song.favorite
    fun favorite(item: MediaItem): Boolean = favorites[item.id] ?: item.favorite

    fun refresh() {
        viewModelScope.launch {
            val found = quietly { library?.page() }
            if (found != null) page = found
            failed = found == null && page == null
        }
    }

    fun open(id: String) {
        detailsFailed = false
        viewModelScope.launch {
            val found = quietly { library?.details(id) }
            if (found != null) details[id] = found else detailsFailed = id !in details
        }
    }

    fun loadLyrics(song: Song) {
        if (song.id in lyrics) return
        viewModelScope.launch { quietly { library?.lyrics(song.id) }?.let { lyrics[song.id] = it } }
    }

    /** Plays [songs]; [started] opens "Now playing". */
    fun play(songs: List<Song>, start: Int = 0, shuffle: Boolean = false, started: () -> Unit) {
        val source = source ?: return
        if (songs.isEmpty()) {
            notice = MusicNotice.NOTHING
            return
        }
        player.play(source, songs, start, shuffle)
        started()
    }

    /** An album, artist, playlist or genre; the songs are fetched first unless they are known. */
    fun play(item: MediaItem, shuffle: Boolean, started: () -> Unit) = fetch({ songsOf(item, shuffle) }) { songs ->
        play(songs, if (shuffle) songs.indices.random() else 0, shuffle, started)
    }

    fun shuffleAll(started: () -> Unit) = fetch({ library?.shuffled() }) { play(it, started = started) }

    fun mix(id: String, started: () -> Unit) = fetch({ library?.instantMix(id) }) { play(it, started = started) }

    fun enqueue(item: MediaItem, next: Boolean) = fetch({ songsOf(item, false) }) { enqueue(it, next) }

    fun enqueue(songs: List<Song>, next: Boolean) {
        val source = source ?: return
        if (next) player.playNext(source, songs) else player.addToQueue(source, songs)
        notice = if (next) MusicNotice.PLAYS_NEXT else MusicNotice.QUEUED
    }

    private suspend fun songsOf(item: MediaItem, shuffle: Boolean): List<Song>? {
        val many = item.kind == ItemKind.ARTIST || item.kind == ItemKind.MUSIC_GENRE
        // An artist's page shows only the songs played most; shuffling takes from all of them.
        if (shuffle && many) return library?.shuffled(item)
        return details[item.id]?.songs ?: library?.details(item.id)?.also { details[item.id] = it }?.songs
    }

    private fun fetch(load: suspend () -> List<Song>?, then: (List<Song>) -> Unit) {
        viewModelScope.launch {
            val songs = quietly { load() }
            when {
                songs == null -> notice = MusicNotice.FAILED
                songs.isEmpty() -> notice = MusicNotice.NOTHING
                else -> then(songs)
            }
        }
    }

    fun setFavorite(id: String, favorite: Boolean) {
        val before = favorites[id]
        favorites[id] = favorite
        player.setFavorite(id, favorite)
        viewModelScope.launch {
            if (quietly { library?.setFavorite(id, favorite) } == true) return@launch
            if (before == null) favorites.remove(id) else favorites[id] = before
            player.setFavorite(id, !favorite)
            notice = MusicNotice.FAILED
        }
    }

    /** The app asks to sign in once more by itself. */
    private suspend fun <T> quietly(block: suspend () -> T?): T? = try {
        block()
    } catch (_: ProxyExpiredException) {
        null
    }
}

@Composable
fun musicModel(container: AppContainer, profile: Profile): MusicViewModel = viewModel(
    key = "music-${profile.id}",
    factory = viewModelFactory { initializer { MusicViewModel(container.musicLibrary(profile), container.musicSource(profile), container.music) } },
)
