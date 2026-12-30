package io.github.blackrelaxoo.foyarr

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.AccountResult
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ParentalRating
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.profiles.PinCheck
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.settings.StartScreen
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.network.WakeOnLan
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.player.NextPreload
import io.github.blackrelaxoo.foyarr.details.itemDestination
import io.github.blackrelaxoo.foyarr.home.railEntry
import io.github.blackrelaxoo.foyarr.player.SleepTimer
import io.github.blackrelaxoo.foyarr.profiles.Avatar
import io.github.blackrelaxoo.foyarr.profiles.AvatarChoice
import io.github.blackrelaxoo.foyarr.profiles.AvatarDrawing
import io.github.blackrelaxoo.foyarr.profiles.AvatarSaved
import io.github.blackrelaxoo.foyarr.profiles.NEW_PROFILE
import io.github.blackrelaxoo.foyarr.profiles.PinResetResult
import io.github.blackrelaxoo.foyarr.profiles.forKids
import io.github.blackrelaxoo.foyarr.rail.RailEntry
import io.github.blackrelaxoo.foyarr.search.SystemRequest
import io.github.blackrelaxoo.foyarr.search.SystemSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl

/** Which screen the app shows. Plain state instead of a navigation library for now. */
@Serializable
sealed interface Destination {
    /** First setup, or after signing out of the server. */
    @Serializable
    data object Setup : Destination
    /**
     * [returnTo]: opened from "Sign in once more" on the way there. [address]: the server the
     * sign-in was at, when it is not saved yet.
     */
    @Serializable
    data class Advanced(val returnTo: Destination? = null, val address: String? = null) : Destination

    /** Server set from Advanced options: check it right away. */
    @Serializable
    data object Connect : Destination

    /** "New profile" on the picker, for the server in use. */
    @Serializable
    data object AddProfile : Destination

    /** "New profile" with several servers: which one it is for. */
    @Serializable
    data object ChooseServer : Destination

    /** "Add a server": the first setup again, with a way back. */
    @Serializable
    data object AddServer : Destination

    /** "Servers and profiles": saved servers, the picker's order and what the app opens with. */
    @Serializable
    data object Servers : Destination

    @Serializable
    data class RenameServer(val key: String) : Destination

    /** The proxy session expired; afterwards the app returns to [returnTo]. */
    @Serializable
    data class SignInAgain(val returnTo: Destination) : Destination

    /** "Who's watching?" with [focusId] focused. */
    @Serializable
    data class Profiles(val focusId: String? = null) : Destination

    @Serializable
    data class Pin(val profileId: String, val purpose: PinPurpose) : Destination

    /** "Forgot PIN": the Jellyfin password removes the PIN, then [purpose] continues for [askedFor]. */
    @Serializable
    data class ForgotPin(val profileId: String, val purpose: PinPurpose, val askedFor: String = profileId) : Destination
    @Serializable
    data class ProfileMenu(val profileId: String) : Destination

    /** Foyarr's own profile pictures, from the options or right after the profile was [added]. */
    @Serializable
    data class ChoosePicture(val profileId: String, val added: Boolean = false) : Destination
    @Serializable
    data class Diagnostics(val returnTo: Destination) : Destination

    /** Signed in as a profile: the home screen, with [focusId] focused when a row has it. */
    @Serializable
    data class Home(override val profileId: String, val focusId: String? = null) : ProfileScreen

    /** Settings of this TV and of the profile; Back returns to [returnTo]. [seerr]: on the page of the connection to Seerr, after its sign-in. */
    @Serializable
    data class Settings(override val profileId: String, val returnTo: Destination, val seerr: Boolean = false) : ProfileScreen

    /** A newer Foyarr: what is new, and its installation (A2). */
    @Serializable
    data class Update(override val profileId: String) : ProfileScreen

    /** A film playing. After "Sign in once more" it continues at [PlayRequest.startMs]. */
    @Serializable
    data class Player(override val profileId: String, val request: PlayRequest) : ProfileScreen

    /** A curated page: Films, Series, or the page of one genre. */
    @Serializable
    data class Page(override val profileId: String, val scope: PageScope) : ProfileScreen

    /** Episodes of the library's series that air soon, by day (N11). */
    @Serializable
    data class ComingSoon(override val profileId: String) : ProfileScreen

    /** My list: the profile's Jellyfin favourites. */
    @Serializable
    data class MyList(override val profileId: String) : ProfileScreen

    /** Search; [query] is typed in already when the TV's own search sent it. */
    @Serializable
    data class Search(override val profileId: String, val query: String? = null) : ProfileScreen

    /** Details of a film, episode, series or collection; [preview] is shown until the details arrive. */
    @Serializable
    data class Details(override val profileId: String, val itemId: String, val preview: MediaItem? = null) : ProfileScreen

    /** Titles the server does not have yet, through Seerr (S5). */
    @Serializable
    data class Discover(override val profileId: String) : ProfileScreen

    /** One title of Seerr's, by TMDB's number: what it is, what became of it, and "Request"; [preview] is shown until the rest arrives. */
    @Serializable
    data class Outside(override val profileId: String, val kind: SeerrKind, val id: Int, val preview: MediaItem? = null) : ProfileScreen

    /** The sign-in at the proxy in front of a Seerr connected directly; afterwards the app returns to [returnTo]. */
    @Serializable
    data class SeerrSignIn(val profileId: String, val returnTo: Destination) : Destination

    @Serializable
    data class Person(override val profileId: String, val personId: String, val name: String) : ProfileScreen

    /** The large genre picker of Films or Series. */
    @Serializable
    data class Genres(override val profileId: String, val films: Boolean, val libraryId: String? = null) : ProfileScreen

    /** Films (or Series) A to Z: the complete grid. */
    @Serializable
    data class Browse(override val profileId: String, val films: Boolean, val libraryId: String? = null, val genre: String? = null) : ProfileScreen

    /** My media: every library, or the contents of [folder]. */
    @Serializable
    data class MyMedia(override val profileId: String, val folder: MediaItem? = null) : ProfileScreen

    /** Live TV: what is on, what comes, the channels. */
    @Serializable
    data class LiveTv(override val profileId: String) : ProfileScreen
    @Serializable
    data class Guide(override val profileId: String) : ProfileScreen
    @Serializable
    data class Recordings(override val profileId: String) : ProfileScreen

    /** Watching a channel. */
    @Serializable
    data class LivePlayer(override val profileId: String, val channelId: String) : ProfileScreen

