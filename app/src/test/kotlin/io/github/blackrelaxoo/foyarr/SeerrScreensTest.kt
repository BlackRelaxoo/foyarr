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

/** IDEAS C5 from the settings to the note on the home screen, against a fake Jellyseerr. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class SeerrScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val seerr = FakeSeerr()
    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = seerr.handle(request)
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
        fake.waitFor("request-send")
        fake.press(Key.DirectionCenter)
        fake.waitFor("request-ok")
        fake.shot("85-seerr-requested")
        fake.press(Key.DirectionCenter)
        fake.waitGone("request-ok")
        assertEquals(4, seerr.requests.single().userId)

        seerr.titles[0].status = 5
        go(Destination.Home(profile.id))
        fake.waitFor("button-arrived")
        fake.shot("86-seerr-arrived")
        fake.press(Key.DirectionUp)
        fake.press(Key.DirectionRight)
        fake.press(Key.DirectionCenter)
        fake.waitFor("search")
        assertTrue(fake.container.seerrStore.asked.value.isEmpty())
    }

    @Test
    fun `hidden without Jellyseerr and in a kids' profile`() {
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

    private fun text(tag: String): String = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes()
        .joinToString { it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.joinToString("") }

    private fun click(tag: String) {
        val action = compose.onNode(hasTestTag(tag)).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
        compose.runOnUiThread { action() }
        compose.waitForIdle()
    }
}
