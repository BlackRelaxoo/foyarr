package io.github.blackrelaxoo.foyarr.player

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrType
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.common.MenuAction
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleBackground
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleEdge
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleSize
import io.github.blackrelaxoo.foyarr.core.data.settings.SubtitleStyle
import io.github.blackrelaxoo.foyarr.core.player.ChapterMark
import io.github.blackrelaxoo.foyarr.core.player.PlaybackStream
import io.github.blackrelaxoo.foyarr.common.audioNames
import io.github.blackrelaxoo.foyarr.common.languageName
import io.github.blackrelaxoo.foyarr.common.subtitleNames
import io.github.blackrelaxoo.foyarr.core.data.library.TrackFacts
import io.github.blackrelaxoo.foyarr.core.player.AudioDelay
import io.github.blackrelaxoo.foyarr.core.player.AudioOutput
import io.github.blackrelaxoo.foyarr.core.player.RemoteSubtitle
import java.util.Locale

/** How the picture fills the screen; stored by [key] in the profile's settings. */
enum class Zoom(val key: String, val scale: ContentScale) {
    FIT("fit", ContentScale.Fit),
    CROP("crop", ContentScale.Crop),
    STRETCH("stretch", ContentScale.FillBounds),
    ;

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: FIT
    }
}

/** What the options menu shows. */
data class PlayerMenuState(
    val stream: PlaybackStream?,
    val chapters: List<ChapterMark>,
    val positionMs: Long,
    val speed: Float,
    val zoom: Zoom,
    /** The limit in use, null for none. */
    val maxBitrate: Int?,
    /** The limit from the settings for home or away; "Automatic" uses it. */
    val automaticBitrate: Int?,
    val manualQuality: Boolean,
    val style: SubtitleStyle,
    val delayMs: Long,
    /** The sleep timer running now, null for off. */
    val sleep: SleepTimer? = null,
    /** "After this episode" is offered for episodes only. */
    val episode: Boolean = false,
    /** The clock [SleepTimer] counts with. */
    val nowMs: Long = 0,
    /** "No sound?" (W9) is on: the server converts the sound. */
    val soundFromServer: Boolean = false,
    /** The sound's delay against the picture and what it comes out of (W10). */
    val audioDelayMs: Int = 0,
    val audioOutput: AudioOutput = AudioOutput.SPEAKER,
    /** "Find subtitles" (W12) is offered; null hides it. */
    val find: FindSubtitles? = null,
    /** False in a group, where one speed counts for everybody. */
    val ownSpeed: Boolean = true,
    /** The line for watching together; null where Jellyfin does not allow it. */
    val together: String? = null,
    /** Watching a channel: these lines first, and nothing that needs an end or a beginning. */
    val live: List<MenuAction>? = null,
)

/** "Find subtitles": the languages to choose from, and what the search in [language] found. */
data class FindSubtitles(
    val languages: List<String>,
    val language: String? = null,
    /** Null while searching. */
    val found: List<RemoteSubtitle>? = null,
    val failed: Boolean = false,
)

/** What the options menu changes. */
data class PlayerMenuActions(
    val audio: (Int) -> Unit = {},
    val subtitle: (Int?) -> Unit = {},
    val style: ((SubtitleStyle) -> SubtitleStyle) -> Unit = {},
    val delay: (Long) -> Unit = {},
    val chapter: (Long) -> Unit = {},
    val speed: (Float) -> Unit = {},
    val zoom: (Zoom) -> Unit = {},
    /** Null bitrate with automatic false means no limit. */
    val quality: (automatic: Boolean, bitsPerSecond: Int?) -> Unit = { _, _ -> },
    val info: () -> Unit = {},
    val together: () -> Unit = {},
    val sleep: (SleepTimer?) -> Unit = {},
    /** "No sound?" (W9): true asks the server for converted sound at once, false goes back. */
    val soundFromServer: (Boolean) -> Unit = {},
    val audioDelay: (Int) -> Unit = {},
    /** "What did they say?" (W13). */
    val sayAgain: () -> Unit = {},
    val find: (language: String) -> Unit = {},
    val download: (RemoteSubtitle) -> Unit = {},
)