    /** Music: curated rows; behind them the complete lists, one album (artist, playlist, genre), and what plays. */
    @Serializable
    data class Music(override val profileId: String) : ProfileScreen
    @Serializable
    data class MusicLists(override val profileId: String, val list: io.github.blackrelaxoo.foyarr.core.data.music.MusicList) : ProfileScreen
    @Serializable
    data class MusicItem(override val profileId: String, val itemId: String, val preview: MediaItem? = null) : ProfileScreen
    @Serializable
    data class NowPlaying(override val profileId: String) : ProfileScreen

    /** Photos: the photo libraries, or the albums and photos in [folder]. */
    @Serializable
    data class Photos(override val profileId: String, val folder: MediaItem? = null) : ProfileScreen

    /** Photos on the whole screen: from [startId] by hand, or without it as a slideshow of everything in the folder. */
    @Serializable
    data class Slideshow(override val profileId: String, val folderId: String, val startId: String? = null) : ProfileScreen

    /** Fills the screen with something playing: no rail, clock, server status or screensaver of the menus over it. */
    val fullScreen: Boolean get() = this is Player || this is LivePlayer || this is Slideshow

    /** Has its own sound, so the music stops for it. */
    val hasSound: Boolean get() = this is Player || this is LivePlayer
}

/** A screen of a signed-in profile. */
sealed interface ProfileScreen : Destination {
    val profileId: String
}

/**
 * What to play and where to start. [mediaSourceId], [audioIndex] and [subtitleIndex] are the
 * choices of the details page (null: Jellyfin's defaults); [queue] follows after the item.
 */
@Serializable
data class PlayRequest(
    val itemId: String,
    val name: String,
    val startMs: Long,
    val mediaSourceId: String? = null,
    val audioIndex: Int? = null,
    val subtitleIndex: Int? = null,
    val queue: List<String> = emptyList(),
    /** Cinema mode: this is an intro or trailer, and [main] is the film that follows. */
    val main: PlayRequest? = null,
    /** Cinema mode: the server was asked for intros already (or none are wanted). */
    val introsChecked: Boolean = false,
    /** An episode seen before: its series, for the question "Watch again?" (W18). */
    val seenSeries: String? = null,
    /** Opened because the group watches it: a number that tells two times of the same title apart, or [REJOINS]. */
    val group: Int = 0,
) {
    companion object {
        /** Playback in a group met the proxy's sign-in; the group may have gone on since. */
        const val REJOINS = -1
    }
}

/** Plays this title where it stopped, or from the beginning. */
fun MediaItem.playRequest(fromStart: Boolean = false, queue: List<String> = emptyList()) = PlayRequest(
    itemId = id,
    name = name,
    startMs = if (fromStart || !resumable) 0 else positionTicks / 10_000,
    queue = queue,
    seenSeries = seriesId.takeIf { kind == ItemKind.EPISODE && played },
)

enum class PinPurpose {
    /** Before entering a locked profile. */
    UNLOCK,

    /** Before the options of a locked profile. */
    OPTIONS,

    /** Choosing a new PIN (twice). */
    CHOOSE,

    /** Before removing (signing out) a locked profile. */
    REMOVE,

    /** Before "Remove server", once for every locked profile of that server. */
    SIGN_OUT,

    /** Before "Reset app", once for every locked profile. */
    RESET,

    /** Leaving a kids' profile (C4): the PIN of any adult's profile. */
    LEAVE_KIDS,

    /** Closing the app from a kids' profile: the PIN of any adult's profile. */
    CLOSE_APP,

    /** The options of a kids' profile without a PIN of its own: the PIN of any adult's profile. */
    KIDS_OPTIONS,

    /** Making a profile without a PIN a kids' profile: the PIN of a Jellyfin admin's profile. */
    KIDS_ON,
}

/** Asked for from the profile's options, so Back returns there. */
val PinPurpose.fromMenu: Boolean get() = this == PinPurpose.CHOOSE || this == PinPurpose.REMOVE || this == PinPurpose.KIDS_ON

/** Whose PIN [PinPurpose] asks for: the profile's own, or an adult's. */
val PinPurpose.adult: Boolean get() = this == PinPurpose.LEAVE_KIDS || this == PinPurpose.CLOSE_APP || this == PinPurpose.KIDS_OPTIONS || this == PinPurpose.KIDS_ON

/** What stands between a profile and "Kids' profile: on". */
enum class KidsSwitch {
    /** Switched, or on its way through a PIN. */
    DONE,

    /** Nobody could leave it again: an adult's profile needs a PIN first. */
    NEEDS_ADULT_PIN,

    /** Only an admin's PIN or the profile's own may switch it, and there is neither. */
    NEEDS_ADMIN_PIN,

    /** Jellyfin limits nothing for this user: say so and ask once more. */
    NO_AGE_LIMIT,

    /** The server did not answer. */
    NO_ANSWER,
}

/** [saved]: what Android kept of this screen when it closed the app in the background. */
class AppViewModel(private val container: AppContainer, saved: SavedStateHandle? = null) : ViewModel() {
    private val mutableDestination = MutableStateFlow<Destination>(Destination.Setup)
    val destination: StateFlow<Destination> = mutableDestination.asStateFlow()

    /**
     * The app just opened straight into a profile it knows no rows of, and shows its start screen
     * until there are some. With rows from the last time the home screen shows at once: they are read
     * within a moment, and a start screen in between made the start slower (docs/AUDIT.md).
     */
    var starting by mutableStateOf(false)
        private set

    fun started() {
        starting = false
    }

    /** The background image: what the focused or chosen person watched last. */
    private val mutableBackdrop = MutableStateFlow<HttpUrl?>(null)
    val backdrop: StateFlow<HttpUrl?> = mutableBackdrop.asStateFlow()

    /** Increased for every new sign-in screen, so it gets a fresh ViewModel. */
    var signInGeneration = 0
        private set

    init {
        // Any request that meets the proxy's sign-in means the proxy session expired.
        viewModelScope.launch {
            container.proxyMonitor.challenges.collect {
                val current = destination.value
                val signedInScreen = current is Destination.Profiles || current is ProfileScreen ||
                    current is Destination.Pin || current is Destination.ProfileMenu || current is Destination.ChoosePicture || current is Destination.Diagnostics ||
                    current is Destination.ForgotPin
                if (container.servers.server.value != null && signedInScreen) go(Destination.SignInAgain(resumePoint?.takeIf { current.fullScreen }?.invoke() ?: current))
            }
        }
    }

    /**
     * Android closed the app in the background and the picker is open since; nobody has come in yet.
     * If a child was in, the others are still behind an adult's PIN (C4).
     */
    private var reopened = Place.closed(saved)

    /** Where the person was then: the same profile returns there, another one drops it. */
    private var waiting: Place? = Place.of(saved)

    /** The profile a child chose on that picker: it opens once an adult's PIN was typed. */
    private var chosen: String? = null

