package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrConfig
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSeerr
import java.net.InetAddress
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** IDEAS C5 from the settings to the note on the home screen, against a fake Seerr connected directly. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class SeerrScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val seerr = FakeSeerr()
    @Volatile private var blocked: (RecordedRequest) -> Boolean = { false }
    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                if (blocked(request)) MockResponse.Builder().code(302).addHeader("Location", "https://team.cloudflareaccess.com/cdn-cgi/access/login/seerr").build() else seerr.handle(request)
        }
        start(InetAddress.getByName("127.0.0.1"), 0)
    }
    private val fake = AppOnFakeServer(compose, FakeJellyfin().apply { users[0] = users[0].copy(admin = true) })
    private val profile = fake.addProfile("demo").also { seerr.users[it.id] = 4 }
    private val address = "http://127.0.0.1:${web.port}"

    @After fun close() {
        fake.close()
        web.close()
    }

    private fun app() = ViewModelProvider(compose.activity)[AppViewModel::class.java]
    private fun go(next: Destination) = compose.runOnUiThread { app().go(next) }
    private fun setUp() = fake.container.seerrStore.save(fake.container.servers.server.value!!.key, SeerrConfig(ServerAddress.parse(address)!!, seerr.apiKey))
    private fun focusedIn(tag: String) = compose.onNode(isFocused() and hasAnyAncestor(hasTestTag(tag))).assertExists()

    @Test
    fun `an admin enters address and key once`() {
        fake.show()
        go(Destination.Settings(profile.id, Destination.Home(profile.id)))
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("setting-seerr")) }.isSuccess }
        click("setting-seerr")
        fake.waitFor("seerr")
        fake.node("seerr-address").performTextReplacement(address)
        fake.node("seerr-key").performTextReplacement("wrong")
        fake.press(Key.DirectionDown)
        click("seerr-save")
        compose.waitUntil(5_000) { text("seerr-message").contains("does not accept") }
        fake.shot("83-seerr-settings")
        assertTrue("nothing wrong is kept", fake.container.seerrStore.configs.value.isEmpty())
        fake.node("seerr-key").performTextReplacement(seerr.apiKey)
        click("seerr-save")
        fake.waitGone("seerr")
        assertEquals(seerr.apiKey, fake.container.seerrStore.configs.value.values.single().apiKey)
    }

    @Test
    fun `a proxy of its own in front of Seerr - a service token, or signing in with the phone`() {
        // What Cloudflare Access answers to somebody it does not know, unless the headers are right.
        blocked = { request -> request.headers["CF-Access-Client-Secret"] != "s3" }
        fake.container.silentSignIn = { false }
        fake.show()
        go(Destination.Settings(profile.id, Destination.Home(profile.id), seerr = true))
        fake.waitFor("seerr")
        fake.node("seerr-address").performTextReplacement(address)
        fake.node("seerr-key").performTextReplacement(seerr.apiKey)
        click("seerr-save")
        fake.waitFor("seerr-sign-in")
        assertTrue(text("seerr-message").contains("proxy"))
        focusedIn("seerr")
        fake.shot("213-seerr-proxy")

        click("seerr-sign-in")
        fake.waitFor("qr")
        fake.shot("214-seerr-sign-in")
        assertEquals("kept, so that its cookies may be", "$address/", fake.container.seerrStore.configs.value.values.single().address.toString())
        assertEquals("the server in use stays", fake.address, fake.container.servers.server.value!!.address)
        // Back: its page again, which checks by itself; now with a service token.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        fake.waitFor("seerr-sign-in")
        click("preset-cloudflare")
        fake.node("seerr-header-1-value").performTextReplacement("id.access")
        fake.node("seerr-header-2-value").performTextReplacement("s3")
        fake.shot("215-seerr-headers")
        click("seerr-save")
        fake.waitGone("seerr")
        assertEquals(listOf("CF-Access-Client-Id", "CF-Access-Client-Secret"), fake.container.seerrStore.configs.value.values.single().headers.map { it.name })

        // Opened again: nothing secret on screen, and saving without typing it again keeps it.
        go(Destination.Home(profile.id))
        go(Destination.Settings(profile.id, Destination.Home(profile.id), seerr = true))
        fake.waitGone("seerr")
        assertEquals("s3", fake.container.seerrStore.configs.value.values.single().headers.last().value)
    }

    @Test
    fun `nothing found, requested, arrived`() {
        setUp()
        fake.show()
        compose.runOnUiThread { app().choose(profile) }
        fake.waitFor("home")
        go(Destination.Search(profile.id, "sternwarte"))
        fake.waitFor("request-movie-9001")
        fake.press(Key.DirectionDown)
        fake.press(Key.DirectionLeft)
        focusedIn("request-movie-9001")
        fake.shot("84-seerr-request")
        fake.press(Key.DirectionCenter)
        fake.waitFor("outside-request")
        compose.idleUntil { text("outside-status").contains("Missing") }
        focusedIn("outside-buttons")
        fake.press(Key.DirectionCenter)
        compose.idleUntil { text("outside-note").startsWith("Requested.") }
        fake.shot("85-seerr-requested")
        assertEquals(4, seerr.requests.single().userId)
        assertEquals("Waiting for approval", text("outside-status"))

        // The same button is "OK" now, and leads back to the tile, which says so too.
        fake.press(Key.DirectionCenter)
        fake.waitFor("search")
        compose.idleUntil { text("request-movie-9001").contains("Requested") }
        focusedIn("results-requestable")

        seerr.decide(seerr.requests.single(), status = 5)
        compose.mainClock.advanceTimeBy(5 * 60_000L)
        // Said quietly where the person is, and kept as a button on Home.
        compose.idleUntil { text("remote-notice").contains("is here now") }
        go(Destination.Home(profile.id))
        fake.waitFor("button-arrived")
        fake.shot("86-seerr-arrived")
        click("button-arrived")
        fake.waitFor("outside")
        assertTrue(fake.container.seerrStore.profiles.value.getValue(profile.id).news.isEmpty())
    }

    @Test
    fun `hidden without Seerr and in a kids' profile`() {
        fake.show()
        compose.runOnUiThread { app().choose(profile) }
        go(Destination.Search(profile.id, "sternwarte"))
        fake.waitFor("search-hint")
        compose.waitUntil(5_000) { text("search-hint").contains("sternwarte") }
        fake.node("results-requestable").assertDoesNotExist()
        setUp()
        fake.container.settings.updateProfile(profile.id) { it.copy(kids = true) }
        go(Destination.Home(profile.id))
        go(Destination.Search(profile.id, "sternwarte"))
        compose.waitUntil(5_000) { text("search-hint").contains("sternwarte") }
        assertTrue(seerr.received.none { it.url.encodedPath.endsWith("/search") })
    }

    private fun text(tag: String): String = compose.onAllNodes(hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes()
        .joinToString { it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.joinToString("") }

    private fun click(tag: String) {
        val action = compose.onNode(hasTestTag(tag)).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
        compose.runOnUiThread { action() }
        compose.waitForIdle()
    }
}
