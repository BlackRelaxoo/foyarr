package io.github.blackrelaxoo.foyarr.core.data.settings

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.together.TogetherAccess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Settings of this TV, the same for every profile. */
@Serializable
data class DeviceSettings(
    /** No sliding, only short fades. */
    val reduceMotion: Boolean = false,
    /** The app switched "Reduce motion" and smaller pictures on by itself once (W22), or suggested it in older versions. */
    val reduceMotionSuggested: Boolean = false,
    /** Smaller pictures, for a TV that does not keep up (W22). */
    val smallImages: Boolean = false,
    /** A silent trailer behind the title the focus rests on (N5). Never on a weak TV. */
    val silentTrailers: Boolean = false,
    /** Away from home, lower the quality before playback has to stop and load (W7). */
    val adaptAway: Boolean = true,
    /** Switch the TV's refresh rate to the film's frame rate. Off by default. */
    val matchRefreshRate: Boolean = false,
    /** Highest bitrate at home (server in the local network), null for no limit. */
    val homeBitrate: Int? = null,
    /** Highest bitrate away from home. */
    val awayBitrate: Int? = DEFAULT_AWAY_BITRATE,
    /** Seconds one press of Left or Right moves; holding gets faster from there. */
    val seekSeconds: Int = 10,
    /** Seconds to go back when resuming, so the last scene is remembered. */
    val resumeRewindSeconds: Int = 0,
    /** PGS picture subtitles shown by the player; off: burnt in by the server. */
    val pgsDirect: Boolean = true,
    /** ASS and SSA subtitles shown by the player; off: burnt in by the server. */
    val assDirect: Boolean = true,
    /** Last measured: milliseconds from choosing a profile until the home screen showed. */
    val homeMs: Long? = null,
    /** Last measured: share of slow frames while a direction key was held, in percent. */
    val slowFramesPercent: Float? = null,
    /** Measurements in a row that missed a target. */
    val misses: Int = 0,
    /** The order of the profiles on "Who's watching?". */
    val profileOrder: ProfileOrder = ProfileOrder.ADDED,
    /** What the app opens with. */
    val startScreen: StartScreen = StartScreen.AUTO,
    /** Titles of the last profile (without PIN) in the TV's own search, where the TV asks apps. */
    val systemSearch: Boolean = true,
    /** Play in another app (an external player), through a local address that carries the sign-in. */
    val externalPlayer: Boolean = false,
    /** "Advanced playback" (PARITY): everything automatic until changed. */
    val advanced: AdvancedPlayback = AdvancedPlayback(),
    /** Colour of progress and of what is active. The focus frame is always white. */
    val accent: Accent = Accent.CHAMPAGNE,
    /** The large picture behind the home screen, the details and the profiles. */
    val backdrop: BackdropStyle = BackdropStyle.SHARP,
    /** How much the picture behind the text is darkened. */
    val backdropDim: BackdropDim = BackdropDim.NORMAL,
    /** "Colour from the film": a dark gradient in the main colour of the title's picture. */
    val filmColour: Boolean = true,
    /** Where the time of day shows. */
    val clock: ClockMode = ClockMode.NEVER,
    /** Channels as the tuner sends them; off: the server converts them. */
    val liveDirect: Boolean = true,
    /** Remote keys (Android key codes) that open the audio and subtitle choice in the player. */
    val audioKey: Int? = KEYCODE_MEDIA_AUDIO_TRACK,
    val subtitleKey: Int? = KEYCODE_CAPTIONS,
    /** Keys for "What did they say?", chapters and the season overview; null: none. */
    val sayAgainKey: Int? = null,
    val nextChapterKey: Int? = KEYCODE_MEDIA_NEXT,
    val previousChapterKey: Int? = KEYCODE_MEDIA_PREVIOUS,
    val episodesKey: Int? = null,
    /** Sound against the picture in milliseconds, per audio output ("HDMI"); see `AudioDelay`. */
    val audioDelays: Map<String, Int> = emptyMap(),
    /** The kids' profile someone is in (C4): the app opens there again until an adult's PIN leaves it. */
    val kidsInside: String? = null,
    /** Also offer alpha and beta versions as updates (A2). Null: when a test version is installed. */
    val updatePreReleases: Boolean? = null,
    /** "Later" to this version, and when; the notice about it rests for a day. */
    val updateLater: String? = null,
    val updateLaterAt: Long = 0,
    /** Send a report to the own Jellyfin server after a crash. Off until switched on. */
    val crashReports: Boolean = false,
    /** Add the app's own (redacted) log to a crash report. */
    val crashReportLog: Boolean = true,
) {
    companion object {
        const val DEFAULT_AWAY_BITRATE = 10_000_000

        /** Android's key codes for the audio track and captions keys some remotes have. */
        const val KEYCODE_MEDIA_AUDIO_TRACK = 222
        const val KEYCODE_CAPTIONS = 175
        const val KEYCODE_MEDIA_NEXT = 87
        const val KEYCODE_MEDIA_PREVIOUS = 88
    }
}