    /**
     * Where the app opens: the setup without a server; otherwise "Who's watching?", or straight into
     * a profile when the setting says so (C3 and PARITY "start with the last account"). Closed by
     * Android in the background it always asks, whatever the setting says (owner, 2026-12-24).
     */
    private fun start() {
        val server = container.servers.server.value ?: return go(Destination.Setup)
        val all = container.profiles.profiles.value
        val last = container.profiles.lastUsed()
        // Opened by the TV's search: that asks who is watching, whatever the settings say.
        container.systemRequests.value?.takeIf { all.isNotEmpty() }?.let { request ->
            container.systemRequests.value = null
            return fromSystem(request)
        }
        if (reopened) return backToProfiles(waiting?.profileId ?: last?.id)
        // Nobody is in, also when this process has seen someone before.
        container.activeProfileId = null
        container.session.set(container.serverSession(server))
        val picker = Destination.Profiles(last?.id)
        // The app was closed inside a kids' profile: closing it is no way out (C4).
        kidsInside()?.let { kid -> return if (kid.locked) go(Destination.Pin(kid.id, PinPurpose.UNLOCK)) else enter(kid) }
        when (container.settings.device.value.startScreen) {
            StartScreen.AUTO -> all.singleOrNull()?.takeUnless { it.locked }?.let(::enter) ?: go(picker)
            StartScreen.ALWAYS_ASK -> go(picker)
            StartScreen.LAST_PROFILE -> when {
                last == null -> go(picker)
                last.locked -> go(Destination.Pin(last.id, PinPurpose.UNLOCK))
                else -> enter(last)
            }
        }
    }

    fun go(next: Destination) {
        val target = kidsInside()?.let { kid -> if (allowedInside(kid, next)) next else Destination.Pin(kid.id, PinPurpose.LEAVE_KIDS) } ?: next
        if (target != mutableDestination.value) signInGeneration++
        starting = false
        // Nobody is signed in on the picker, and music would play over a film.
        if (target is Destination.Profiles || target is Destination.Setup) container.stopMusic() else if (target.hasSound) container.pauseMusic()
        mutableDestination.value = target
    }

    /** The kids' profile the TV is in, also after a restart; null once an adult left it. */
    private fun kidsInside(): Profile? {
        val id = container.settings.device.value.kidsInside ?: return null
        if (!container.settings.profile(id).value.kids) return null
        return container.profiles.profiles.value.firstOrNull { it.id == id }
    }

    /**
     * What a kids' profile may show: its own screens without settings and libraries' folders, the
     * proxy's sign-in, and the PINs that lead out. Everything else asks for an adult's PIN, so a
     * new screen is closed to children until it is allowed here.
     */
    private fun allowedInside(kid: Profile, next: Destination): Boolean = when (next) {
        is Destination.Settings, is Destination.MyMedia, is Destination.Update -> false
        // Channels, songs and photos carry no age rating the server could check.
        is Destination.Music, is Destination.MusicLists, is Destination.MusicItem, is Destination.NowPlaying, is Destination.Photos, is Destination.Slideshow -> false
        is Destination.LiveTv, is Destination.Guide, is Destination.Recordings, is Destination.LivePlayer -> false
        // Seerr knows every film there is, whatever its age rating.
        is Destination.Discover, is Destination.Outside -> false
        is ProfileScreen -> next.profileId == kid.id
        is Destination.Profiles -> reopened
        is Destination.Pin -> when (next.purpose) {
            PinPurpose.UNLOCK -> next.profileId == kid.id || (reopened && isAdult(next.profileId))
            PinPurpose.LEAVE_KIDS, PinPurpose.CLOSE_APP -> next.profileId == kid.id
            else -> false
        }
        is Destination.ForgotPin -> next.purpose == PinPurpose.LEAVE_KIDS || next.purpose == PinPurpose.CLOSE_APP || (next.purpose == PinPurpose.UNLOCK && (next.profileId == kid.id || (reopened && isAdult(next.profileId))))
        is Destination.SignInAgain -> true
        else -> false
    }

    /** Profiles whose PIN counts as an adult's: every profile with a PIN that is not a kids' profile. */
    fun adults(): List<Profile> = container.profiles.profiles.value.filter { it.locked && !container.settings.profile(it.id).value.kids }

    private fun isAdult(profileId: String) = adults().any { it.id == profileId }

    private suspend fun admins(adults: List<Profile>): List<Profile> = withContext(Dispatchers.IO) {
        adults.filter { adult -> runCatching { container.library(adult)?.isAdministrator() }.getOrNull() == true }
    }

    /** The admins found when the kids' switch was pressed; their PINs are asked next. */
    private var kidsAdmins: List<Profile> = emptyList()

    fun checkAdultPin(profile: Profile, purpose: PinPurpose, pin: String): PinCheck {
        val adults = if (purpose == PinPurpose.KIDS_ON) kidsAdmins else adults().filter { it.id != profile.id }
        return container.profiles.checkAdultPin(profile.id, adults.map { it.id }, pin)
    }

    /**
     * "Kids' profile" in the profile's options (C4). Turning it off needs nothing more: the options
     * of a kids' profile were opened with a PIN already. [confirmed]: also without an age limit.
     */
    suspend fun switchKids(profile: Profile, on: Boolean, confirmed: Boolean): KidsSwitch {
        if (!on) {
            setKids(profile, false)
            return KidsSwitch.DONE
        }
        val adults = adults().filter { it.id != profile.id }
        if (adults.isEmpty()) return KidsSwitch.NEEDS_ADULT_PIN
        val own = profile.locked && profile.id in verified
        if (!own) {
            kidsAdmins = admins(adults)
            if (kidsAdmins.isEmpty()) return KidsSwitch.NEEDS_ADMIN_PIN
        }
        if (!confirmed) {
            val rating = try {
                withContext(Dispatchers.IO) { container.library(profile)?.parentalRating() }
            } catch (_: ProxyExpiredException) {
                null // The app asks to sign in once more.
            }
            when (rating) {
                ParentalRating.LIMITED -> Unit
                ParentalRating.NONE -> return KidsSwitch.NO_AGE_LIMIT
                ParentalRating.UNKNOWN, null -> return KidsSwitch.NO_ANSWER
            }
        }
        if (own) setKids(profile, true) else go(Destination.Pin(profile.id, PinPurpose.KIDS_ON))
        return KidsSwitch.DONE
    }

    private fun setKids(profile: Profile, on: Boolean) {
        container.settings.updateProfile(profile.id) { it.copy(kids = on) }
        // A pig with a cigar is nothing for a child.
        val picture = AvatarChoice.of(container.profiles.profiles.value.firstOrNull { it.id == profile.id }?.avatar)
        if (on && picture != null && !picture.avatar.forKids) viewModelScope.launch { choosePicture(profile, picture.copy(avatar = Avatar.BEAR)) }
        AppLog.i(TAG, if (on) "Kids' profile switched on" else "Kids' profile switched off")
    }