/** The panels of the player. [AUDIO] and [SUBTITLES] are the same as [TRACKS], starting in that column. */
enum class PlayerPanel { TRACKS, AUDIO, SUBTITLES, EPISODES, MORE }

/** The pages of the panels, each with the line that opens it and the page Back leads to. */
private enum class Page(val line: String? = null, val parent: Page? = null) {
    TRACKS, MORE, EPISODES,
    STYLE("menu-style", TRACKS), TIMING("menu-timing", TRACKS), FIND("menu-find-subtitles", TRACKS), FOUND(null, FIND),
    CHAPTERS("menu-chapters", MORE), SPEED("menu-speed", MORE), ZOOM("menu-zoom", MORE), QUALITY("menu-quality", MORE), SLEEP("menu-sleep", MORE), AUDIO_DELAY("menu-audio-delay", MORE),
}

/** What a remote key does while watching (settings "Remote buttons"): opens a [panel], or acts at once. */
enum class MenuShortcut(val panel: PlayerPanel? = null) {
    AUDIO(PlayerPanel.AUDIO), SUBTITLES(PlayerPanel.SUBTITLES), EPISODES(PlayerPanel.EPISODES), SAY_AGAIN, NEXT_CHAPTER, PREVIOUS_CHAPTER
}

val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
val BITRATES = listOf(40_000_000, 20_000_000, 15_000_000, 10_000_000, 8_000_000, 4_000_000, 2_000_000, 1_000_000)
val SUBTITLE_COLOURS = listOf(0xFFFFFFFFL, 0xFFFFE14DL, 0xFF8BF5A0L, 0xFF8BE9FFL)

/**
 * The panels of the player, opened with the icons under the timeline: "Audio & subtitles" with
 * everything about tracks, the season overview, and "More" with the rest. Lists behind a line
 * return to it with Back; Back on the panel itself closes it. Tracks, style and timing stay open,
 * so the change is seen and heard behind the panel. Belongs into a [PanelHost].
 */
