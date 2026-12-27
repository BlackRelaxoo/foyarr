package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInState
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.library.LastWatched
import io.github.blackrelaxoo.foyarr.core.data.profiles.PinCheck
import io.github.blackrelaxoo.foyarr.core.data.profiles.PinHash
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.profiles.ProfileSignIn
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerInfo
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.profiles.DiagnosticsScreen
import io.github.blackrelaxoo.foyarr.profiles.PinScreen
import io.github.blackrelaxoo.foyarr.profiles.ProfileMenuScreen
import io.github.blackrelaxoo.foyarr.profiles.PickerEntry
import io.github.blackrelaxoo.foyarr.profiles.ProfilesScreen
import io.github.blackrelaxoo.foyarr.signin.SignInScreen
import io.github.blackrelaxoo.foyarr.signin.SignInUiState
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phase 2 screens and the film grid: D-pad focus, OK and long OK, screenshots in English and German. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class ProfileScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val pin = PinHash("c2FsdA==", "aGFzaA==", 1)
    private val people = listOf(
        Profile("f", "s", "Sam", colorIndex = 0, lastUsedAt = 5),
        Profile("l", "s", "Lea", colorIndex = 1),
        Profile("j", "s", "Jonas", colorIndex = 2, pin = pin),
        Profile("m", "s", "Mama", colorIndex = 3),
        Profile("k", "s", "Kinder", colorIndex = 4),
    )
    private val backdropUrl = "https://jellyfin.example.com/Items/1/Images/Backdrop/0".toHttpUrl()
    private val last = mapOf("f" to LastWatched("1", "Perihel", 63 * 60_000L, backdropUrl), "l" to null)

    private fun show(lang: String = "en", content: @Composable () -> Unit) {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            FoyarrTheme { Box(Modifier.fillMaxSize().background(FoyarrColors.Background)) { content() } }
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

    @Composable
    private fun loader() = ImageLoader(LocalContext.current)

    @Composable
    private fun Picker(onChoose: (Profile) -> Unit = {}, onOptions: (Profile) -> Unit = {}, onAdd: () -> Unit = {}, onBackdrop: (HttpUrl?) -> Unit = {}) =
        ProfilesScreen(people.map { PickerEntry(it, null) }, last, "f", { ServerAddress.parse("https://jellyfin.example.com") }, loader(), onChoose, onOptions, onAdd, {}, onBackdrop)

    @Test
    fun `profiles - last used focused, last watched shown, locked profile shows nothing of it`() {
        var backdrop: HttpUrl? = null
        show("de") { Picker(onBackdrop = { backdrop = it }) }
        compose.onNodeWithTag("profile-Sam").assertIsFocused()
        compose.onNodeWithTag("header-subtitle").assertTextEquals("Zuletzt Perihel, noch 1 Std. 3 Min.")
        compose.mainClock.advanceTimeBy(500)
        assertEquals(backdropUrl, backdrop)
        shot("04-profiles-de")

        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.onNodeWithTag("profile-Jonas").assertIsFocused()
        compose.onNodeWithTag("header-title").assertTextEquals("Jonas")
        compose.onNodeWithTag("header-subtitle").assertTextEquals("Mit PIN geschützt")
        compose.mainClock.advanceTimeBy(500)
        assertNull(backdrop)
        compose.onAllNodesWithTag("lock").fetchSemanticsNodes().let { assertEquals(1, it.size) }
        shot("05-profile-locked-de")
    }

    @Test
    fun `profiles - holding OK opens the options and releasing OK there does nothing`() {
        val calls = mutableListOf<String>()
        show {
            var options by remember { mutableStateOf<Profile?>(null) }
            val chosen = options
            if (chosen == null) {
                Picker(onChoose = { calls += "choose ${it.name}" }, onOptions = { calls += "options ${it.name}"; options = it })
            } else {
                ProfileMenuScreen(chosen, { calls += "set pin" }, { calls += "remove pin" }, { calls += "remove" }, { calls += "diagnostics" }, { options = null })
            }
        }
        compose.onNodeWithTag("profile-Sam").assertIsFocused()
        compose.holdOk()
        assertEquals(listOf("options Sam"), calls)
        compose.onNodeWithTag("menu-pin").assertIsFocused()
        // The other options are reachable and a fresh OK works.
        press(Key.DirectionRight)
        compose.onNodeWithTag("menu-remove").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("options Sam", "diagnostics"), calls)
    }

    @Test
    fun `profiles - english, OK chooses, menu key opens options, new profile tile at the end`() {
        var chosen: Profile? = null
        var options: Profile? = null
        var added = false
        show { Picker(onChoose = { chosen = it }, onOptions = { options = it }, onAdd = { added = true }) }
        shot("04-profiles-en")
        press(Key.DirectionCenter)
        assertEquals("Sam", chosen?.name)
        press(Key.DirectionRight)
        press(Key.Menu)
        assertEquals("Lea", options?.name)
        repeat(6) { press(Key.DirectionRight) }
        compose.onNodeWithTag("profile-new").assertIsFocused()
        compose.onNodeWithTag("header-title").assertTextEquals("New profile")
        press(Key.DirectionRight)
        compose.onNodeWithTag("profile-new").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(true, added)
    }

    @Test
    fun `profiles - holding OK opens options instead of choosing`() {
        var chosen: Profile? = null
        var options: Profile? = null
        show { Picker(onChoose = { chosen = it }, onOptions = { options = it }) }
        compose.onRoot().performKeyInput {
            keyDown(Key.DirectionCenter)
            advanceEventTime(1_200)
            keyUp(Key.DirectionCenter)
        }
        compose.waitForIdle()
        assertEquals("Sam", options?.name)
        assertNull(chosen)
    }

    @Test
    fun `pin - keys and number keys fill the dots, wrong pin says so, back deletes`() {
        val tried = mutableListOf<String>()
        var unlocked = false
        show("de") {
            PinScreen(people[2], choosing = false, check = { tried += it; if (it == "2468") PinCheck.Right else PinCheck.Wrong(3, 0) }, onUnlocked = { unlocked = true }, onChosen = {}, onBack = {})
        }
        compose.onNodeWithTag("key-0").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter) // 1
        press(Key.Two)
        assertEquals(2, compose.onAllNodesWithTag("dot-filled").fetchSemanticsNodes().size)
        shot("06-pin-de")
        press(Key.Three)
        press(Key.Four)
        // The PIN is checked off the main thread; wait for the answer instead of racing it.
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("pin-message").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("1234"), tried)
        compose.onNodeWithTag("pin-message").assertTextEquals("Falsche PIN. Noch 3 Versuche, dann eine kurze Pause.")
        assertEquals(0, compose.onAllNodesWithTag("dot-filled").fetchSemanticsNodes().size)
        listOf(Key.Two, Key.Four, Key.Six, Key.Eight).forEach(::press)
        compose.idleUntil { unlocked }
    }

    @Test
    fun `pin - locked out shows the wait`() {
        show { PinScreen(people[2], choosing = false, check = { PinCheck.LockedOut(30_000) }, onUnlocked = {}, onChosen = {}, onBack = {}) }
        listOf(Key.One, Key.One, Key.One, Key.One).forEach(::press)
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("pin-message").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("pin-message").assertTextEquals("Too many tries. Try again in 30 s.")
        shot("06-pin-locked-en")
    }

    @Test
    fun `pin - choosing asks twice and refuses different pins`() {
        var chosen: String? = null
        show { PinScreen(people[1], choosing = true, check = { error("not used") }, onUnlocked = {}, onChosen = { chosen = it }, onBack = {}) }
        listOf(Key.One, Key.Two, Key.Three, Key.Four).forEach(::press)
        listOf(Key.One, Key.Two, Key.Three, Key.Five).forEach(::press)
        compose.onNodeWithTag("pin-message").assertTextEquals("The two PINs differ. Start again.")
        assertNull(chosen)
        listOf(Key.Five, Key.Five, Key.Five, Key.Five, Key.Five, Key.Five, Key.Five, Key.Five).forEach(::press)
        assertEquals("5555", chosen)
    }

    @Test
    fun `menu - focus starts on the pin option, remove asks once more`() {
        var removed = false
        show { ProfileMenuScreen(people[2], {}, {}, { removed = true }, {}, {}) }
        compose.onNodeWithTag("menu-pin").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("menu-remove-pin").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("menu-remove").assertIsFocused()
        shot("07-profile-menu-en")
        press(Key.DirectionCenter)
        compose.onNodeWithTag("remove-cancel").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(true, removed)
    }

    @Test
    fun `menu - german`() {
        show("de") { ProfileMenuScreen(people[1], {}, {}, {}, {}, {}) }
        shot("07-profile-menu-de")
    }

    @Test
    fun `diagnostics - no server address, errors from the redacted log`() {
        AppLog.clear()
        AppLog.registerSecret("jellyfin.example.com")
        AppLog.w("Library", "Request to jellyfin.example.com failed")
        val server = ServerConfig(ServerAddress.parse("https://jellyfin.example.com")!!, name = "Home", version = "12.4.0", proxy = "CLOUDFLARE_ACCESS")
        var removed = 0
        var reset = 0
        show { DiagnosticsScreen(server, { removed++ }, {}, onReset = { reset++ }) }
        compose.onNodeWithTag("diag-back").assertIsFocused()
        compose.onNodeWithTag("diag-error").assertTextContains("Library: Request to <redacted> failed", substring = true)
        press(Key.DirectionRight)
        compose.onNodeWithTag("diag-remove-server").assertIsFocused()
        shot("08-diagnostics-en")
        // Removing and resetting each ask for a second OK on the same button.
        press(Key.DirectionCenter)
        assertEquals(0, removed)
        compose.onNodeWithTag("diag-remove-server").assertTextContains("Press OK again", substring = true)
        press(Key.DirectionCenter)
        assertEquals(1, removed)
        press(Key.DirectionRight)
        compose.onNodeWithTag("diag-reset").assertIsFocused().assertTextContains("Reset app")
        press(Key.DirectionCenter)
        assertEquals(0, reset)
        compose.onNodeWithTag("diag-explain").assertTextContains("like a fresh install", substring = true)
        shot("66-diagnostics-reset-en")
        press(Key.DirectionCenter)
        assertEquals(1, reset)
    }

    @Test
    fun `diagnostics - german, reset asks once more`() {
        val server = ServerConfig(ServerAddress.parse("https://jellyfin.example.com")!!, name = "Home", version = "12.4.0")
        show("de") { DiagnosticsScreen(server, {}, {}, onReset = {}) }
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onNodeWithTag("diag-reset").assertTextContains("Noch mal OK", substring = true)
        shot("66-diagnostics-reset-de")
    }

    @Test
    fun `menu - remove server asks once more, with what it deletes`() {
        var removed = false
        show { ProfileMenuScreen(people[1], {}, {}, {}, {}, {}, serverName = "Home", serverProfiles = 3, onRemoveServer = { removed = true }) }
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.onNodeWithTag("menu-remove-server").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag("remove-cancel").assertIsFocused()
        compose.onNodeWithTag("remove-text").assertTextContains("Signs out 3 profiles here and on the server", substring = true)
        shot("67-remove-server-en")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(true, removed)
    }

    @Test
    fun `menu - remove server, german`() {
        show("de") { ProfileMenuScreen(people[1], {}, {}, {}, {}, {}, serverName = "Zuhause", serverProfiles = 1) }
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onNodeWithTag("remove-text").assertTextContains("Meldet 1 Profil hier und am Server ab", substring = true)
        shot("67-remove-server-de")
    }

    @Test
    fun `add profile - phone asked for the jellyfin sign-in`() {
        val state = SignInUiState(
            lanAddress = "192.168.178.40:8099", code = "K7M4QX",
            flow = SignInState(phase = SignInState.Phase.SIGNED_IN, phoneConnected = true, server = ServerInfo("id", "Home", "12.4.0")),
            profile = ProfileSignIn.State.WaitingForPhone(),
        )
        show("de") { SignInScreen(state, null, false, null, {}, {}, {}, {}, {}, addingProfile = true) }
        compose.onNodeWithTag("use-remote").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("cancel").assertIsFocused()
        compose.onNodeWithTag("status").assertExists()
        shot("09-add-profile-de")
    }

    @Test
    fun `add profile - enter with the remote opens the jellyfin sign-in on the TV`() {
        val calls = mutableListOf<String>()
        val signIn = mutableStateOf(
            SignInUiState(
                lanAddress = "192.168.178.40:8099", code = "K7M4QX",
                flow = SignInState(phase = SignInState.Phase.SIGNED_IN, server = ServerInfo("id", "Home", "12.4.0")),
                profile = ProfileSignIn.State.WaitingForPhone(quickConnect = true),
            ),
        )
        show {
            SignInScreen(
                signIn.value, null, false, null,
                onUseRemote = { signIn.value = signIn.value.copy(enteringLogin = true) },
                onAddress = {}, onRestart = {}, onAdvanced = {}, onLater = {},
                addingProfile = true,
                onSignIn = { user, password -> calls += "sign in $user/$password" },
                onQuickConnect = { calls += "quick connect" },
                onCloseLogin = { signIn.value = signIn.value.copy(enteringLogin = false) },
            )
        }
        press(Key.DirectionCenter)
        compose.onNodeWithTag("login-user").assertIsFocused()
        compose.onNodeWithTag("login-user").performTextInput("alex")
        compose.onNodeWithTag("login-password").performTextInput("secret")
        compose.onNodeWithTag("login-sign-in").performClick()
        assertEquals(listOf("sign in alex/secret"), calls)

        signIn.value = signIn.value.copy(profile = ProfileSignIn.State.WaitingForPhone(error = "jellyfin_login", quickConnect = true))
        compose.onNodeWithText("User name or password is wrong.").assertExists()
        compose.onNodeWithTag("login-quick-connect").performClick()
        signIn.value = signIn.value.copy(profile = ProfileSignIn.State.QuickConnect("123456"))
        compose.onNodeWithText("Quick Connect code: 123456", substring = true).assertExists()
        assertEquals(listOf("sign in alex/secret", "quick connect"), calls)
        shot("09b-add-profile-remote-en")

        compose.pressBack()
        compose.onNodeWithTag("use-remote").assertExists()
    }

    @Test
    fun `add profile - jellyfin sign-in with the remote in German`() {
        val state = SignInUiState(
            flow = SignInState(phase = SignInState.Phase.SIGNED_IN, server = ServerInfo("id", "Home", "12.4.0")),
            profile = ProfileSignIn.State.WaitingForPhone(quickConnect = true),
            enteringLogin = true,
        )
        show("de") { SignInScreen(state, null, false, null, {}, {}, {}, {}, {}, addingProfile = true) }
        compose.onNodeWithTag("login-user").assertIsFocused()
        shot("09c-add-profile-remote-de")
    }
}