    /** Where Back leads from the library's screens: the screens opened before, home at the bottom. */
    private val history = ArrayDeque<Destination>()

    /** Opens [next] on top of the current screen; Back returns. */
    fun open(next: Destination) {
        val current = mutableDestination.value
        if (current is ProfileScreen && !current.fullScreen) history.addLast(current)
        if (history.size > MAX_HISTORY) {
            history.removeFirst()
            dropped++
        }
        go(next)
    }

    /** Screens dropped from the bottom of [history], so the others keep their depth. */
    private var dropped = 0

    /** Names for the saved state (scroll position, focus) of each screen Back can lead to, by depth. */
    private val screenKeys = mutableMapOf<Pair<Int, Destination>, String>()
    private val screenKeyPrefix = java.util.UUID.randomUUID().toString()
    private var screenKeyCount = 0

    /** The name of [screen]'s saved state; a screen opened anew gets a new one and starts fresh. */
    fun screenKey(screen: Destination): String = screenKeys.getOrPut(dropped + history.size to screen) { "$screenKeyPrefix-${screenKeyCount++}" }

    /** Names of saved states nothing leads to any more, besides those [forgetScreens] finds itself. */
    private val abandoned = mutableListOf<String>()

    /** Forgets the screens Back can no longer lead to and returns their names. */
    fun forgetScreens(): List<String> {
        val gone = screenKeys - reachable(history, mutableDestination.value)
        screenKeys -= gone.keys
        return (gone.values + abandoned).also { abandoned.clear() }
    }

    /** [screen] on top of [stack] and every screen Back leads to from there, with their depth. */
    private fun reachable(stack: List<Destination>, screen: Destination): Set<Pair<Int, Destination>> {
        val found = mutableSetOf<Pair<Int, Destination>>()
        fun add(depth: Int, screen: Destination) {
            if (found.add(depth to screen)) below(screen).forEach { add(depth, it) }
        }
        stack.forEachIndexed { index, below -> add(dropped + index, below) }
        add(dropped + stack.size, screen)
        return found
    }

    /**
     * What Android gets to keep in case it closes the app: where the signed-in person is, or, while
     * the picker still waits for somebody, where they were before.
     */
    private fun place(): Place? {
        waiting?.let { return it }
        val id = container.activeProfileId?.takeIf { id -> container.profiles.profiles.value.any { it.id == id } } ?: return null
        val stack = history.toMutableList()
        val current = mutableDestination.value.let { (it as? Destination.SignInAgain)?.returnTo ?: it }
        // What plays ends in the background: the screen it was started from.
        val shown = if (!current.fullScreen) current else {
            val from = stack.removeLastOrNull()
            if (current is Destination.Player) afterPlayback(id, current.request.main?.itemId ?: current.request.itemId, from) else from ?: Destination.Home(id)
        }
        val owner = (shown as? Destination.Diagnostics)?.returnTo ?: shown
        // Anything else is on the way out, such as the question for a PIN: that starts at home again.
        val inside = (owner as? ProfileScreen)?.profileId == id
        if (!inside) stack.clear()
        val top = if (inside) shown else Destination.Home(id)
        return Place(id, top, stack, dropped, reachable(stack, top).mapNotNull { at -> screenKeys[at]?.let { Place.Key(at.first, at.second, it) } })
    }

    /** The screens Back leads to from [screen] besides the [history]. */
    private fun below(screen: Destination): List<Destination> = when (screen) {
        is Destination.Settings -> listOf(screen.returnTo)
        is Destination.Diagnostics -> listOf(screen.returnTo)
        is Destination.SignInAgain -> listOf(screen.returnTo)
        is Destination.RenameServer -> listOf(Destination.Servers)
        Destination.AddServer -> listOfNotNull(addServerFrom)
        Destination.AddProfile -> listOf(Destination.ChooseServer)
        is Destination.Advanced -> screen.returnTo?.let { listOf(Destination.SignInAgain(it)) } ?: listOf(Destination.Setup, Destination.AddServer)
        is Destination.Pin -> if (screen.purpose.fromMenu) listOf(Destination.ProfileMenu(screen.profileId)) else emptyList()
        is Destination.ForgotPin -> listOf(Destination.Pin(screen.askedFor, screen.purpose))
        is Destination.ChoosePicture -> if (screen.added) emptyList() else listOf(Destination.ProfileMenu(screen.profileId))
        else -> emptyList()
    }

    /** Where "Add a server" was opened: the servers list or the choice of server for a new profile. */
    private var addServerFrom: Destination? = null

    fun addServer() {
        addServerFrom = destination.value.takeIf { it == Destination.Servers || it == Destination.ChooseServer }
        go(Destination.AddServer)
    }

    /** Back from "Add a server" and "New profile": the list it was opened from, or the "+" of the picker. */
    fun leaveAdding() {
        val from = if (destination.value == Destination.AddServer) addServerFrom else Destination.ChooseServer.takeIf { container.servers.servers.value.size > 1 }
        if (from != null) go(from) else backToProfiles(NEW_PROFILE)
    }

    /** Back from the PIN pad: the profile's options where it was opened there, home for a child, else the picker. */
    fun leavePin(pin: Destination.Pin) = when {
        pin.purpose == PinPurpose.LEAVE_KIDS || pin.purpose == PinPurpose.CLOSE_APP -> stayInKids(pin.profileId)
        pin.purpose.fromMenu -> go(Destination.ProfileMenu(pin.profileId))
        else -> backToProfiles(pin.profileId)
    }

    /** No adult's PIN: back to the child's home, or to the picker or the child's own PIN if nobody is in yet. */
    private fun stayInKids(kidId: String) {
        val asked = chosen
        chosen = null
        val kid = container.profiles.profiles.value.firstOrNull { it.id == kidId }
        when {
            reopened -> go(Destination.Profiles(asked ?: kidId))
            container.activeProfileId == kidId || kid == null -> go(Destination.Home(kidId))
            else -> choose(kid)
        }
    }

    /** The guide from a channel: the one the channel was chosen in, if it was. */
    fun liveGuide(profileId: String) {
        if (history.lastOrNull() is Destination.Guide) back(profileId) else open(Destination.Guide(profileId))
    }

    /** Back from a library screen: the screen before it, or home. */
    fun back(profileId: String) {
        go(history.removeLastOrNull() ?: Destination.Home(profileId))
    }

