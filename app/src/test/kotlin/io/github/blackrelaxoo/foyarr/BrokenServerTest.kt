package io.github.blackrelaxoo.foyarr

import androidx.compose.ui.input.key.Key
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.music.MusicList
import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.MockResponse
import mockwebserver3.SocketEffect
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Hardening (docs/AUDIT.md, stability): every screen of a profile is opened, used and left while the
 * server answers with errors, rubbish or half an answer. Nothing may throw past the app's own
 * handling: on a TV that would close it.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class BrokenServerTest(private val name: String, private val answer: () -> MockResponse) : FocusOnTv() {
    private val crashes = CopyOnWriteArrayList<Throwable>()
    private var before: Thread.UncaughtExceptionHandler? = null

    @Before fun watchCrashes() {
        before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> crashes += error }
    }

    @After fun handlerBack() = Thread.setDefaultUncaughtExceptionHandler(before)

    @Test
    fun `no screen crashes`() {
        fake.show()
        val film = film().id
        val series = jellyfin.item("Xanten").id
        fake.fault = { answer() }
        listOf(
            Destination.Home(profile.id),
            Destination.Page(profile.id, PageScope.FILMS),
            Destination.Page(profile.id, PageScope.SERIES),
            Destination.ComingSoon(profile.id),
            Destination.MyList(profile.id),
            Destination.Search(profile.id, "Xanten"),
            Destination.Details(profile.id, film),
            Destination.Details(profile.id, series),
            Destination.Person(profile.id, "b".repeat(32), "Somebody"),
            Destination.Genres(profile.id, films = true),
            Destination.Browse(profile.id, films = true),
            Destination.Browse(profile.id, films = false),
            Destination.MyMedia(profile.id),
            Destination.LiveTv(profile.id),
            Destination.Guide(profile.id),
            Destination.Recordings(profile.id),
            Destination.LivePlayer(profile.id, "c".repeat(32)),
            Destination.Music(profile.id),
            Destination.MusicLists(profile.id, MusicList.entries.first()),
            Destination.MusicItem(profile.id, "d".repeat(32)),
            Destination.Photos(profile.id),
            Destination.Slideshow(profile.id, "e".repeat(32)),
            Destination.Settings(profile.id, Destination.Home(profile.id)),
            Destination.Player(profile.id, PlayRequest(film, "A film", 0)),
            Destination.Profiles(profile.id),
        ).forEach { screen ->
            // What a screen's own coroutines throw comes out of the test rule, not the handler.
            runCatching {
                compose.runOnUiThread { if (screen is ProfileScreen) app.section(profile.id, screen) else app.go(screen) }
                compose.waitForIdle()
                // Requests are answered outside Compose's clock.
                repeat(4) { Thread.sleep(25); compose.waitForIdle() }
                fake.press(Key.DirectionDown)
                fake.press(Key.DirectionCenter)
                repeat(2) { Thread.sleep(25); compose.waitForIdle() }
            }.onFailure { crashes += it }
            assertEquals("$name on ${screen::class.simpleName}", emptyList<Throwable>(), crashes.toList())
        }
    }

    companion object {
        private fun json(body: String, code: Int = 200) = MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body)

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun faults(): List<Array<Any>> = listOf<Pair<String, () -> MockResponse>>(
            "error 500" to { MockResponse.Builder().code(500).build() },
            "the login page of a proxy" to { MockResponse.Builder().code(200).addHeader("Content-Type", "text/html").body("<html><h1>Sign in</h1></html>").build() },
            "an error page of the web server" to { MockResponse.Builder().code(502).addHeader("Content-Type", "text/html").body("<html><h1>502 Bad Gateway</h1></html>").build() },
            "token no longer valid" to { MockResponse.Builder().code(401).build() },
            "rubbish instead of JSON" to { json("}{ not json").build() },
            "an empty object" to { json("{}").build() },
            "a list where an object belongs" to { json("[]").build() },
            "an empty answer" to { json("").build() },
            "half an answer" to { json("{\"Items\": [" + " ".repeat(20_000)).onResponseBody(SocketEffect.ShutdownConnection).build() },
        ).map { (name, answer) -> arrayOf(name, answer) }
    }
}
