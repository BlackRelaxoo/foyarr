package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInState
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.network.DiscoveredServer
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import io.github.blackrelaxoo.foyarr.common.ServerStatusBar
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrButton
import io.github.blackrelaxoo.foyarr.settings.WakeMacScreen
import io.github.blackrelaxoo.foyarr.settings.INVITE_PAGE
import io.github.blackrelaxoo.foyarr.settings.InviteScreen
import io.github.blackrelaxoo.foyarr.settings.invitationFor
import io.github.blackrelaxoo.foyarr.settings.isHomeOnly
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.onNodeWithText
import coil3.ImageLoader
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.profiles.PinHasher
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings
import io.github.blackrelaxoo.foyarr.profiles.ChooseServerScreen
import io.github.blackrelaxoo.foyarr.profiles.PickerEntry
import io.github.blackrelaxoo.foyarr.profiles.ProfilesScreen
import io.github.blackrelaxoo.foyarr.profiles.RenameServerScreen
import io.github.blackrelaxoo.foyarr.profiles.ServerActions
import io.github.blackrelaxoo.foyarr.profiles.ServersScreen
import io.github.blackrelaxoo.foyarr.signin.AddressScreen
import io.github.blackrelaxoo.foyarr.signin.SignInScreen
import io.github.blackrelaxoo.foyarr.signin.SignInUiState
import io.github.blackrelaxoo.foyarr.signin.displayAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Milestone 3, phase B: connecting and accounts. Screenshots and D-pad focus on the JVM, not on a TV. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class ConnectingScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val waiting = SignInUiState(lanAddress = "192.168.178.40:8099", code = "K7M4QX")
    private val livingRoom = DiscoveredServer("a1", "Living room", ServerAddress.parse("http://192.168.178.20:8096")!!)
    private val cellar = DiscoveredServer("b2", "Cellar", ServerAddress.parse("http://192.168.178.21:8096")!!)

    private fun show(lang: String = "en", content: @Composable () -> Unit) {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            FoyarrTheme { content() }
        }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun `found on your wi-fi - on the left with its address, focused first, one press fills it in`() {
        val chosen = mutableListOf<DiscoveredServer>()
        show { SignInScreen(waiting.copy(found = listOf(livingRoom)), null, false, null, {}, {}, {}, {}, {}, onFound = { chosen += it }) }
        compose.onNodeWithTag("found-a1").assertIsFocused()
        compose.onNodeWithTag("found-a1-address", useUnmergedTree = true).assertTextEquals("192.168.178.20:8096")
        // The QR code keeps its place from design 01, found servers or not.
        compose.onNodeWithTag("qr").assertTopPositionInRootIsEqualTo(128.dp)
        shot("20-setup-found-en")
        press(Key.DirectionDown)
        compose.onNodeWithTag("use-remote").assertIsFocused()
        press(Key.DirectionRight) // I have an invitation
        press(Key.DirectionRight) // Advanced
        compose.onNodeWithTag("advanced").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag("found-a1").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf(livingRoom), chosen)
    }

    @Test
    fun `the address shown is the one that will be used`() {
        assertEquals("192.168.178.20:8096", displayAddress(ServerAddress.parse("http://192.168.178.20:8096")!!))
        assertEquals("https://media.example.com/jellyfin", displayAddress(ServerAddress.parse("https://media.example.com/jellyfin")!!))
        assertEquals("media.example.com", displayAddress(ServerAddress.parse("http://media.example.com")!!))
    }

    @Test
    fun `found on your wi-fi - two servers, german`() {
        show("de") { SignInScreen(waiting.copy(found = listOf(livingRoom, cellar)), null, false, null, {}, {}, {}, {}, {}) }
        compose.onNodeWithTag("found-a1").assertExists()
        compose.onNodeWithTag("found-b2").assertExists()
        shot("20-setup-found-two-de")
    }

    @Test
    fun `found servers disappear once a server is being checked`() {
        show { SignInScreen(waiting.copy(found = listOf(livingRoom), flow = SignInState(phase = SignInState.Phase.CHECKING_SERVER)), null, false, null, {}, {}, {}, {}, {}) }
        compose.onNodeWithTag("found-a1").assertDoesNotExist()
    }

    private val home = ServerConfig(ServerAddress.parse("https://jellyfin.example.com")!!, name = "Home", version = "12.4.0", id = "home", key = "kh")
    private val friend = ServerConfig(ServerAddress.parse("https://films.example.org")!!, name = "Grandma's films", version = "12.3.1", id = "friend", key = "kf")
    private val people = listOf(
        PickerEntry(Profile("a", "home", "Sam", colorIndex = 0), "Home"),
        PickerEntry(Profile("b", "home", "Mia", colorIndex = 1), null),
        PickerEntry(Profile("c", "friend", "Grandma", colorIndex = 2, pin = PinHasher.hash("1234")), "Grandma's films"),
    )

    @Test
    fun `picker with two servers - the server's name over its first tile, focus moves across groups`() {
        show {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors.Background)) {
                ProfilesScreen(people, emptyMap(), "a", { null }, ImageLoader(LocalContext.current), {}, {}, {}, {}, {})
            }
        }
        compose.onNodeWithTag("profile-Sam").assertIsFocused()
        compose.onNodeWithTag("group-Home").assertExists()
        compose.onNodeWithTag("group-Grandma's films").assertExists()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.onNodeWithTag("profile-Grandma").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("profile-new").assertIsFocused()
        press(Key.DirectionLeft)
        shot("21-profiles-two-servers-en")
    }

    private fun actions(log: MutableList<String> = mutableListOf()) = ServerActions(
        rename = { log += "rename ${it.key}" },
        move = { s, by -> log += "move ${s.key} $by" },
        remove = { log += "remove ${it.key}" },
        add = { log += "add" },
        diagnostics = { log += "diagnostics" },
        changeDevice = { log += "device" },
    )

    @Test
    fun `servers and profiles - focus walks every line, remove needs a second OK`() {
        val log = mutableListOf<String>()
        show { ServersScreen(listOf(home, friend), home, mapOf("kh" to 2, "kf" to 1), DeviceSettings(), actions(log), onBack = {}) }
        compose.onNodeWithTag("server-rename-kh").assertIsFocused()
        shot("22-servers-en")
        press(Key.DirectionDown)
        compose.onNodeWithTag("server-down-kh").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        compose.onNodeWithTag("server-remove-kh").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("move kh 1"), log)
        compose.onNodeWithText("Press OK again to remove it").assertExists()
        press(Key.DirectionCenter)
        assertEquals(listOf("move kh 1", "remove kh"), log)
        repeat(4) { press(Key.DirectionDown) }
        compose.onNodeWithTag("servers-add").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals("add", log.last())
    }

    @Test
    fun `servers and profiles - german, one server`() {
        show("de") { ServersScreen(listOf(home), home, mapOf("kh" to 2), DeviceSettings(), actions(), onBack = {}) }
        compose.onNodeWithTag("server-up-kh").assertDoesNotExist()
        compose.onNodeWithTag("server-down-kh").assertDoesNotExist()
        shot("22-servers-one-de")
    }

    @Test
    fun `new profile - which server`() {
        val chosen = mutableListOf<String>()
        show { ChooseServerScreen(listOf(home, friend), onChoose = { chosen += it.key }, onAddServer = { chosen += "add" }, onBack = {}) }
        compose.onNodeWithTag("choose-kh").assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("kf"), chosen)
        shot("23-choose-server-en")
    }

    @Test
    fun `rename a server`() {
        show("de") { RenameServerScreen(friend.copy(label = "Oma"), onSave = {}, onBack = {}) }
        compose.onNodeWithTag("server-name").assertIsFocused()
        shot("24-rename-server-de")
    }

    @Test
    fun `add a server - like the setup, with cancel`() {
        var cancelled = false
        show { SignInScreen(waiting, null, false, null, {}, {}, {}, {}, onLater = { cancelled = true }, addingServer = true) }
        compose.onNodeWithText("Add a server").assertExists()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.onNodeWithTag("cancel").assertIsFocused()
        press(Key.DirectionCenter)
        assertTrue(cancelled)
        shot("25-add-server-en")
    }

    @Test
    fun `server status - name, last online, try again and wake`() {
        var retried = 0
        var woken = 0
        val now = 1_700_000_000_000
        show {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors.Background)) {
                ServerStatusBar("Home", now - 5 * 60_000, canWake = true, onRetry = { retried++ }, onWake = { woken++; true }, clock = { now }, modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = 24.dp))
                FoyarrButton("Row above", {}, androidx.compose.ui.Modifier.testTag("above").padding(48.dp))
            }
        }
        compose.onNodeWithTag("server-status-text").assertTextContains("Home is not reachable, last online 5 minutes ago.")
        shot("26-server-status-en")
        compose.onNodeWithTag("above").requestFocus()
        press(Key.DirectionDown)
        compose.onNodeWithTag("server-retry").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, retried)
        press(Key.DirectionRight)
        compose.onNodeWithTag("server-wake").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, woken)
        compose.onNodeWithTag("server-status-text").assertTextContains("Wake-up sent to Home", substring = true)
    }

    @Test
    fun `server status - german, never online in this run, no wake address`() {
        show("de") {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors.Background)) {
                ServerStatusBar("Oma", 0, canWake = false, onRetry = {}, onWake = { false }, modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = 24.dp))
            }
        }
        compose.onNodeWithTag("server-status-text").assertTextContains("Oma ist nicht erreichbar.")
        compose.onNodeWithTag("server-wake").assertDoesNotExist()
        shot("26-server-status-de")
    }

    @Test
    fun `wake-on-lan address - checked, written the usual way, empty removes it`() {
        val saved = mutableListOf<String?>()
        show { WakeMacScreen("Home", null, onSave = { saved += it }, onBack = {}) }
        compose.onNodeWithTag("wake-mac").assertIsFocused()
        compose.onNodeWithTag("wake-mac").performTextInput("00-11-22-aa-bb")
        compose.onNodeWithTag("wake-mac-save").performClick()
        compose.onNodeWithTag("wake-mac-invalid").assertExists()
        shot("27-wake-mac-invalid-en")
        compose.onNodeWithTag("wake-mac").performTextInput("-cc")
        compose.onNodeWithTag("wake-mac-save").performClick()
        compose.onNodeWithTag("wake-mac").performTextClearance()
        compose.onNodeWithTag("wake-mac-save").performClick()
        assertEquals(listOf("00:11:22:AA:BB:CC", null), saved)
    }

    @Test
    fun `address entry explains discovery and docker`() {
        show { AddressScreen(error = false, onContinue = {}, onBack = {}) }
        compose.onNodeWithTag("discovery-help").assertExists()
    }

    @Test
    fun `setup offers an invitation between the remote and advanced`() {
        var opened = 0
        show { SignInScreen(waiting, null, false, null, {}, {}, {}, {}, {}, onInvitation = { opened++ }) }
        compose.onNodeWithTag("use-remote").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("invitation").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, opened)
        press(Key.DirectionRight)
        compose.onNodeWithTag("advanced").assertIsFocused()
        shot("28-setup-invitation-en")
    }

    @Test
    fun `invitation entry - takes the link, an ended invitation is explained`() {
        val entered = mutableListOf<String>()
        show { AddressScreen(error = false, onContinue = { entered += it }, onBack = {}, invitation = true, problem = "This invitation ended on 8 March 2026. Ask for a new one.") }
        compose.onNodeWithTag("address-error").assertExists()
        shot("29-invitation-expired-en")
    }

    @Test
    fun `invitation entry - german`() {
        show("de") { AddressScreen(error = false, onContinue = {}, onBack = {}, invitation = true) }
        compose.onNodeWithTag("address-error").assertDoesNotExist()
        shot("29-invitation-de")
    }

    @Test
    fun `invite someone - qr code, validity steps through 7, 30, no end and 1 day`() {
        show { InviteScreen(home, onBack = {}, today = java.time.LocalDate.of(2026, 3, 1)) }
        compose.onNodeWithTag("invite-validity").assertIsFocused()
        compose.onNodeWithTag("invite-valid").assertTextContains("March 8, 2026", substring = true)
        compose.onNodeWithTag("invite-warning-home_only").assertDoesNotExist()
        shot("30-invite-en")
        press(Key.DirectionCenter)
        compose.onNodeWithTag("invite-valid").assertTextContains("March 31, 2026", substring = true)
        press(Key.DirectionCenter)
        compose.onNodeWithTag("invite-valid").assertTextContains("without an end", substring = true)
        press(Key.DirectionCenter)
        compose.onNodeWithTag("invite-valid").assertTextContains("March 2, 2026", substring = true)
    }

    @Test
    fun `invite someone - german, home-only address and extra headers are warned about`() {
        val local = home.copy(
            address = ServerAddress.parse("http://192.168.178.20:8096")!!,
            customHeaders = listOf(io.github.blackrelaxoo.foyarr.core.network.CustomHeader("X-Example", "value")),
        )
        show("de") { InviteScreen(local, onBack = {}, today = java.time.LocalDate.of(2026, 3, 1)) }
        compose.onNodeWithTag("invite-warning-home_only").assertExists()
        compose.onNodeWithTag("invite-warning-extra_headers").assertExists()
        shot("30-invite-warnings-de")
    }

    @Test
    fun `invitation link from a saved server carries the proxy and the end date, nothing else`() {
        val cf = home.copy(proxy = "CLOUDFLARE_ACCESS", customHeaders = listOf(io.github.blackrelaxoo.foyarr.core.network.CustomHeader("CF-Access-Client-Secret", "s3cret")))
        val link = io.github.blackrelaxoo.foyarr.core.auth.invite.InvitationLink.create(INVITE_PAGE, invitationFor(cf, 7, java.time.LocalDate.of(2026, 3, 1)))
        assertEquals("https://blackrelaxoo.github.io/foyarr/invite/#v=1&s=https%3A%2F%2Fjellyfin.example.com&n=Home&p=cf&e=2026-03-08", link)
        assertTrue("s3cret" !in link)
    }

    @Test
    fun `home-only addresses`() {
        listOf("192.168.1.5", "10.0.0.2", "172.16.4.1", "100.101.102.103", "fd12::1", "[fe80::1]", "127.0.0.1", "nas", "jellyfin.local", "media.home.arpa", "box.lan")
            .forEach { assertTrue(it, isHomeOnly(it)) }
        listOf("jellyfin.example.com", "93.184.215.14", "2606:4700::1", "100.200.1.1")
            .forEach { assertTrue(it, !isHomeOnly(it)) }
    }
}