    /**
     * The rail entry of [current]: its own, or for details and people the section they were
     * opened from.
     */
    fun railSection(current: Destination): RailEntry =
        current.railEntry() ?: history.asReversed().firstNotNullOfOrNull { it.railEntry() } ?: RailEntry.HOME

    /** Text typed on the phone's remote with no field on screen: a search in the profile on screen. */
    fun searchFor(text: String) {
        val current = destination.value
        if (current is ProfileScreen && !current.fullScreen) section(current.profileId, Destination.Search(current.profileId, text))
    }

    /** A rail entry: Home, Films, Series, My list, My media or Search. Back from there leads home. */
    fun section(profileId: String, next: Destination) {
        history.clear()
        if (next !is Destination.Home) history.addLast(Destination.Home(profileId))
        go(next)
    }

    fun showBackdrop(url: HttpUrl?) {
        mutableBackdrop.value = url
    }

    fun saveAdvanced(config: ServerConfig) {
        val saved = container.servers.save(config)
        container.session.set(container.serverSession(saved))
        // Everybody is known already after "Sign in once more": only the way to the server is new.
        val returnTo = (destination.value as? Destination.Advanced)?.returnTo
        go(if (returnTo != null) Destination.SignInAgain(returnTo) else Destination.Connect)
    }

    /** "+" on the picker: a new profile on the server in use, or first the choice of server. */
    fun addProfile() {
        if (container.servers.servers.value.size > 1) go(Destination.ChooseServer) else go(Destination.AddProfile)
    }

    /** A new profile on the server with [key]. */
    fun addProfileOn(key: String) {
        useServer(key)
        go(Destination.AddProfile)
    }

    /** Makes a saved server the one in use, on the picker (nobody is signed in). */
    private fun useServer(key: String) {
        container.servers.select(key)
        container.servers.server.value?.let { container.session.set(container.serverSession(it)) }
    }

    fun renameServer(key: String, name: String) {
        container.servers.update(key) { it.copy(label = name.trim().takeIf(String::isNotEmpty)) }
        go(Destination.Servers)
    }

    fun moveServer(key: String, by: Int) = container.servers.move(key, by)

    /**
     * "Remove server", from the servers list, the profile menu, Settings → Server or Diagnostics:
     * every locked profile of that server asks its PIN, then [signOutOfServer] removes it.
     */
    fun removeServer(key: String) {
        useServer(key)
        requestServerSignOut()
    }


    /** A profile was added: a picture for it if it has none, then the picker with it focused. */
    fun profileAdded(profile: Profile) =
        go(if (profile.imageTag == null && profile.avatar == null) Destination.ChoosePicture(profile.id, added = true) else Destination.Profiles(profile.id))

    /**
     * One of Foyarr's own pictures for [profile]: stored as its picture in Jellyfin, so that other apps
     * show it too, and in any case here.
     */
    suspend fun choosePicture(profile: Profile, choice: AvatarChoice): AvatarSaved {
        val address = container.serverOf(profile)?.address
        val token = container.profiles.token(profile.id)
        val result = if (address == null || token == null) null else {
            val png = withContext(Dispatchers.Default) { AvatarDrawing.png(choice) }
            container.accounts(address).setPicture(profile.id, token, png)
        }
        container.profiles.setAvatar(profile.id, choice.toString(), (result as? AccountResult.Success)?.value)
        return when (result) {
            is AccountResult.Success -> AvatarSaved.EVERYWHERE
            AccountResult.NotAllowed -> AvatarSaved.ONLY_HERE
            else -> AvatarSaved.NO_ANSWER
        }
    }

    /** OK on a profile tile. */
    fun choose(profile: Profile) {
        val kid = kidsInside()
        when {
            // Only an adult's own PIN is as good as any adult's.
            kid != null && kid.id != profile.id && !isAdult(profile.id) -> {
                chosen = profile.id
                go(Destination.Pin(kid.id, PinPurpose.LEAVE_KIDS))
            }
            profile.locked -> go(Destination.Pin(profile.id, PinPurpose.UNLOCK))
            else -> enter(profile)
        }
    }

    /** Opens the profile's options; a locked profile asks for its PIN first. */
    fun options(profile: Profile) {
        val kids = container.settings.profile(profile.id).value.kids
        go(
            when {
                profile.locked -> Destination.Pin(profile.id, PinPurpose.OPTIONS)
                kids && adults().isNotEmpty() -> Destination.Pin(profile.id, PinPurpose.KIDS_OPTIONS)
                else -> Destination.ProfileMenu(profile.id)
            },
        )
    }

    /**
     * Profiles whose PIN was entered for the options or sign-out flow now on screen. Removing such
     * a profile asks no second time. Cleared on the picker and when a profile is entered, so
     * signing out from inside a profile always asks.
     */
    private val verified = mutableSetOf<String>()

    /** The PIN was right (or there is none): continue with what [purpose] asked for. */
    fun unlocked(profile: Profile, purpose: PinPurpose) {
        if (purpose != PinPurpose.UNLOCK && purpose != PinPurpose.CHOOSE) verified += profile.id
        when (purpose) {
            PinPurpose.UNLOCK -> enter(profile)
            PinPurpose.OPTIONS -> go(Destination.ProfileMenu(profile.id))
            PinPurpose.CHOOSE -> go(Destination.Profiles(profile.id))
            PinPurpose.REMOVE -> removeProfile(profile)
            PinPurpose.SIGN_OUT -> requestServerSignOut()
            PinPurpose.RESET -> requestReset()
            PinPurpose.LEAVE_KIDS -> {
                container.settings.updateDevice { it.copy(kidsInside = null) }
                val next = container.profiles.profiles.value.firstOrNull { it.id == chosen }
                chosen = null
                backToProfiles(next?.id ?: profile.id)
                next?.let(::choose)
            }
            PinPurpose.CLOSE_APP -> closeApp()
            PinPurpose.KIDS_OPTIONS -> go(Destination.ProfileMenu(profile.id))
            PinPurpose.KIDS_ON -> {
                setKids(profile, true)
                backToProfiles(profile.id)
            }
        }
    }

    /**
     * "Forgot PIN": checks [password] with Jellyfin by signing in as the profile's user. If it is
     * right, the new token replaces the old one (whose session is ended) and the PIN is removed.
     */
    suspend fun resetPin(profile: Profile, password: String): PinResetResult = withContext(Dispatchers.IO) {
        val server = container.serverOf(profile) ?: return@withContext PinResetResult.FAILED
        val accounts = container.accounts(server.address)
        when (val result = accounts.signIn(profile.name, password)) {
            is AccountResult.Success -> {
                if (result.value.id != profile.id) return@withContext PinResetResult.WRONG_PASSWORD
                val old = container.profiles.token(profile.id)
                container.profiles.save(profile, result.value.token)
                container.profiles.setPin(profile.id, null)
                if (old != null && old != result.value.token) accounts.signOut(old)
                PinResetResult.DONE
            }
            AccountResult.WrongCredentials -> PinResetResult.WRONG_PASSWORD
            else -> PinResetResult.FAILED
        }
    }