/** The logo's colour, or another one. White and gold, offered up to 0.4.0-alpha.2, became champagne. */
enum class Accent { CHAMPAGNE, GREEN, PURPLE, BLUE }

/** Sharp: the picture as it is; soft: blurred; off: plain black. */
enum class BackdropStyle { SHARP, SOFT, OFF }

enum class BackdropDim { LIGHT, NORMAL, STRONG }

enum class ClockMode { NEVER, MENUS, VIDEO, ALWAYS }

/**
 * Overrides for what the device reports and how the player works; the defaults keep everything
 * automatic. Per TV, because they are about this TV and what is plugged into it.
 */
@Serializable
data class AdvancedPlayback(
    /** With the refresh rate switching: also switch to the film's resolution and let the TV scale. */
    val tvScales: Boolean = false,
    /** Seconds to wait before the picture starts, for TVs that take long to switch modes. */
    val startDelaySeconds: Int = 0,
    val buffer: BufferSize = BufferSize.AUTO,
    /** Mix every sound down to two channels; no bitstream to a receiver. */
    val stereo: Boolean = false,
    /** Quiet scenes louder, loud scenes quieter; the sound is decoded on the TV for it. */
    val nightMode: Boolean = false,
    /**
     * Bitstream formats (`ac3`, `eac3`, `dts`, `truehd`) decoded on the TV instead of passed
     * through; only offered when the TV has a decoder for the format.
     */
    val passthroughOff: Set<String> = emptySet(),
    /**
     * Bitstream formats neither the receiver nor the TV plays ("No" in the sound check): the
     * server is told the device cannot play them, so it converts just the sound.
     */
    val serverConverts: Set<String> = emptySet(),
    /** HDR formats (`HDR10`, `HDR10_PLUS`, `HLG`, `DOLBY_VISION`) treated as not supported by the TV. */
    val hdrOff: Set<String> = emptySet(),
    /** Highest H.264 level the server may send directly (Jellyfin's number, 41 = 4.1), null for no limit. */
    val h264Level: Int? = null,
    /** Highest HEVC level (Jellyfin's number, 153 = 5.1), null for no limit. */
    val hevcLevel: Int? = null,
    /** Software decoders before the TV's own chips, for chips that show errors. */
    val softwareDecoders: Boolean = false,
) {
    val automatic: Boolean get() = this == AdvancedPlayback()

    companion object {
        val START_DELAYS = listOf(0, 1, 2, 3, 5)
        val H264_LEVELS = listOf(null, 41, 42, 51, 52)
        val HEVC_LEVELS = listOf(null, 123, 150, 153, 156, 183)
    }
}

/** How much the player loads ahead. */
@Serializable
enum class BufferSize { AUTO, LARGE, VERY_LARGE }

/** The order of the profiles on "Who's watching?". */
enum class ProfileOrder { ADDED, LAST_USED, NAME }

/**
 * What the app opens with: "Who's watching?", skipped when this TV has exactly one profile and it
 * has no PIN ([AUTO], the default); always "Who's watching?"; or the profile used last (its PIN
 * is asked if it has one).
 */
enum class StartScreen { AUTO, ALWAYS_ASK, LAST_PROFILE }

/** The next-episode card: with a picture, small, or none (playback stops at the end). */
enum class NextUpMode { FULL, MINIMAL, OFF }

/** What to do at an intro, recap, credits or other segment. */
enum class SkipMode { ASK, AUTO, NEVER }

/** Media segment types of Jellyfin. */
enum class SegmentKind { INTRO, RECAP, PREVIEW, OUTRO, COMMERCIAL }

enum class SubtitleSize { SMALL, MEDIUM, LARGE, EXTRA_LARGE }
/** Behind subtitle text: nothing, a see-through box or a solid box. */
enum class SubtitleBackground { NONE, TRANSLUCENT, SOLID }
enum class SubtitleEdge { NONE, OUTLINE, DROP_SHADOW }

