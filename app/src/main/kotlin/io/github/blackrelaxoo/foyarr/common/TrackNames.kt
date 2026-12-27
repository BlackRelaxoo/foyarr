package io.github.blackrelaxoo.foyarr.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import io.github.blackrelaxoo.foyarr.R
import io.github.blackrelaxoo.foyarr.core.data.library.TrackFacts

/**
 * The names of a list of audio tracks (IDEAS W16), the same in the player and on the details page:
 * "Deutsch · Dolby Digital 5.1 · Standard". Tracks that would read the same also get the name
 * they have in the file.
 */
@Composable
fun audioNames(tracks: List<TrackFacts>): List<String> = distinct(tracks, tracks.map { audioName(it) })

/** The names of a list of subtitles: "Deutsch · Erzwungen · SRT", "English · SDH · PGS". */
@Composable
fun subtitleNames(tracks: List<TrackFacts>): List<String> = distinct(tracks, tracks.map { subtitleName(it) })

@Composable
fun audioName(track: TrackFacts): String {
    val layout = when (track.channels) {
        1 -> stringResource(R.string.track_mono)
        2 -> stringResource(R.string.track_stereo)
        else -> track.layout
    }
    return listOfNotNull(
        language(track),
        listOfNotNull(track.format, layout).joinToString(" ").ifEmpty { null },
        stringResource(R.string.track_commentary).takeIf { track.commentary },
        stringResource(R.string.track_audio_description).takeIf { track.audioDescription },
        stringResource(R.string.track_default).takeIf { track.isDefault },
    ).joinToString(" · ")
}

@Composable
fun subtitleName(track: TrackFacts): String = listOfNotNull(
    language(track),
    stringResource(R.string.track_forced).takeIf { track.forced },
    stringResource(R.string.track_sdh).takeIf { track.hearingImpaired },
    stringResource(R.string.track_commentary).takeIf { track.commentary },
    track.format,
    stringResource(R.string.track_external).takeIf { track.external },
    stringResource(R.string.track_default).takeIf { track.isDefault },
).joinToString(" · ")

/** Without a language the name in the file is the best there is. */
@Composable
private fun language(track: TrackFacts): String =
    track.languageName(LocalConfiguration.current.locales[0]) ?: track.title ?: stringResource(R.string.track_unknown_language)

private fun distinct(tracks: List<TrackFacts>, names: List<String>): List<String> = names.mapIndexed { i, name ->
    val title = tracks[i].title
    if (title != null && title !in name && names.count { it == name } > 1) "$name · $title" else name
}
