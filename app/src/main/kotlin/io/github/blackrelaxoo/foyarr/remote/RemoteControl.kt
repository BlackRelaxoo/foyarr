package io.github.blackrelaxoo.foyarr.remote

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.AppViewModel
import io.github.blackrelaxoo.foyarr.Destination
import io.github.blackrelaxoo.foyarr.PlayRequest
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.music.Song
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.remote.RemoteCommand
import io.github.blackrelaxoo.foyarr.core.data.remote.ServerConnection
import io.github.blackrelaxoo.foyarr.core.data.remote.ServerMessage
import io.github.blackrelaxoo.foyarr.core.data.remote.SessionCapabilities
import io.github.blackrelaxoo.foyarr.core.data.together.GroupMessage
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.details.itemDestination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** What plays and can be controlled from elsewhere: a film, a channel, the music. Main thread only. */
interface RemoteTarget {
    fun play()
    fun pause()
    fun togglePause()

    /** Ends it, as Back does. */
    fun stop()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun seekBy(deltaMs: Long)
    fun audio(index: Int)

    /** Null: no subtitles. */
    fun subtitle(index: Int?)

    /** These titles after the one playing ([next]) or at the end; false when nothing can follow here. */
    fun queue(itemIds: List<String>, next: Boolean): Boolean = false
}

/**
 * The TV under the control of the Jellyfin dashboard and other Jellyfin apps. Connected while a
 * profile is in and the app is on screen, or while its music plays in the background; on "Who's
 * watching?" nobody is there to be controlled. What a person could not open here themselves, such as
 * music in a kids' profile, a command does not open either.
 */
class RemoteControl(private val container: AppContainer, private val connection: ServerConnection, private val volume: TvVolume, private val scope: CoroutineScope) {
    val notices = RemoteNotices()

    /** The app on the TV's screen, else null. */
    var app: AppViewModel? = null

    private val targets = mutableListOf<() -> RemoteTarget>()
    private var started = false

    fun attach(target: () -> RemoteTarget) {
        targets += target
    }

    fun detach(target: () -> RemoteTarget) {
        targets -= target
    }

    /** Once per process; from then on it connects by itself whenever there is somebody to control. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            combine(container.activeProfile, container.onScreen, container.musicActive) { id, onScreen, music -> id.takeIf { onScreen || music } }
                .distinctUntilChanged()
                .collectLatest { id -> container.profiles.profiles.value.firstOrNull { it.id == id }?.let { connect(it) } }
        }
        // Nobody waits for a TV that shows something else, also while its music plays on.
        scope.launch { container.onScreen.collect { if (!it) container.together.leave() } }
    }

    /** After "Sign in once more" at the proxy: no waiting for the next try. */
    fun retryNow() = connection.retryNow()

    private suspend fun connect(profile: Profile) {
        val server = container.serverOf(profile) ?: return
        val token = container.profiles.token(profile.id) ?: return
        val capabilities = SessionCapabilities(container.apis, server.address, token)
        val together = container.together
        if (!kids(profile)) container.syncPlay(profile)?.let(together::begin)
        try {
            coroutineScope {
                launch { connection.connected.collectLatest { if (it) together.connected() else together.disconnected() } }
                connection.keep(
                    ServerSession(server.address, token, server.customHeaders),
                    register = { capabilities.report(music = !kids(profile), volume = volume.changeable) },
                    onMessage = { handle(profile, it) },
                )
            }
        } finally {
            together.end()
            // A message for one person is not for the next one.
            notices.clear()
        }
    }

    private fun kids(profile: Profile) = container.settings.profile(profile.id).value.kids

    private suspend fun handle(profile: Profile, message: ServerMessage) {
        GroupMessage.of(message)?.let { return container.together.handle(it) }
        val command = RemoteCommand.of(message) ?: return
        AppLog.i(TAG, "Command: ${command::class.simpleName}")
        try {
            run(profile, command)
        } catch (e: CancellationException) {
            throw e
        } catch (_: ProxyExpiredException) {
            // The app asks to sign in once more by itself.
        } catch (e: Exception) {
            AppLog.w(TAG, "Command failed: ${e::class.simpleName}")
        }
    }

    private suspend fun run(profile: Profile, command: RemoteCommand) {
        when (command) {
            is RemoteCommand.Message -> if (container.onScreen.value) notices.show(command) else AppLog.i(TAG, "Message not shown: the app is not on screen")
            is RemoteCommand.Volume -> volume.change(command)
            is RemoteCommand.Play -> play(profile, command)
            is RemoteCommand.Queue -> queue(profile, command)
            is RemoteCommand.Show -> show(profile, command.itemId)
            is RemoteCommand.TypeText -> if (container.onScreen.value) container.phoneRemote.text?.invoke(command.text)
            else -> target()?.let { control(it, command) } ?: AppLog.i(TAG, "Nothing plays")
        }
    }

    /** The film or channel on the screen; one that was just left may still be there for a moment and does not count. */
    private fun onScreen(): RemoteTarget? = targets.lastOrNull()?.takeIf { app?.destination?.value?.fullScreen == true }?.invoke()

    private fun target(): RemoteTarget? = onScreen() ?: MusicTarget(container).takeIf { container.musicActive.value }