@Serializable
data class SubtitleStyle(
    val size: SubtitleSize = SubtitleSize.MEDIUM,
    /** Distance of the lowest line from the bottom, in percent of the screen height. */
    val bottomPercent: Int = 8,
    val background: SubtitleBackground = SubtitleBackground.NONE,
    /** ARGB. */
    val color: Long = 0xFFFFFFFF,
    val edge: SubtitleEdge = SubtitleEdge.OUTLINE,
    val bold: Boolean = false,
)

/** Remembered audio and subtitle choice of a series: language codes, null subtitle language for "off". */
/** A series' intro, learned from where the person skipped (IDEAS W6). */
@Serializable
data class LearnedIntro(val startMs: Long, val endMs: Long)

@Serializable
data class TrackChoice(val audioLanguage: String?, val subtitleLanguage: String?, val subtitlesOff: Boolean)

/** The sections of the home screen; [CURATED] stands for all mixed rows together. */
enum class HomeSection { CONTINUE, NEXT_UP, REQUESTS, NEW_EPISODES, RECENT_FILMS, RECENT_SERIES, SEASON_PREMIERES, LIVE_TV, CURATED }

/** Order of the home sections and the ones switched off (PARITY "Choose and order home sections"). */
@Serializable
data class HomeSections(val order: List<HomeSection> = HomeSection.entries.toList(), val off: Set<HomeSection> = emptySet()) {
    /** Every section once, in the chosen order; sections added later come at their default place. */
    fun ordered(): List<HomeSection> {
        val known = order.distinct()
        return HomeSection.entries.filter { it !in known }.fold(known) { list, missing ->
            val before = HomeSection.entries.take(missing.ordinal).lastOrNull { it in list }
            list.toMutableList().apply { add(if (before == null) 0 else indexOf(before) + 1, missing) }
        }
    }

    fun shown(): List<HomeSection> = ordered().filter { it !in off }

    fun move(section: HomeSection, by: Int): HomeSections {
        val list = ordered().toMutableList()
        val from = list.indexOf(section)
        val to = (from + by).coerceIn(0, list.size - 1)
        list.removeAt(from)
        list.add(to, section)
        return copy(order = list)
    }

    fun toggle(section: HomeSection): HomeSections = copy(off = if (section in off) off - section else off + section)
}

/** The picture of a grid tile: poster (2:3), thumbnail (16:9) or banner. */
enum class GridImage { POSTER, THUMB, BANNER }

enum class GridSize { SMALL, MEDIUM, LARGE }

/** How a library's grid looks (PARITY "Image type, size, grid direction per library"). */
@Serializable
data class LibraryView(val image: GridImage = GridImage.POSTER, val size: GridSize = GridSize.MEDIUM, val across: Boolean = false)

/** Where the watched mark and the number of unwatched episodes show. */
enum class WatchedMarks { ALWAYS, EPISODES_ONLY, NEVER }