@Composable
fun PlayerMenu(
    state: PlayerMenuState,
    actions: PlayerMenuActions,
    onClose: () -> Unit,
    start: PlayerPanel = PlayerPanel.MORE,
    /** The season overview (W17); episodes only. */
    episodes: (@Composable (close: () -> Unit) -> Unit)? = null,
) {
    val first = when (start) {
        PlayerPanel.TRACKS, PlayerPanel.AUDIO, PlayerPanel.SUBTITLES -> Page.TRACKS
        PlayerPanel.EPISODES -> if (episodes != null) Page.EPISODES else Page.MORE
        PlayerPanel.MORE -> Page.MORE
    }
    var page by remember(first) { mutableStateOf(first) }
    // The line a page was opened from: Back returns to it.
    var from by remember { mutableStateOf<String?>(null) }
    fun open(next: Page) {
        page = next
    }
    val back = {
        // The tracks are a panel of their own, except in Live TV.
        val parent = if (page == first) null else page.parent ?: Page.MORE
        if (parent == null) {
            onClose()
        } else {
            from = page.line ?: "menu-tracks"
            page = parent
        }
    }
    fun pick(block: () -> Unit) = { block(); onClose() }
    val locale = LocalConfiguration.current.locales[0]
    val stream = state.stream
    key(page) {
        when (page) {
            Page.TRACKS -> TracksPanel(
                state = state,
                actions = actions,
                subtitlesFirst = start == PlayerPanel.SUBTITLES,
                focus = from,
                extras = buildList {
                    if (stream != null && stream.subtitleTracks.isNotEmpty() && state.live == null) {
                        add(MenuAction(stringResource(R.string.menu_say_again), "menu-say-again", keepOpen = true, onClick = pick(actions.sayAgain)))
                    }
                    if (state.find != null) add(MenuAction(stringResource(R.string.menu_find_subtitles), "menu-find-subtitles", keepOpen = true) { open(Page.FIND) })
                    if (stream != null && stream.subtitleTracks.isNotEmpty()) {
                        add(MenuAction(stringResource(R.string.menu_subtitle_style), "menu-style", keepOpen = true) { open(Page.STYLE) })
                        add(MenuAction(value(R.string.menu_subtitle_timing, seconds(state.delayMs, locale)), "menu-timing", keepOpen = true) { open(Page.TIMING) })
                    }
                },
                onBack = back,
            )
            Page.MORE -> ListPanel(
                stringResource(if (state.live == null) R.string.control_more else R.string.player_options),
                buildList {
                    state.live?.let(::addAll)
                    // Live TV has no icons under a timeline, so the tracks are a line here.
                    if (state.live != null && stream != null) add(MenuAction(stringResource(R.string.control_tracks), "menu-tracks", keepOpen = true) { from = null; open(Page.TRACKS) })
                    if (state.live == null && state.ownSpeed) add(MenuAction(value(R.string.menu_speed, speedName(state.speed, locale)), "menu-speed", keepOpen = true) { open(Page.SPEED) })
                    add(MenuAction(value(R.string.menu_quality, qualityName(state, locale)), "menu-quality", keepOpen = true) { open(Page.QUALITY) })
                    add(MenuAction(value(R.string.menu_zoom, zoomName(state.zoom)), "menu-zoom", keepOpen = true) { open(Page.ZOOM) })
                    if (stream != null && state.live == null) add(MenuAction(value(R.string.menu_audio_delay, delayText(state.audioDelayMs)), "menu-audio-delay", keepOpen = true) { open(Page.AUDIO_DELAY) })
                    if (stream != null) {
                        val on = state.soundFromServer
                        add(MenuAction(stringResource(if (on) R.string.menu_sound_from_server else R.string.menu_no_sound), "menu-no-sound", ticked = on, keepOpen = true, onClick = pick { actions.soundFromServer(!on) }))
                    }
                    if (state.episode) {
                        val on = state.sleep?.afterEpisode == true
                        add(MenuAction(stringResource(R.string.menu_stop_after_episode), "menu-stop-after", ticked = on, keepOpen = true, onClick = pick { actions.sleep(if (on) null else SleepTimer(afterEpisode = true)) }))
                    }
                    if (state.live == null) add(MenuAction(value(R.string.menu_sleep, sleepName(state)), "menu-sleep", keepOpen = true) { open(Page.SLEEP) })
                    if (state.chapters.size > 1) add(MenuAction(stringResource(R.string.menu_chapters), "menu-chapters", keepOpen = true) { open(Page.CHAPTERS) })
                    state.together?.let { add(MenuAction(it, "menu-together", keepOpen = true, onClick = pick(actions.together))) }
                    add(MenuAction(stringResource(R.string.menu_info), "menu-info", keepOpen = true, onClick = pick(actions.info)))
                },
                focus = from,
                onBack = back,
            )
            Page.STYLE -> ListPanel(stringResource(R.string.menu_subtitle_style), styleActions(state.style, actions.style), onBack = back)
            Page.TIMING -> ListPanel(
                value(R.string.menu_subtitle_timing, seconds(state.delayMs, locale)),
                listOf(
                    MenuAction(stringResource(R.string.timing_earlier), "timing-earlier", keepOpen = true) { actions.delay(state.delayMs - 100) },
                    MenuAction(stringResource(R.string.timing_later), "timing-later", keepOpen = true) { actions.delay(state.delayMs + 100) },
                    MenuAction(stringResource(R.string.timing_reset), "timing-reset", keepOpen = true) { actions.delay(0) },
                ),
                onBack = back,
            )
            Page.AUDIO_DELAY -> ListPanel(
                stringResource(R.string.audio_delay_title, delayText(state.audioDelayMs), outputName(state.audioOutput)),
                listOf(-AudioDelay.STEP_MS, AudioDelay.STEP_MS, -BIG_DELAY_STEP_MS, BIG_DELAY_STEP_MS).map { step ->
                    val label = stringResource(if (step < 0) R.string.audio_delay_earlier else R.string.audio_delay_later, kotlin.math.abs(step))
                    MenuAction(label, "audio-delay$step", keepOpen = true) { actions.audioDelay(AudioDelay.coerce(state.audioDelayMs + step)) }
                } + MenuAction(stringResource(R.string.audio_delay_reset), "audio-delay-reset", keepOpen = true) { actions.audioDelay(0) },
                onBack = back,
            )
            Page.FIND -> ListPanel(
                stringResource(R.string.menu_find_subtitles),
                state.find?.languages.orEmpty().map { code ->
                    MenuAction(languageName(code) ?: code, "find-$code", keepOpen = true) {
                        actions.find(code)
                        open(Page.FOUND)
                    }
                },
                focus = state.find?.language?.let { "find-$it" },
                onBack = back,
            )
            Page.FOUND -> {
                val find = state.find
                val language = languageName(find?.language) ?: find?.language.orEmpty()
                val found = find?.found
                val title = when {
                    find == null || find.failed -> stringResource(R.string.find_subtitles_failed)
                    found == null -> stringResource(R.string.find_subtitles_searching, language)
                    found.isEmpty() -> stringResource(R.string.find_subtitles_none, language)
                    else -> stringResource(R.string.menu_find_subtitles)
                }
                // Keyed: the list takes the focus when it arrives.
                key(found?.size) {
                    // Something to stand on while searching and when nothing was found.
                    val other = MenuAction(stringResource(R.string.find_subtitles_other), "found-other", keepOpen = true) { open(Page.FIND) }
                    ListPanel(
                        title,
                        found.orEmpty().take(FOUND_SHOWN).mapIndexed { i, subtitle -> MenuAction(remoteName(subtitle), "found-$i", keepOpen = true, onClick = pick { actions.download(subtitle) }) } + other,
                        width = WIDE,
                        onBack = back,
                    )
                }
            }
            Page.EPISODES -> episodes?.invoke(back)
            Page.CHAPTERS -> {
                val current = state.chapters.lastOrNull { it.startMs <= state.positionMs }
                ListPanel(
                    stringResource(R.string.menu_chapters),
                    state.chapters.mapIndexed { i, chapter ->
                        val name = chapter.name ?: stringResource(R.string.chapter_number, i + 1)
                        MenuAction("${formatTime(chapter.startMs)}  $name", "chapter-$i", selected = chapter == current, keepOpen = true, onClick = pick { actions.chapter(chapter.startMs) })
                    },
                    onBack = back,
                )
            }
            Page.SPEED -> ListPanel(
                stringResource(R.string.menu_speed),
                SPEEDS.map { speed -> MenuAction(speedName(speed, locale), "speed-$speed", selected = speed == state.speed, keepOpen = true, onClick = pick { actions.speed(speed) }) },
                onBack = back,
            )
            Page.ZOOM -> ListPanel(
                stringResource(R.string.menu_zoom),
                Zoom.entries.map { zoom -> MenuAction(zoomName(zoom), "zoom-${zoom.key}", selected = zoom == state.zoom, keepOpen = true, onClick = pick { actions.zoom(zoom) }) },
                onBack = back,
            )
            Page.SLEEP -> ListPanel(
                stringResource(R.string.menu_sleep),
                buildList {
                    add(MenuAction(stringResource(R.string.setting_off), "sleep-off", selected = state.sleep == null, keepOpen = true, onClick = pick { actions.sleep(null) }))
                    if (state.episode) {
                        add(MenuAction(stringResource(R.string.sleep_after_episode), "sleep-episode", selected = state.sleep?.afterEpisode == true, keepOpen = true, onClick = pick { actions.sleep(SleepTimer(afterEpisode = true)) }))
                    }
                    SleepTimer.MINUTES.forEach { minutes ->
                        add(MenuAction(stringResource(R.string.duration_minutes, minutes), "sleep-$minutes", keepOpen = true, onClick = pick { actions.sleep(SleepTimer.minutes(minutes, state.nowMs)) }))
                    }
                },
                onBack = back,
            )
            Page.QUALITY -> ListPanel(
                stringResource(R.string.menu_quality),
                buildList {
                    add(
                        MenuAction(
                            stringResource(R.string.quality_auto, bitrateName(state.automaticBitrate, locale)),
                            "quality-auto",
                            selected = !state.manualQuality,
                            keepOpen = true,
                            onClick = pick { actions.quality(true, state.automaticBitrate) },
                        ),
                    )
                    add(MenuAction(stringResource(R.string.quality_unlimited), "quality-none", selected = state.manualQuality && state.maxBitrate == null, keepOpen = true, onClick = pick { actions.quality(false, null) }))
                    BITRATES.forEach { rate ->
                        add(MenuAction(bitrateName(rate, locale), "quality-$rate", selected = state.manualQuality && state.maxBitrate == rate, keepOpen = true, onClick = pick { actions.quality(false, rate) }))
                    }
                },
                onBack = back,
            )
        }
    }
}