    private fun control(target: RemoteTarget, command: RemoteCommand) {
        val step = container.settings.device.value.seekSeconds * 1_000L
        when (command) {
            RemoteCommand.Pause -> target.pause()
            RemoteCommand.Resume -> target.play()
            RemoteCommand.TogglePause -> target.togglePause()
            RemoteCommand.Stop -> target.stop()
            RemoteCommand.Next -> target.next()
            RemoteCommand.Previous -> target.previous()
            RemoteCommand.Rewind -> target.seekBy(-step)
            RemoteCommand.FastForward -> target.seekBy(step)
            is RemoteCommand.Seek -> target.seekTo(command.positionMs)
            is RemoteCommand.Audio -> target.audio(command.index)
            is RemoteCommand.Subtitle -> target.subtitle(command.index)
            else -> Unit
        }
    }

    private suspend fun play(profile: Profile, command: RemoteCommand.Play) {
        val first = container.library(profile)?.item(command.itemIds[command.startIndex]) ?: return refused("the title was not found")
        if (first.audio && first.kind == ItemKind.OTHER) return playMusic(profile, command)
        val app = app ?: return refused("the app is not on screen")
        val next = when {
            first.kind == ItemKind.CHANNEL -> Destination.LivePlayer(profile.id, first.id)
            first.playable -> Destination.Player(
                profile.id,
                PlayRequest(
                    itemId = first.id, name = first.name, startMs = command.startMs, mediaSourceId = command.mediaSourceId,
                    audioIndex = command.audioIndex, subtitleIndex = command.subtitleIndex,
                    queue = command.itemIds.drop(command.startIndex + 1).take(MAX_QUEUE),
                ),
            )
            else -> return refused("nothing this TV plays")
        }
        if (app.destination.value == next) {
            // The same title once more: from where the sender wants it.
            onScreen()?.let {
                it.seekTo(command.startMs)
                it.play()
            }
        } else if (!app.playFromAfar(next)) {
            refused("not open to this profile")
        }
    }

    private suspend fun songs(profile: Profile, ids: List<String>): List<Song>? {
        if (kids(profile)) return refused("no music in a kids' profile").let { null }
        return container.musicLibrary(profile)?.songs(ids.take(MAX_SONGS))?.takeIf { it.isNotEmpty() }
    }

    private suspend fun playMusic(profile: Profile, command: RemoteCommand.Play) {
        val songs = songs(profile, command.itemIds.drop(command.startIndex)) ?: return
        val before = songs(profile, command.itemIds.take(command.startIndex)).orEmpty()
        val source = container.musicSource(profile) ?: return
        container.music.play(source, before + songs, start = before.size)
        if (command.startMs > 0) container.music.seekTo(command.startMs)
        // On the screen the music has its own page; a film that played ends for it.
        app?.playFromAfar(Destination.NowPlaying(profile.id))
    }

    private suspend fun queue(profile: Profile, command: RemoteCommand.Queue) {
        val first = container.library(profile)?.item(command.itemIds.first()) ?: return refused("the title was not found")
        val music = first.audio && first.kind == ItemKind.OTHER
        val target = onScreen()
        when {
            target != null -> if (music || !first.playable || !target.queue(command.itemIds.take(MAX_QUEUE), command.next)) refused("it does not go with what plays")
            container.musicActive.value -> {
                if (!music) return refused("it does not go with what plays")
                val songs = songs(profile, command.itemIds) ?: return
                val source = container.music.source ?: return
                if (command.next) container.music.playNext(source, songs) else container.music.addToQueue(source, songs)
            }
            else -> play(profile, RemoteCommand.Play(command.itemIds))
        }
    }

    private suspend fun show(profile: Profile, itemId: String) {
        val app = app ?: return
        // A film is not interrupted by somebody looking through the library elsewhere.
        if (app.destination.value.fullScreen) return
        val item = container.library(profile)?.item(itemId) ?: return refused("the title was not found")
        if (item.kind == ItemKind.OTHER || item.kind == ItemKind.PHOTO || item.kind == ItemKind.CHANNEL) return refused("no page for it")
        val page = itemDestination(profile.id, item)
        if (!app.showsNow(page) && !app.openFromAfar(page)) refused("not open to this profile")
    }

    private fun refused(why: String) = AppLog.i(TAG, "Command not carried out: $why")

    private companion object {
        const val TAG = "Remote"

        /** A whole series fits; the rest of an endless list does not have to be carried around. */
        const val MAX_QUEUE = 500
        const val MAX_SONGS = 1_000
    }
}

/** The music, as the target when nothing fills the screen. It also plays on in the background. */
private class MusicTarget(private val container: AppContainer) : RemoteTarget {
    private val music = container.music
    override fun play() = music.resume()
    override fun pause() = music.pause()
    override fun togglePause() = music.toggle()
    override fun stop() = music.stop()
    override fun next() = music.next()
    override fun previous() = music.previous()
    override fun seekTo(positionMs: Long) = music.seekTo(positionMs)
    override fun seekBy(deltaMs: Long) = music.seekTo(music.positionMs + deltaMs)
    override fun audio(index: Int) = Unit
    override fun subtitle(index: Int?) = Unit
}

/** Hands [target] to the dashboard and other apps while this screen plays. */
@Composable
fun RemoteControlled(remote: RemoteControl, target: RemoteTarget) {
    val current by rememberUpdatedState(target)
    DisposableEffect(remote) {
        val provider = { current }
        remote.attach(provider)
        onDispose { remote.detach(provider) }
    }
}