/** Settings of one profile. */
@Serializable
data class ProfileSettings(
    /** A kids' profile (C4): large tiles, no settings, leaving needs an adult's PIN. */
    val kids: Boolean = false,
    val hideSpoilers: Boolean = false,
    val skip: Map<SegmentKind, SkipMode> = mapOf(
        SegmentKind.INTRO to SkipMode.ASK,
        SegmentKind.RECAP to SkipMode.ASK,
        SegmentKind.PREVIEW to SkipMode.ASK,
        SegmentKind.OUTRO to SkipMode.ASK,
        SegmentKind.COMMERCIAL to SkipMode.ASK,
    ),
    val subtitles: SubtitleStyle = SubtitleStyle(),
    val seriesTracks: Map<String, TrackChoice> = emptyMap(),
    val seriesSpeed: Map<String, Float> = emptyMap(),
    /** Where each series' intro is, learned from skipping (W6), for series without server segments. */
    val learnedIntros: Map<String, LearnedIntro> = emptyMap(),
    val nextUp: NextUpMode = NextUpMode.FULL,
    /** Seconds the next-episode card counts down. */
    val nextCountdownSeconds: Int = 10,
    /** After a film the next part of its series, or a title that fits (W21). */
    val afterFilm: Boolean = true,
    /** Cast, music and what comes next during the credits (W20). */
    val creditsCard: Boolean = true,
    /** Picture fit while watching: "fit", "crop" or "stretch". */
    val zoom: String = "fit",
    val homeSections: HomeSections = HomeSections(),
    /** Grid look per library id, or per "films" and "series" when no library is chosen. */
    val libraryViews: Map<String, LibraryView> = emptyMap(),
    val watchedMarks: WatchedMarks = WatchedMarks.ALWAYS,
    /** Episodes Jellyfin knows of but the server does not have (also those not out yet) show dimmed. */
    val missingEpisodes: Boolean = true,
    /** Next up leaves out series not watched for this many days; 0: no limit (Jellyfin's "Max days in Next up"). */
    val nextUpDays: Int = 365,
    /** Next up also offers series watched to the end, to watch again. */
    val nextUpRewatching: Boolean = false,
    /** Surprise me asks "How much time do you have?" first (IDEAS N3). */
    val surpriseAsks: Boolean = true,
    /** The last answer to that question, in minutes; 0 is any length. */
    val surpriseMinutes: Int = 0,
    /** Minutes without a key press in the menus before the screensaver (W2); 0: never. */
    /** Cinema mode: the server's intros and trailers before a film started from the beginning, as in the official app. */
    val cinemaMode: Boolean = true,
    val screensaverMinutes: Int = 3,
    /** The screensaver shows only unwatched titles. */
    val screensaverUnwatched: Boolean = false,
    /** The screensaver shows only titles rated for this age (PARITY "Screensaver with age limit"); null: no limit. */
    val screensaverMaxAge: Int? = null,
    /** Sort and filters of list pages ("films-az" → encoded state). */
    val pages: Map<String, String> = emptyMap(),
    /** The server has Live TV for this profile, as far as is known; without it nothing of it shows. */
    val liveTv: Boolean = false,
    /** The same for music and for photos. */
    val music: Boolean = false,
    val photos: Boolean = false,
    /** What Jellyfin allows this user with groups that watch together (SyncPlay), as far as is known. */
    val together: TogetherAccess = TogetherAccess.NONE,
    /** Seconds each photo of a slideshow stays, and whether they come in random order. */
    val slideshowSeconds: Int = 8,
    val slideshowRandom: Boolean = false,
    /** "Now playing" shows the lyrics where the server has them. */
    val showLyrics: Boolean = true,
    /** The channel watched last. */
    val lastChannel: String? = null,
    /** The guide shows only favourite channels. */
    val guideFavourites: Boolean = false,
) {
    fun skipMode(kind: SegmentKind): SkipMode = skip[kind] ?: SkipMode.ASK
}

/** Settings, stored with the other private data. Changes show at once through the flows. */
class SettingsRepository(private val store: SecretStore) {
    private val mutableDevice = MutableStateFlow(read(DEVICE, DeviceSettings.serializer()) ?: DeviceSettings())
    val device: StateFlow<DeviceSettings> = mutableDevice.asStateFlow()
    private val profiles = mutableMapOf<String, MutableStateFlow<ProfileSettings>>()

    @Synchronized
    fun updateDevice(change: (DeviceSettings) -> DeviceSettings) {
        val next = change(mutableDevice.value)
        mutableDevice.value = next
        store.putString(DEVICE, json.encodeToString(DeviceSettings.serializer(), next))
    }

    @Synchronized
    fun profile(profileId: String): StateFlow<ProfileSettings> = flow(profileId).asStateFlow()

    @Synchronized
    fun updateProfile(profileId: String, change: (ProfileSettings) -> ProfileSettings) {
        val flow = flow(profileId)
        val next = change(flow.value)
        flow.value = next
        store.putString(key(profileId), json.encodeToString(ProfileSettings.serializer(), next))
    }

    @Synchronized
    fun removeProfile(profileId: String) {
        profiles.remove(profileId)
        store.remove(key(profileId))
    }

    private fun flow(profileId: String) = profiles.getOrPut(profileId) {
        MutableStateFlow(read(key(profileId), ProfileSettings.serializer()) ?: ProfileSettings())
    }

    private fun <T> read(name: String, serializer: kotlinx.serialization.KSerializer<T>): T? =
        store.getString(name)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }

    private fun key(profileId: String) = "settings-$profileId"

    private companion object {
        const val DEVICE = "settings-device"
        // A choice that no longer exists falls back to its default instead of losing every setting.
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; coerceInputValues = true }
    }
}
