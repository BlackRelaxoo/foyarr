package io.github.blackrelaxoo.foyarr

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.seerr.Outside
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrDownload
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrNews
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrRelease
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrSeason
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrState
import io.github.blackrelaxoo.foyarr.requests.newsText
import io.github.blackrelaxoo.foyarr.requests.outsideStatus
import io.github.blackrelaxoo.foyarr.requests.seasonsSentence
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Every wording of S1 to S4 (docs/IDEAS.md), in both languages. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "en-w960dp-h540dp-land-television-xhdpi", application = Application::class)
class RequestTextsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val year = LocalDate.now().year

    private fun <T> read(text: @Composable () -> T): T {
        var read: T? = null
        compose.setContent { read = text() }
        compose.waitForIdle()
        return read!!
    }

    private fun film(state: SeerrState, download: SeerrDownload? = null, release: SeerrRelease? = null, is4k: Boolean = false) =
        Outside(SeerrKind.FILM, 1, state = state, download = download, release = release, is4k = is4k)

    private fun films() = listOf(
        film(SeerrState.NONE), film(SeerrState.WAITING), film(SeerrState.SEARCHING), film(SeerrState.DOWNLOADING),
        film(SeerrState.DOWNLOADING, SeerrDownload(percent = 64)), film(SeerrState.DOWNLOADING, SeerrDownload(percent = 64, secondsLeft = 700)),
        film(SeerrState.DOWNLOADING, SeerrDownload(percent = 3, secondsLeft = 7_500)), film(SeerrState.DOWNLOADING, SeerrDownload(SeerrDownload.Status.QUEUED)),
        film(SeerrState.DOWNLOADING, SeerrDownload(SeerrDownload.Status.PAUSED, 40)), film(SeerrState.DOWNLOADING, SeerrDownload(SeerrDownload.Status.PROBLEM)),
        film(SeerrState.PREPARING), film(SeerrState.HERE), film(SeerrState.DECLINED), film(SeerrState.FAILED), film(SeerrState.REMOVED), film(SeerrState.BLOCKED),
        film(SeerrState.NOT_RELEASED), film(SeerrState.NOT_RELEASED, release = SeerrRelease("$year-03-12", SeerrRelease.Kind.DIGITAL)),
        film(SeerrState.NOT_RELEASED, release = SeerrRelease("$year-03-12", SeerrRelease.Kind.CINEMA)), film(SeerrState.NOT_RELEASED, release = SeerrRelease("2099-03-12", SeerrRelease.Kind.TV)),
        film(SeerrState.WAITING, is4k = true),
    )

    private fun season(number: Int, state: SeerrState, here: Int? = 0, release: SeerrRelease? = null) = SeerrSeason(number, state = state, total = 10, here = here, release = release)

    private fun series() = listOf(
        listOf(season(1, SeerrState.HERE, 10), season(2, SeerrState.HERE, 10), season(3, SeerrState.DOWNLOADING, 5)),
        listOf(season(0, SeerrState.NONE), season(1, SeerrState.HERE), season(2, SeerrState.HERE), season(3, SeerrState.HERE), season(4, SeerrState.PARTLY_HERE, 5)),
        listOf(season(1, SeerrState.HERE), season(2, SeerrState.WAITING), season(3, SeerrState.NOT_RELEASED, release = SeerrRelease("$year-03-12", SeerrRelease.Kind.TV)), season(4, SeerrState.NOT_RELEASED)),
        listOf(season(1, SeerrState.NONE), season(2, SeerrState.HERE), season(3, SeerrState.NONE), season(5, SeerrState.NONE)),
    )

    private fun news() = listOf(
        SeerrNews("a", SeerrKind.FILM, 1, "Dune", 0), SeerrNews("b", SeerrKind.SERIES, 1, "Xanten", 0, seasons = listOf(3), complete = true),
        SeerrNews("c", SeerrKind.SERIES, 1, "Xanten", 0, seasons = listOf(1, 2, 3), complete = true), SeerrNews("d", SeerrKind.FILM, 1, "Dune", 0, declined = true),
    )

    @Test
    fun english() {
        val (status, seasons, told) = read { Triple(films().map { outsideStatus(it) }, series().map { seasonsSentence(it) }, news().map { newsText(it) }) }
        assertEquals(
            listOf(
                "Missing", "Waiting for approval", "Searching", "Downloading", "Downloading · 64 %", "Downloading · 64 % · about 12 min left",
                "Downloading · 3 % · about 2 hr 5 min left", "In the download queue", "Download paused · 40 %", "The download has a problem",
                "Preparing", "Ready", "Declined", "Did not work", "Deleted", "Blocked",
                "No release date yet", "Out digitally on March 12", "In cinemas on March 12", "Starts on March 12, 2099", "4K · Waiting for approval",
            ),
            status,
        )
        assertEquals(
            listOf(
                "Seasons 1 and 2 here, season 3 downloading (5 of 10 episodes)",
                "Seasons 1 to 3 here, season 4 with 5 of 10 episodes, specials missing",
                "Season 1 here, season 2 waiting for approval, season 3 from March 12, season 4 not out yet",
                "Seasons 1, 3 and 5 missing, season 2 here",
            ),
            seasons,
        )
        assertEquals(listOf("“Dune” is here now", "“Xanten”, season 3 is here now", "“Xanten”, seasons 1 to 3 are here now", "Request for “Dune” was declined"), told)
    }

    @Test
    @Config(qualifiers = "de-w960dp-h540dp-land-television-xhdpi")
    fun german() {
        val (status, seasons, told) = read { Triple(films().map { outsideStatus(it) }, series().map { seasonsSentence(it) }, news().map { newsText(it) }) }
        assertEquals(
            listOf(
                "Fehlt", "Wartet auf Freigabe", "Wird gesucht", "Wird geladen", "Wird geladen · 64 %",
                "Wird geladen · 64 % · noch etwa 12 Min.", "Wird geladen · 3 % · noch etwa 2 Std. 5 Min.", "In der Warteschlange", "Download angehalten · 40 %", "Problem beim Herunterladen",
                "Wird vorbereitet", "Bereit", "Abgelehnt", "Hat nicht geklappt", "Gelöscht",
                "Gesperrt", "Noch kein Termin bekannt", "Digital ab 12. März", "Im Kino ab 12. März", "Startet am 12. März 2099",
                "4K · Wartet auf Freigabe",
            ),
            status,
        )
        assertEquals(
            listOf(
                "Staffeln 1 und 2 da, Staffel 3 wird geladen (5 von 10 Folgen)",
                "Staffeln 1 bis 3 da, Staffel 4 mit 5 von 10 Folgen, Extras fehlen",
                "Staffel 1 da, Staffel 2 wartet auf Freigabe, Staffel 3 ab 12. März, Staffel 4 noch nicht erschienen",
                "Staffeln 1, 3 und 5 fehlen, Staffel 2 da",
            ),
            seasons,
        )
        assertEquals(listOf("„Dune“ ist jetzt da", "„Xanten“, Staffel 3 ist jetzt da", "„Xanten“, Staffeln 1 bis 3 sind jetzt da", "Wunsch „Dune“ wurde abgelehnt"), told)
    }
}