    /** "Forgot PIN" worked: the profile has no PIN any more; continue as if it had been typed. */
    fun pinReset(profile: Profile, purpose: PinPurpose) {
        AppLog.i(TAG, "PIN removed with the Jellyfin password")
        unlocked(profile.copy(pin = null), purpose)
    }

    fun enter(profile: Profile) {
        val server = container.serverOf(profile) ?: return go(Destination.Setup)
        container.servers.select(server.key)
        verified.clear()
        container.profiles.markUsed(profile.id)
        container.session.set(ServerSession(server.address, container.profiles.token(profile.id), server.customHeaders))
        container.activeProfileId = profile.id
        val kids = container.settings.profile(profile.id).value.kids
        container.settings.updateDevice { it.copy(kidsInside = profile.id.takeIf { kids }) }
        container.speed.profileChosen()
        container.syncPositions(profile)
        history.clear()
        reopened = false
        val place = waiting
        waiting = null
        val asked = wanted
        wanted = null
        if (asked != null) {
            place?.keys?.mapTo(abandoned) { it.name }
            openWanted(profile, asked)
        } else if (place?.profileId == profile.id) {
            // Closed by Android in the background: back where the same person was.
            history.addAll(place.history)
            dropped = place.dropped
            place.keys.forEach { screenKeys[it.depth to it.screen] = it.name }
            go(place.screen)
        } else {
            place?.keys?.mapTo(abandoned) { it.name }
            go(Destination.Home(profile.id))
        }
    }

    /** True once the person closed the app; the screen then ends its activity. */
    var closing by mutableStateOf(false)
        private set

    /**
     * Back twice on Home. Out of a kids' profile only with an adult's PIN, and that profile stays
     * the one the app opens with: closing it is no way out (C4).
     */
    fun leaveApp() {
        val kid = kidsInside()
        if (kid != null && adults().any { it.id != kid.id }) go(Destination.Pin(kid.id, PinPurpose.CLOSE_APP)) else closeApp()
    }

    private fun closeApp() {
        container.stopMusic()
        closing = true
    }

    /** Back from a profile's screens to the picker; nobody is signed in on the TV then. */
    fun backToProfiles(focusId: String?) {
        kidsInside()?.let { kid ->
            // Without an adult's PIN on this TV there is nothing to ask for.
            val adult = adults().any { it.id != kid.id }
            if (adult && !reopened) return go(Destination.Pin(kid.id, PinPurpose.LEAVE_KIDS))
            if (!adult) container.settings.updateDevice { it.copy(kidsInside = null) }
        }
        verified.clear()
        history.clear()
        container.activeProfileId = null
        container.servers.server.value?.let { container.session.set(container.serverSession(it)) }
        go(Destination.Profiles(focusId))
    }

    /** Remove profile or sign out: a locked profile asks for its PIN first. */
    fun requestRemove(profile: Profile) {
        if (profile.locked && profile.id !in verified) go(Destination.Pin(profile.id, PinPurpose.REMOVE)) else removeProfile(profile)
    }

    /** The profiles of the server in use. */
    private fun profilesOfServer(): List<Profile> {
        val key = container.servers.server.value?.key ?: return emptyList()
        return container.profiles.profiles.value.filter { container.serverOf(it)?.key == key }
    }

    /** "Sign out of this server" removes its profiles, so every locked one asks for its PIN first. */
    fun requestServerSignOut() {
        val next = profilesOfServer().firstOrNull { it.locked && it.id !in verified }
        if (next != null) go(Destination.Pin(next.id, PinPurpose.SIGN_OUT)) else signOutOfServer()
    }

    /** The last playback's reports; the film grid waits for the stop report before it reloads. */
    var lastPlayback: Job? = null
        private set

    /** Plays [item] where it stopped, or from the beginning with [fromStart] ("Start over"). */
    fun play(profile: Profile, item: MediaItem, fromStart: Boolean = false) =
        play(profile.id, item.playRequest(fromStart))

    fun play(profileId: String, request: PlayRequest) = open(Destination.Player(profileId, request))

    /** Episodes that started on their own, in a row, without any key press; after three the player asks. */
    var idleEpisodes = 0

    /** The title playing was suggested after a film and started on its own; no key was pressed since (W21). */
    var suggestedAlone = false

    /** Series already asked about "Watch again?" while the app runs (W18). */
    val seenAsked = mutableSetOf<String>()

    /** The sleep timer (W5): it carries on into the next episode and ends when playing ends. */
    var sleep: SleepTimer? = null

    /** "No sound?" (W9): the server converts the sound; carries on into the next episode and ends when playing ends. */
    var soundFromServer = false

    /** The next episode, got ready during the credits (W4); handed to the next player or dropped. */
    var preload: NextPreload? = null

    /**
     * "Play" from the dashboard or another Jellyfin app: [next] on top of what is shown, or in place
     * of what plays. False when this profile could not open it here, or nobody is in a profile's
     * screens now; a command never brings up the question for a PIN.
     */
    fun playFromAfar(next: Destination): Boolean {
        if (!opensHere(next)) return false
        idleEpisodes = 0
        suggestedAlone = false
        if (!showsNow(next)) open(next)
        return true
    }

    /** The menu of the group this TV watches with (SyncPlay) is open, over whatever is on screen. */
    var togetherMenu by mutableStateOf(false)

    /** "Show this title" from another Jellyfin app. */
    fun openFromAfar(next: Destination): Boolean = opensHere(next).also { if (it) open(next) }

    private fun opensHere(next: Destination): Boolean {
        val current = destination.value as? ProfileScreen ?: return false
        if ((next as? ProfileScreen)?.profileId != current.profileId) return false
        return kidsInside()?.let { allowedInside(it, next) } ?: true
    }

    /** [page] is on screen already, whatever it was opened with. */
    fun showsNow(page: Destination): Boolean {
        val current = destination.value
        return current == page || (current is Destination.Details && page is Destination.Details && current.itemId == page.itemId) ||
            (current is Destination.MusicItem && page is Destination.MusicItem && current.itemId == page.itemId)
    }

    /** The next episode (or queued title) replaces the one that ended; Back still returns to where playing started. */
    fun playNext(profileId: String, request: PlayRequest, reports: Job?) {
        lastPlayback = reports
        go(Destination.Player(profileId, request))
    }

    /** Cinema mode: the intros, or the film after them, take the player's place. */
    fun replacePlayer(profileId: String, request: PlayRequest) = go(Destination.Player(profileId, request))