/** Lines that step through the subtitle style; shared by the player and Settings. */
@Composable
fun styleActions(style: SubtitleStyle, change: ((SubtitleStyle) -> SubtitleStyle) -> Unit): List<MenuAction> = listOf(
    MenuAction(value(R.string.sub_size, sizeName(style.size)), "style-size", keepOpen = true) { change { it.copy(size = it.size.next()) } },
    MenuAction(value(R.string.sub_position, stringResource(R.string.sub_position_value, style.bottomPercent)), "style-position", keepOpen = true) {
        change { it.copy(bottomPercent = nextPosition(it.bottomPercent)) }
    },
    MenuAction(value(R.string.sub_background, backgroundName(style.background)), "style-background", keepOpen = true) { change { it.copy(background = it.background.next()) } },
    MenuAction(value(R.string.sub_colour, colourName(style.color)), "style-colour", keepOpen = true) { change { it.copy(color = nextColour(it.color)) } },
    MenuAction(value(R.string.sub_edge, edgeName(style.edge)), "style-edge", keepOpen = true) { change { it.copy(edge = it.edge.next()) } },
    MenuAction(value(R.string.sub_bold, stringResource(if (style.bold) R.string.setting_on else R.string.setting_off)), "style-bold", keepOpen = true) { change { it.copy(bold = !it.bold) } },
)

