package io.github.blackrelaxoo.foyarr

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.settings.StartScreen
import io.github.blackrelaxoo.foyarr.search.SystemRequest
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin.Item
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A title from the TV's own search, in the whole app: "Who's watching?" first, then the title for that person. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class SystemSearchOnTvTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val film = "af000000000000000000000000000001"
    private val late = "af000000000000000000000000000002"
    private val jellyfin = FakeJellyfin().apply {
        users[1] = users[1].copy(maxAge = 12)
        items.clear()
        items += Item(film, "Perihel", year = 2001, genres = listOf("Drama"), libraryId = FakeJellyfin.FILMS_LIBRARY, officialRating = "FSK-6", overview = "Zwei Schwestern und ein Komet.")
        items += Item(late, "Mitternacht", year = 2003, genres = listOf("Thriller"), libraryId = FakeJellyfin.FILMS_LIBRARY, officialRating = "FSK-16")
    }
    private val fake = AppOnFakeServer(compose, jellyfin)
    private val container = fake.container
    private val adult = fake.addProfile("demo", "Sam")
    private val younger = fake.addProfile("alex", colorIndex = 1)
    private val app get() = ViewModelProvider(compose.activity)[AppViewModel::class.java]

    @After fun close() = fake.close()

    private fun ask(id: String) = compose.runOnUiThread {
        container.systemRequests.value = SystemRequest.from(Intent.ACTION_VIEW, Uri.parse("foyarr://item/$id"), null)
    }

    private fun asksFor(request: RecordedRequest, id: String) = request.url.encodedPath.replace("-", "").startsWith("/Items/$id")
    private fun says(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun choose(name: String) {
        fake.waitFor("profile-$name")
        fake.node("profile-$name").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `the picker says what opens, and another person than last time gets it`() {
        fake.paint()
        container.profiles.markUsed(adult.id)
        container.settings.updateDevice { it.copy(startScreen = StartScreen.LAST_PROFILE) }
        container.systemRequests.value = SystemRequest.Item(film)
        fake.show()
        fake.waitFor("profiles-then")
        assertTrue(says("Then: Perihel"))
        fake.node("profile-Sam").assertIsFocused()
        fake.shot("135-search-picker")
        choose("Alex")
        fake.waitFor("details-more")
        assertEquals(Destination.Details(younger.id, film), app.destination.value)
        assertEquals(younger.id, container.activeProfileId)
        fake.back()
        fake.waitFor("home")
        assertEquals(Destination.Home(younger.id), app.destination.value)
    }

    @Test
    @Config(qualifiers = "de-w960dp-h540dp-land-television-xhdpi")
    fun `somebody who may not see it gets the home screen and is told so, without its name`() {
        fake.paint()
        container.profiles.markUsed(adult.id)
        fake.show()
        ask(late)
        fake.waitFor("profiles-then")
        assertTrue(says("Danach: Mitternacht"))
        choose("Alex")
        compose.idleUntil { app.destination.value is Destination.Home && says("Dieser Titel ist für Alex nicht verfügbar.") }
        fake.shot("136-search-not-for-de")
        assertNull(app.notFor)
        // The one who may gets it.
        ask(late)
        choose("Sam")
        fake.waitFor("details-more")
        assertEquals(Destination.Details(adult.id, late), app.destination.value)
    }

    @Test
    fun `from inside the app, with a PIN and a child in`() {
        container.profiles.setPin(adult.id, "1234")
        container.settings.updateProfile(younger.id) { it.copy(kids = true) }
        fake.show()
        compose.runOnUiThread { app.enter(younger) }
        fake.waitFor("home")
        ask(film)
        // No PIN for the picker itself, the child may go on; the adult's profile stays behind its PIN.
        fake.waitFor("profile-Sam")
        choose("Sam")
        fake.waitFor("key-0")
        fake.back()
        choose("Alex")
        fake.waitFor("details-more")
        assertEquals(Destination.Details(younger.id, film), app.destination.value)
        // It is still the child's profile: leaving it needs an adult.
        compose.runOnUiThread { app.backToProfiles(null) }
        assertEquals(Destination.Pin(younger.id, PinPurpose.LEAVE_KIDS), app.destination.value)
        ask(film)
        choose("Sam")
        "1234".forEach { fake.node("key-$it").performClick() }
        compose.idleUntil { app.destination.value == Destination.Details(adult.id, film) }
    }

    @Test
    fun `left without a choice it does not open later`() {
        container.profiles.markUsed(adult.id)
        fake.show()
        ask(film)
        fake.waitFor("profiles-then")
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        fake.waitGone("profiles-then")
        choose("Sam")
        fake.waitFor("home")
        assertEquals(Destination.Home(adult.id), app.destination.value)
    }

    @Test
    fun `the proxy session ends in between, then on with the title, also with the answer that it is hidden`() {
        container.profiles.markUsed(adult.id)
        container.settings.updateDevice { it.copy(startScreen = StartScreen.ALWAYS_ASK) }
        fake.show()
        var expired = false
        // The page and the question whether it may be seen are asked at the same time: both meet the proxy.
        val refused = java.util.concurrent.atomic.AtomicInteger()
        fun bothRefused(count: Int) {
            compose.idleUntil { refused.get() == count }
            Thread.sleep(300)
            compose.waitForIdle()
        }
        fake.fault = { request ->
            if (expired && (asksFor(request, film) || asksFor(request, late))) {
                refused.incrementAndGet()
                MockResponse.Builder().code(200).addHeader("Content-Type", "text/html").body("<html>Sign in</html>").build()
            } else {
                null
            }
        }
        ask(film)
        fake.waitFor("profiles-then")
        expired = true
        choose("Sam")
        val page = Destination.Details(adult.id, film)
        compose.idleUntil { app.destination.value == Destination.SignInAgain(page) }
        bothRefused(2)
        expired = false
        compose.runOnUiThread { app.returnAfterSignIn(page) }
        fake.waitFor("details-more")
        assertEquals(page, app.destination.value)

        ask(late)
        fake.waitFor("profiles-then")
        expired = true
        choose("Alex")
        val hidden = Destination.Details(younger.id, late)
        compose.idleUntil { app.destination.value == Destination.SignInAgain(hidden) }
        bothRefused(4)
        expired = false
        compose.runOnUiThread { app.returnAfterSignIn(hidden) }
        compose.idleUntil { app.destination.value == Destination.Home(younger.id) }
    }

    @Test
    fun `no answer from the server is not a no - the page says so itself`() {
        fake.show()
        fake.fault = { request -> if (asksFor(request, film)) MockResponse.Builder().code(503).build() else null }
        ask(film)
        choose("Sam")
        Thread.sleep(300)
        compose.waitForIdle()
        assertEquals(Destination.Details(adult.id, film), app.destination.value)
        assertNull(app.notFor)
    }

    @Test
    fun `in the middle of a film`() {
        fake.show()
        compose.runOnUiThread {
            app.enter(adult)
            app.play(adult.id, PlayRequest(film, "Perihel", 0))
        }
        compose.waitForIdle()
        assertTrue(app.destination.value is Destination.Player)
        compose.runOnUiThread { app.sleep = null }
        ask(late)
        fake.waitFor("profile-Sam")
        choose("Sam")
        fake.waitFor("details-more")
        assertEquals(Destination.Details(adult.id, late), app.destination.value)
        fake.back()
        assertTrue("home, not the film", app.destination.value is Destination.Home)
        assertTrue(compose.onAllNodes(hasTestTag("player")).fetchSemanticsNodes().isEmpty())
    }
}