    /** Back, the end of the film, or the app went to the background: where playing started, with the title focused. */
    fun playbackEnded(profileId: String, itemId: String, reports: Job?) {
        lastPlayback = reports
        forgetPlayback()
        val next = afterPlayback(profileId, itemId, history.removeLastOrNull())
        // Home looks for the title once per visit, and this is a new one.
        if (next is Destination.Home) screenKeys.remove(dropped + history.size to next)?.let(abandoned::add)
        go(next)
    }

    /** What only counts from one title to the next. */
    private fun forgetPlayback() {
        sleep = null
        suggestedAlone = false
        soundFromServer = false
        preload?.cancel()
        preload = null
    }

    /** Where playing [itemId] leads back to: the screen it was started [from]; at home the title has the focus. */
    private fun afterPlayback(profileId: String, itemId: String, from: Destination?): Destination =
        if (from is Destination.Home || from == null) Destination.Home(profileId, itemId) else from

    /**
     * Where "Sign in once more" leads back to from what plays: the film at the place it has reached.
     * Asked the moment the proxy refuses, because the player's screen is gone right after.
     */
    var resumePoint: (() -> Destination)? = null

    /** The proxy session expired during playback: sign in once more, then continue at [positionMs]. */
    fun playbackInterrupted(profileId: String, request: PlayRequest, positionMs: Long) =
        go(Destination.SignInAgain(Destination.Player(profileId, request.copy(startMs = positionMs))))

    /** After "Sign in once more": back where the person was, signed in as the same profile. */
    fun returnAfterSignIn(returnTo: Destination) {
        val profileId = (returnTo as? ProfileScreen)?.profileId
        val server = profileId?.let { id -> container.profiles.profiles.value.firstOrNull { it.id == id } }?.let(container::serverOf)
        if (profileId != null && server != null) {
            container.session.set(ServerSession(server.address, container.profiles.token(profileId), server.customHeaders))
            // Positions kept while the proxy session was gone go out now.
            container.profiles.profiles.value.firstOrNull { it.id == profileId }?.let(container::syncPositions)
            container.musicSignedInAgain()
            container.remote.retryNow()
        }
        // The TV's search asked for something meanwhile: that comes first, and it asks who is watching.
        if (wanted != null) return askWho()
        // The group went on meanwhile: starting the old title again would take everybody back to it.
        val gone = (returnTo as? Destination.Player)?.takeIf { it.request.group == PlayRequest.REJOINS && container.together.group.value != null && container.together.placeIn(it.request.itemId) == null }
        if (gone != null) return playbackEnded(gone.profileId, gone.request.itemId, null)
        go(returnTo)
        if (returnTo == unanswered) profileOf(returnTo)?.let { lookUp(it, returnTo as Destination.Details) }
    }

    fun removePin(profile: Profile) {
        container.profiles.setPin(profile.id, null)
        go(Destination.Profiles(profile.id))
    }

    /** Deletes the profile here and ends its session on the server. */
    fun removeProfile(profile: Profile) {
        val server = container.serverOf(profile)
        val token = container.profiles.token(profile.id)
        container.profiles.remove(profile.id)
        container.pendingPositions.removeProfile(profile.id)
        container.homeCache.remove(profile.id)
        container.forgetTrends(profile.id)
        container.settings.removeProfile(profile.id)
        container.seerrStore.removeProfile(profile.id)
        verified -= profile.id
        forgetPlace(profile.id)
        AppLog.i(TAG, "Profile removed")
        if (server != null && token != null) {
            viewModelScope.launch { withContext(Dispatchers.IO) { container.accounts(server.address).signOut(token) } }
        }
        mutableBackdrop.value = null
        go(Destination.Profiles())
    }

    /** The profile is gone: signed in again, it starts at home. */
    private fun forgetPlace(profileId: String) {
        val place = waiting?.takeIf { it.profileId == profileId } ?: return
        place.keys.mapTo(abandoned) { it.name }
        waiting = null
    }

    /**
     * Removes the server in use: its profiles are signed out on the server (if it answers), their
     * tokens, positions waiting to be sent, home rows and settings go, and so do the proxy cookies,
     * the sign-in page's cookies, cached images, preloaded episodes and the server's own settings
     * (name, wake-up address). Other saved servers stay; without any, the app starts over with the
     * setup.
     */
    fun signOutOfServer() {
        val server = container.servers.server.value
        val leaving = profilesOfServer()
        val tokens = leaving.mapNotNull { container.profiles.token(it.id) }
        leaving.forEach {
            container.profiles.remove(it.id)
            container.pendingPositions.removeProfile(it.id)
            container.homeCache.remove(it.id)
            container.forgetTrends(it.id)
            container.settings.removeProfile(it.id)
            container.seerrStore.removeProfile(it.id)
            forgetPlace(it.id)
        }
        verified.clear()
        history.clear()
        container.activeProfileId = null
        mutableBackdrop.value = null
        val others = container.servers.servers.value.filterNot { it.key == server?.key }
        go(if (others.isEmpty()) Destination.Setup else Destination.Profiles(container.profiles.lastUsed()?.id))
        AppLog.i(TAG, "Server removed with ${tokens.size} profile(s)")
        viewModelScope.launch {
            // Sign-outs first: they still need the proxy cookie and the server session.
            if (server != null) withContext(Dispatchers.IO) { tokens.forEach { container.accounts(server.address).signOut(it) } }
            if (server != null) {
                // Another saved server on the same host shares the cookies; they stay then.
                if (others.none { it.address.host.equals(server.address.host, ignoreCase = true) }) container.cookieJar.clear(server.address.host)
                val seerr = container.seerrStore.configs.value[server.key]
                container.seerrStore.removeServer(server.key)
                // Unless it lies on the host of another saved server, which keeps its cookies.
                if (seerr != null && others.none { it.address.host.equals(seerr.address.host, ignoreCase = true) }) container.cookieJar.clear(seerr.address.host)
                container.servers.remove(server.key)
            }
            container.forgetServerTraces()
            container.session.set(container.servers.server.value?.let(container::serverSession))
        }
    }

    /** "Reset app" in Diagnostics: every locked profile asks its PIN first, then [resetApp]. */
    fun requestReset() {
        val next = container.profiles.profiles.value.firstOrNull { it.locked && it.id !in verified }
        if (next != null) go(Destination.Pin(next.id, PinPurpose.RESET)) else resetApp()
    }

