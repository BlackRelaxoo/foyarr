package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.details.openItem
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.profiles.PinCheck
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** IDEAS C4: nothing leads out of a kids' profile except an adult's PIN. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class KidsProfileTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val jellyfin = FakeJellyfin().apply {
        users.clear()
        users += FakeJellyfin.User("4a1c1f5e8b2d4c7e9f0a1b2c3d4e5f60", "alex", "secret", admin = true)
        users += FakeJellyfin.User("7b2d2e6f9c3e4d8fa01b2c3d4e5f6071", "sam", "", maxAge = 6)
        fun film(n: Int, name: String, rating: String?) = FakeJellyfin.Item("c%031d".format(n), name, runTimeTicks = 54_000_000_000, year = 2024, genres = listOf("Familie"), libraryId = FakeJellyfin.FILMS_LIBRARY, officialRating = rating)
        items.clear()
        (1..8).forEach { items += film(it, "Wolkenfest $it", "FSK-6") }
        items += film(20, "Mitternacht", "FSK-16")
        items += film(21, "Ohne Freigabe", null)
    }
    private val fake = AppOnFakeServer(compose, jellyfin)
    private val container = fake.container
    private val adult = fake.addProfile("alex")
    private val kid = fake.addProfile("sam", colorIndex = 1)

    @After fun close() = fake.close()

    private fun app(): AppViewModel = ViewModelProvider(compose.activity)[AppViewModel::class.java]
    private fun profile(id: String): Profile = container.profiles.profiles.value.first { it.id == id }
    private fun kidsOn() {
        container.profiles.setPin(adult.id, "1234")
        container.settings.updateProfile(kid.id) { it.copy(kids = true) }
    }

    @Test
    fun `only an admin's PIN or the profile's own switches it on, and never without a way back`() = runBlocking {
        val app = AppViewModel(container)
        assertEquals(KidsSwitch.NEEDS_ADULT_PIN, app.switchKids(kid, on = true, confirmed = false))

        container.profiles.setPin(adult.id, "1234")
        assertEquals(KidsSwitch.DONE, app.switchKids(kid, on = true, confirmed = false))
        assertEquals(Destination.Pin(kid.id, PinPurpose.KIDS_ON), app.destination.value)
        assertFalse("not before the PIN", container.settings.profile(kid.id).value.kids)
        assertTrue(app.checkAdultPin(kid, PinPurpose.KIDS_ON, "9999") is PinCheck.Wrong)
        assertEquals(PinCheck.Right, app.checkAdultPin(kid, PinPurpose.KIDS_ON, "1234"))
        app.unlocked(kid, PinPurpose.KIDS_ON)
        assertTrue(container.settings.profile(kid.id).value.kids)

        // Its options are behind an adult's PIN now, and so is switching it off.
        app.options(profile(kid.id))
        assertEquals(Destination.Pin(kid.id, PinPurpose.KIDS_OPTIONS), app.destination.value)
    }

    @Test
    fun `the proxy session ending on the way is no crash`() = runBlocking {
        val app = AppViewModel(container)
        container.profiles.setPin(adult.id, "1234")
        val asked = java.util.concurrent.atomic.AtomicInteger()
        // The admin is still found; the question for the age limit meets the proxy's login page.
        fake.fault = { request ->
            if (request.url.encodedPath == "/Users/Me" && asked.incrementAndGet() > 1) mockwebserver3.MockResponse.Builder().code(200).addHeader("Content-Type", "text/html").body("<html>Sign in</html>").build() else null
        }
        assertEquals(KidsSwitch.NO_ANSWER, app.switchKids(kid, on = true, confirmed = false))
        assertEquals(2, asked.get())
    }

    @Test
    fun `an adult who is no admin cannot switch it on, and a user without age limit is asked about`() = runBlocking {
        val app = AppViewModel(container)
        container.profiles.setPin(adult.id, "1234")
        jellyfin.users[1] = jellyfin.users[1].copy(maxAge = null)
        assertEquals(KidsSwitch.NO_AGE_LIMIT, app.switchKids(kid, on = true, confirmed = false))
        assertEquals(KidsSwitch.DONE, app.switchKids(kid, on = true, confirmed = true))
        jellyfin.users[0] = jellyfin.users[0].copy(admin = false)
        assertEquals(KidsSwitch.NEEDS_ADMIN_PIN, app.switchKids(kid, on = true, confirmed = false))
    }

    @Test
    fun `every way out asks for an adult's PIN, also after a restart`() {
        kidsOn()
        val app = AppViewModel(container)
        app.choose(profile(kid.id))
        val home = Destination.Home(kid.id)
        assertEquals(home, app.destination.value)
        val gate = Destination.Pin(kid.id, PinPurpose.LEAVE_KIDS)
        listOf<Destination>(
            Destination.Settings(kid.id, home), Destination.MyMedia(kid.id), Destination.Servers, Destination.AddServer, Destination.AddProfile,
            Destination.Profiles(), Destination.ProfileMenu(kid.id), Destination.ChoosePicture(kid.id), Destination.Diagnostics(home), Destination.Advanced(), Destination.Setup,
            Destination.Home(adult.id), Destination.Pin(adult.id, PinPurpose.UNLOCK), Destination.Pin(kid.id, PinPurpose.OPTIONS), Destination.Pin(kid.id, PinPurpose.CHOOSE),
            Destination.ForgotPin(adult.id, PinPurpose.UNLOCK), Destination.RenameServer("x"), Destination.ChooseServer,
        ).forEach { way ->
            app.go(home)
            app.go(way)
            assertEquals(way.toString(), gate, app.destination.value)
        }
        app.go(home)
        app.backToProfiles(null)
        assertEquals(gate, app.destination.value)
        assertEquals("still signed in as the child", kid.id, container.activeProfileId)

        assertEquals("closing the app is no way out", home, AppViewModel(container).destination.value)

        app.unlocked(profile(kid.id), PinPurpose.LEAVE_KIDS)
        assertEquals(Destination.Profiles(kid.id), app.destination.value)
        assertNull(container.settings.device.value.kidsInside)
        assertTrue(AppViewModel(container).destination.value is Destination.Profiles)
    }

    @Test
    fun `after a restart the child's own PIN cannot be walked around with Back`() {
        kidsOn()
        container.profiles.setPin(kid.id, "5678")
        val app = AppViewModel(container)
        app.enter(profile(kid.id))
        // The same process still knows who was in; a new one does not.
        listOf(container, AppContainer(androidx.test.core.app.ApplicationProvider.getApplicationContext(), fake.store)).forEach { process ->
            val again = AppViewModel(process)
            assertEquals(Destination.Pin(kid.id, PinPurpose.UNLOCK), again.destination.value)
            repeat(4) {
                again.leavePin(again.destination.value as Destination.Pin)
                assertTrue("at a PIN, not at ${again.destination.value}", again.destination.value is Destination.Pin)
            }
            assertNull(process.activeProfileId)
        }
        // Inside, Back from the question for an adult's PIN leads home as before.
        app.enter(profile(kid.id))
        app.backToProfiles(null)
        app.leavePin(app.destination.value as Destination.Pin)
        assertEquals(Destination.Home(kid.id), app.destination.value)
    }

    @Test
    fun `wrong tries lock the question, not the adult's profile`() {
        kidsOn()
        val app = AppViewModel(container)
        app.choose(profile(kid.id))
        repeat(12) { app.checkAdultPin(kid, PinPurpose.LEAVE_KIDS, "0000") }
        assertTrue(app.checkAdultPin(kid, PinPurpose.LEAVE_KIDS, "1234") is PinCheck.LockedOut)
        assertEquals(PinCheck.Right, container.profiles.checkPin(adult.id, "1234"))
    }

    @Test
    fun `the child's screens show only allowed titles, in large tiles, and nothing to manage`() {
        kidsOn()
        fake.show()
        compose.runOnUiThread { app().choose(profile(kid.id)) }
        fake.waitFor("tile-Wolkenfest 1")
        listOf("tile-Mitternacht", "tile-Ohne Freigabe").forEach { fake.node(it).assertDoesNotExist() }
        fake.node("home-description").assertDoesNotExist()
        fake.shot("77-kids-home")

        fake.press(Key.Menu)
        fake.node("rail-settings").assertDoesNotExist()
        fake.node("rail-my-media").assertDoesNotExist()
        fake.shot("78-kids-rail")
        fake.press(Key.DirectionDown, 6)
        fake.press(Key.DirectionCenter)
        fake.waitFor("key-0")
        fake.shot("79-kids-leave")
        fake.back()
        fake.waitFor("home")

        compose.runOnUiThread { app().openItem(kid.id, MediaItem("c%031d".format(1), "Wolkenfest 1", ItemKind.MOVIE)) }
        fake.waitFor("details-more")
        fake.node("details-trailer").assertDoesNotExist()
        fake.node("details-more").fetchSemanticsNode()
        compose.waitForIdle()
        fake.shot("80-kids-details")
    }

    @Test
    fun `closing the app with Back twice asks for an adult's PIN, and the child is still in next time`() {
        kidsOn()
        fake.show()
        compose.runOnUiThread { app().choose(profile(kid.id)) }
        fake.waitFor("tile-Wolkenfest 1")
        fake.back()
        fake.waitFor("leave-notice")
        fake.back()
        fake.waitFor("key-0")
        assertFalse(compose.activity.isFinishing)
        assertEquals(Destination.Pin(kid.id, PinPurpose.CLOSE_APP), app().destination.value)
        fake.shot("124-kids-close")
        fake.back()
        fake.waitFor("home")
        assertFalse("without the PIN the child stays in", compose.activity.isFinishing)

        fake.back()
        fake.waitFor("leave-notice")
        fake.back()
        fake.waitFor("key-0")
        listOf(Key.One, Key.Two, Key.Three, Key.Four).forEach { fake.press(it) }
        compose.idleUntil { compose.activity.isFinishing }
        assertEquals("closing it is no way out", Destination.Home(kid.id), AppViewModel(container).destination.value)
    }

    @Test
    fun `without an adult's PIN on the TV there is nothing to ask for`() {
        container.settings.updateProfile(kid.id) { it.copy(kids = true) }
        val app = AppViewModel(container)
        app.enter(profile(kid.id))
        app.leaveApp()
        assertTrue(app.closing)
    }

    @Test
    fun `the profile menu explains what is missing`() {
        fake.show()
        compose.runOnUiThread { app().options(profile(kid.id)) }
        fake.waitFor("menu-kids")
        fake.node("menu-pin").assertIsFocused()
        fake.press(Key.DirectionRight, 4)
        fake.press(Key.DirectionCenter)
        compose.waitUntil(5_000) { runCatching { fake.node("kids-text").fetchSemanticsNode().config.toString().contains("First set a PIN") }.getOrDefault(false) }
        fake.shot("81-kids-switch")
    }
}