val SUBTITLE_POSITIONS = listOf(4, 8, 12, 18, 25)

fun nextPosition(current: Int): Int = SUBTITLE_POSITIONS.firstOrNull { it > current } ?: SUBTITLE_POSITIONS.first()
fun nextColour(current: Long): Long = SUBTITLE_COLOURS[(SUBTITLE_COLOURS.indexOf(current) + 1) % SUBTITLE_COLOURS.size]

inline fun <reified T : Enum<T>> T.next(): T = enumValues<T>().let { it[(ordinal + 1) % it.size] }

@Composable
fun value(label: Int, value: String) = stringResource(R.string.menu_value, stringResource(label), value)

private const val BIG_DELAY_STEP_MS = 50
private const val FOUND_SHOWN = 20
private val WIDE = 500.dp
private val TRACKS_WIDTH = 600.dp

/**
 * "Audio & subtitles": the audio tracks on the left, the subtitles on the right, and under them
 * [extras], everything else about subtitles. A choice counts at once and the panel stays open.
 */
@Composable
private fun TracksPanel(state: PlayerMenuState, actions: PlayerMenuActions, subtitlesFirst: Boolean, focus: String?, extras: List<MenuAction>, onBack: () -> Unit) = SidePanel(TRACKS_WIDTH, onBack) {
    val stream = state.stream
    val audioNames = audioNames(stream?.audioTracks.orEmpty().map { it.facts })
    // What the server converts the playing track to, on its line: "→ converted to Dolby Digital".
    val converted = stream?.info?.targetAudioCodec?.let { TrackFacts.formatName(it) }
    val audio = stream?.audioTracks.orEmpty().mapIndexed { i, track ->
        val name = if (converted != null && track.index == stream?.audioIndex) stringResource(R.string.track_converted, audioNames[i], converted) else audioNames[i]
        MenuAction(name, "audio-${track.index}", selected = track.index == stream?.audioIndex, keepOpen = true) { actions.audio(track.index) }
    }
    val subtitleNames = subtitleNames(stream?.subtitleTracks.orEmpty().map { it.facts })
    val subtitles = listOf(MenuAction(stringResource(R.string.subtitles_off), "subtitle-off", selected = stream?.subtitleIndex == null, keepOpen = true) { actions.subtitle(null) }) +
        stream?.subtitleTracks.orEmpty().mapIndexed { i, track ->
            MenuAction(subtitleNames[i], "subtitle-${track.index}", selected = track.index == stream?.subtitleIndex, keepOpen = true) { actions.subtitle(track.index) }
        }
    val first = remember { FocusRequester() }
    val onExtra = extras.any { it.tag == focus }
    val onSubtitles = !onExtra && (subtitlesFirst || audio.isEmpty())
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TrackColumn(stringResource(R.string.menu_audio), "tracks-audio", audio, first.takeIf { !onExtra && !onSubtitles }, Modifier.weight(1f))
            TrackColumn(stringResource(R.string.menu_subtitles), "tracks-subtitles", subtitles, first.takeIf { onSubtitles }, Modifier.weight(1f))
        }
        if (extras.isNotEmpty()) {
            Column(Modifier.padding(start = 6.dp, end = 6.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                extras.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { PanelLine(it, Modifier.weight(1f).then(if (it.tag == focus) Modifier.focusRequester(first) else Modifier)) }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
    FocusOnce(first)
}

/** One of the two columns; coming from the other one, the focus lands on what is chosen here. */
@Composable
private fun TrackColumn(title: String, tag: String, tracks: List<MenuAction>, focus: FocusRequester?, modifier: Modifier) {
    val chosen = focus ?: remember { FocusRequester() }
    Column(modifier.testTag(tag)) {
        Text(title, style = FoyarrType.RowTitle, color = FoyarrColors.Text, modifier = Modifier.padding(start = 6.dp, bottom = 10.dp))
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(6.dp).focusRestorer(chosen).focusGroup(),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            val at = tracks.indexOfFirst { it.selected }.coerceAtLeast(0)
            tracks.forEachIndexed { index, track -> PanelLine(track, if (index == at) Modifier.focusRequester(chosen) else Modifier) }
        }
    }
}

/** "+120 ms", "−40 ms", "0 ms". */
@Composable
fun delayText(ms: Int): String = (if (ms > 0) "+" else "") + stringResource(R.string.menu_audio_delay_value, ms)

@Composable
fun outputName(output: AudioOutput): String = stringResource(
    when (output) {
        AudioOutput.BLUETOOTH -> R.string.output_bluetooth
        AudioOutput.HDMI -> R.string.output_hdmi
        AudioOutput.OPTICAL -> R.string.output_optical
        AudioOutput.USB -> R.string.output_usb
        AudioOutput.HEADPHONES -> R.string.output_headphones
        AudioOutput.SPEAKER -> R.string.output_speaker
    },
)

/** "Film.2025.BluRay · fits this file · SDH · Open Subtitles". */
@Composable
private fun remoteName(subtitle: RemoteSubtitle): String = listOfNotNull(
    subtitle.name.ifBlank { null },
    stringResource(R.string.find_subtitles_exact).takeIf { subtitle.exact },
    stringResource(R.string.track_forced).takeIf { subtitle.forced },
    stringResource(R.string.track_sdh).takeIf { subtitle.hearingImpaired },
    stringResource(R.string.find_subtitles_machine).takeIf { subtitle.machine },
    subtitle.provider.ifBlank { null },
).joinToString(" · ")

@Composable
fun sizeName(size: SubtitleSize) = stringResource(
    when (size) {
        SubtitleSize.SMALL -> R.string.sub_size_small
        SubtitleSize.MEDIUM -> R.string.sub_size_medium
        SubtitleSize.LARGE -> R.string.sub_size_large
        SubtitleSize.EXTRA_LARGE -> R.string.sub_size_extra_large
    },
)

@Composable
fun backgroundName(background: SubtitleBackground) = stringResource(
    when (background) {
        SubtitleBackground.NONE -> R.string.sub_background_none
        SubtitleBackground.TRANSLUCENT -> R.string.sub_background_translucent
        SubtitleBackground.SOLID -> R.string.sub_background_solid
    },
)

@Composable
fun edgeName(edge: SubtitleEdge) = stringResource(
    when (edge) {
        SubtitleEdge.NONE -> R.string.sub_edge_none
        SubtitleEdge.OUTLINE -> R.string.sub_edge_outline
        SubtitleEdge.DROP_SHADOW -> R.string.sub_edge_shadow
    },
)

@Composable
fun colourName(color: Long) = stringResource(
    when (SUBTITLE_COLOURS.indexOf(color)) {
        1 -> R.string.sub_colour_yellow
        2 -> R.string.sub_colour_green
        3 -> R.string.sub_colour_cyan
        else -> R.string.sub_colour_white
    },
)

@Composable
private fun zoomName(zoom: Zoom) = stringResource(
    when (zoom) {
        Zoom.FIT -> R.string.zoom_fit
        Zoom.CROP -> R.string.zoom_crop
        Zoom.STRETCH -> R.string.zoom_stretch
    },
)

@Composable
private fun speedName(speed: Float, locale: Locale): String =
    if (speed == 1f) stringResource(R.string.speed_normal) else String.format(locale, "%s×", if (speed * 100 % 10 == 0f) String.format(locale, "%.1f", speed) else String.format(locale, "%.2f", speed))

@Composable
private fun sleepName(state: PlayerMenuState): String {
    val sleep = state.sleep ?: return stringResource(R.string.setting_off)
    return sleep.minutesLeft(state.nowMs)?.let { stringResource(R.string.duration_minutes, it) } ?: stringResource(R.string.sleep_after_episode)
}

@Composable
private fun qualityName(state: PlayerMenuState, locale: Locale): String =
    if (!state.manualQuality) stringResource(R.string.quality_auto, bitrateName(state.automaticBitrate, locale)) else bitrateName(state.maxBitrate, locale)

@Composable
fun bitrateName(bitsPerSecond: Int?, locale: Locale): String =
    if (bitsPerSecond == null) stringResource(R.string.quality_unlimited) else stringResource(R.string.quality_mbit, mbitText(bitsPerSecond, locale))

fun mbitText(bitsPerSecond: Int, locale: Locale): String {
    val mbit = bitsPerSecond / 1_000_000.0
    return if (mbit % 1.0 == 0.0) String.format(locale, "%d", mbit.toInt()) else String.format(locale, "%.1f", mbit)
}

@Composable
private fun seconds(ms: Long, locale: Locale): String =
    stringResource(R.string.timing_value, (if (ms > 0) "+" else "") + String.format(locale, "%.1f", ms / 1000.0))