    /**
     * Deletes everything, like a fresh install: every profile is signed out on its server (as far
     * as the servers answer within a few seconds), then Android deletes all of the app's data and
     * closes it. The next start shows the first-start screen.
     */
    fun resetApp() {
        val signedIn = container.profiles.profiles.value.mapNotNull { profile ->
            val server = container.serverOf(profile) ?: return@mapNotNull null
            container.profiles.token(profile.id)?.let { server to it }
        }
        AppLog.i(TAG, "App reset with ${signedIn.size} profile(s)")
        mutableResetting.value = true
        viewModelScope.launch {
            withTimeoutOrNull(RESET_SIGN_OUT_MS) {
                signedIn.groupBy({ it.first }, { it.second }).forEach { (server, tokens) ->
                    // The proxy cookies are only sent for the server in use.
                    container.session.set(container.serverSession(server))
                    withContext(Dispatchers.IO) { tokens.forEach { runCatching { container.accounts(server.address).signOut(it) } } }
                }
            }
            container.forgetServerTraces()
            container.wipeAppData()
        }
    }

    /** True while "Reset app" signs out; the screen shows that it is working. */
    private val mutableResetting = MutableStateFlow(false)
    val resetting: StateFlow<Boolean> = mutableResetting.asStateFlow()

    /**
     * While the server in use does not answer, it is asked again every 15 s, quietly; the screens
     * load again once it answers ([AppContainer.serverBack]).
     */
    private fun watchServer() {
        viewModelScope.launch {
            container.reachability.status.collectLatest { status ->
                if (status.reachable) return@collectLatest
                while (true) {
                    delay(RETRY_MS)
                    checkServer()
                }
            }
        }
    }

    /** "Try again" on the server status. */
    fun retryServer() {
        viewModelScope.launch { checkServer() }
    }

    private suspend fun checkServer() {
        val server = container.servers.server.value ?: return
        withContext(Dispatchers.IO) { container.probe.probe(server.address) }
    }

    /** Wake-on-LAN for the server in use; false if no packet could be sent. */
    suspend fun wakeServer(): Boolean {
        val mac = container.servers.server.value?.wakeMac?.let(WakeOnLan::parseMac) ?: return false
        val sent = withContext(Dispatchers.IO) { WakeOnLan.send(mac) }
        AppLog.i(TAG, if (sent) "Wake-on-LAN packet sent" else "Wake-on-LAN packet could not be sent")
        return sent
    }

    /**
     * What the TV's own search asked for, until somebody has said who is watching. [title] once the
     * name is known; [serverKey] the server it is on.
     */
    data class Wanted(val request: SystemRequest, val serverKey: String?, val title: String? = null)

    /** Waits on the picker; whoever comes in gets it. */
    var wanted by mutableStateOf<Wanted?>(null)
        private set

    /** The name of the person who may not see the title the TV's search asked for, until that was said. */
    var notFor by mutableStateOf<String?>(null)
        private set

    fun saidNotFor() {
        notFor = null
    }

    /**
     * A result or a search from the TV's own search. It always asks who is watching first (owner,
     * 2026-12-28), also with one profile: the search spoke for the last person, and somebody else may
     * hold the remote control. Screens for signing in are left alone; it waits until they are done.
     */
    private fun fromSystem(request: SystemRequest) {
        val server = container.servers.server.value ?: return
        if (container.profiles.profiles.value.isEmpty()) return
        val spoke = SystemSearch.profile(container)
        val spokeOn = spoke?.let(container::serverOf)?.key
        val asked = Wanted(request, spokeOn)
        wanted = asked
        unanswered = null
        AppLog.i(TAG, "Opened from the TV's search")
        val current = destination.value
        val signingIn = current is Destination.SignInAgain || current is Destination.Connect || current is Destination.AddProfile ||
            current is Destination.AddServer || current is Destination.Advanced
        if (!signingIn) askWho()
        // Only the name the TV's search showed itself, so nobody else's titles appear on the picker.
        if (request is SystemRequest.Item && spoke != null && spokeOn == server.key) {
            viewModelScope.launch {
                val title = try {
                    container.library(spoke)?.lookUp(request.itemId)?.item?.name
                } catch (_: ProxyExpiredException) {
                    null
                }
                if (title != null && wanted === asked) wanted = asked.copy(title = title)
            }
        }
    }

    private fun askWho() {
        val focus = container.activeProfileId ?: waiting?.profileId ?: container.profiles.lastUsed()?.id
        forgetPlayback()
        // A child gets the picker without a PIN; the others stay behind an adult's (C4).
        reopened = true
        backToProfiles(focus)
    }

    /** The app left the screen before anybody was chosen: the title does not open later by surprise. */
    fun forgetWanted() {
        wanted = null
    }

    private fun openWanted(profile: Profile, asked: Wanted) {
        val request = asked.request
        when {
            request is SystemRequest.Search -> section(profile.id, Destination.Search(profile.id, request.term))
            asked.serverKey != null && container.serverOf(profile)?.key != asked.serverKey -> notFor(profile)
            request is SystemRequest.Item -> {
                val page = Destination.Details(profile.id, request.itemId)
                section(profile.id, page)
                lookUp(profile, page)
            }
        }
    }

    private fun notFor(profile: Profile) {
        section(profile.id, Destination.Home(profile.id))
        notFor = profile.name
    }

    /** The page from the TV's search the server has not said yes or no to; asked again after the proxy's sign-in. */
    private var unanswered: Destination? = null

    /** Whether [profile] may see what [page] shows, and whether that is a page at all. */
    private fun lookUp(profile: Profile, page: Destination.Details) {
        unanswered = page
        viewModelScope.launch {
            val found = try {
                container.library(profile)?.lookUp(page.itemId)
            } catch (_: ProxyExpiredException) {
                return@launch
            }
            if (unanswered !== page) return@launch
            unanswered = null
            // Without an answer the page says so itself.
            if (found == null || destination.value != page) return@launch
            val better = found.item?.let { itemDestination(profile.id, it) }
            when {
                better is Destination.Details -> Unit
                better != null && opensHere(better) -> go(better)
                else -> notFor(profile)
            }
        }
    }

    private fun profileOf(screen: Destination): Profile? =
        (screen as? ProfileScreen)?.profileId?.let { id -> container.profiles.profiles.value.firstOrNull { it.id == id } }

    init {
        // Last, so every field above is ready for entering a profile at once.
        start()
        saved?.let { Place.keep(it, ::place) }
        starting = (destination.value as? Destination.Home)?.let { !container.homeCache.has(it.profileId) } == true
        watchServer()
        viewModelScope.launch {
            container.systemRequests.filterNotNull().collect { request ->
                container.systemRequests.value = null
                fromSystem(request)
            }
        }
    }

    private companion object {
        const val TAG = "App"
        const val MAX_HISTORY = 30
        const val RETRY_MS = 15_000L
        const val RESET_SIGN_OUT_MS = 6_000L
    }
}
