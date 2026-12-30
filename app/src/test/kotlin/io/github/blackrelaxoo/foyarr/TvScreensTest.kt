package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.ProxyLogin
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.StepTwoHint
import io.github.blackrelaxoo.foyarr.core.auth.proxylogin.UnsupportedReason
import io.github.blackrelaxoo.foyarr.core.auth.signin.Problem
import io.github.blackrelaxoo.foyarr.core.auth.signin.SignInState
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.network.CustomHeader
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerInfo
import io.github.blackrelaxoo.foyarr.core.network.UnreachableReason
import io.github.blackrelaxoo.foyarr.signin.AddressScreen
import io.github.blackrelaxoo.foyarr.signin.AdvancedOptionsScreen
import io.github.blackrelaxoo.foyarr.signin.ResumeHint
import io.github.blackrelaxoo.foyarr.signin.SignInScreen
import io.github.blackrelaxoo.foyarr.signin.SignInUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every TV screen at 1080p (960x540 dp), English and German: screenshots for comparison with
 * docs/design, and D-pad focus. Runs on the JVM with Robolectric, not on a TV.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class TvScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val waiting = SignInUiState(lanAddress = "192.168.178.40:8099", code = "K7M4QX")

    private fun show(lang: String = "en", content: @Composable () -> Unit) {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        compose.setContent {
            // A TV with a remote is never in touch mode; Robolectric starts in it.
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

    @Composable
    private fun Setup(state: SignInUiState, expired: Boolean = false, resume: ResumeHint? = null) =
        SignInScreen(state, null, expired, resume, {}, {}, {}, {}, {})

    @Test
    fun `setup - english and german, remote button focused first, right moves to invitation and advanced`() {
        show { Setup(waiting) }
        compose.onNodeWithTag("use-remote").assertIsFocused()
        compose.onNodeWithTag("qr").assertExists()
        compose.onNodeWithTag("focus-frame").assertExists()
        shot("01-setup-en")
        press(Key.DirectionRight)
        compose.onNodeWithTag("invitation").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("advanced").assertIsFocused()
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        compose.onNodeWithTag("use-remote").assertIsFocused()
        // Up and down have nowhere to go; focus must stay on a button.
        press(Key.DirectionUp)
        compose.onNodeWithTag("use-remote").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("use-remote").assertIsFocused()
    }

    // --- NetBird (milestone 6) --------------------------------------------------------------------

    private val behindNetBird = SignInState(proxyKind = ProxyLogin.Kind.NETBIRD)

    @Test
    fun `NetBird ends every sign-in after a day - said there, with the way to a header`() {
        var advanced = 0
        show { SignInScreen(waiting.copy(flow = behindNetBird), null, true, ResumeHint("Sandmeer", "1:09:12"), {}, {}, {}, { advanced++ }, {}) }
        compose.onNodeWithTag("expired-netbird").assertExists()
        shot("03-expired-netbird-en")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(1, advanced)
    }

    @Test
    fun `other proxies - signing in once more stays as it was`() {
        show { Setup(waiting.copy(flow = SignInState(proxyKind = ProxyLogin.Kind.CLOUDFLARE_ACCESS)), expired = true) }
        compose.onNodeWithTag("expired-netbird").assertDoesNotExist()
        compose.onNodeWithTag("advanced").assertDoesNotExist()
    }

    @Test
    fun `NetBird - what the phone asks for and every problem fits on the screen, german`() {
        var state by mutableStateOf(waiting.copy(flow = behindNetBird.copy(stepTwoHint = StepTwoHint.PIN)))
        var expired by mutableStateOf(false)
        show("de") { Setup(state, expired) }
        shot("01-setup-netbird-pin-de")
        val height = compose.onRoot().fetchSemanticsNode().boundsInRoot.bottom
        for (again in listOf(false, true)) {
            expired = again
            for (reason in UnsupportedReason.entries.filter { it.name.startsWith("NETBIRD") }) {
                state = waiting.copy(flow = behindNetBird.copy(phase = SignInState.Phase.PROBLEM, problem = Problem.Unsupported(reason)))
                compose.waitForIdle()
                val status = compose.onNodeWithTag("status").fetchSemanticsNode().boundsInRoot
                val button = compose.onNodeWithTag("advanced").fetchSemanticsNode().boundsInRoot
                assertTrue("$reason runs into the buttons", status.top >= button.bottom)
                assertTrue("$reason ends below the screen", status.bottom <= height - 40)
                if (reason == UnsupportedReason.NETBIRD_AUTHORIZATION) shot(if (again) "03-expired-netbird-problem-de" else "01-setup-netbird-problem-de")
            }
        }
    }

    @Test
    fun `advanced - the preset for NetBird, and Authorization is refused with the reason`() {
        val saved = mutableListOf<ServerConfig>()
        show("de") { AdvancedOptionsScreen(ServerConfig(ServerAddress.parse("https://media.example.com")!!), onSave = { saved += it }, onCancel = {}) }
        compose.onNodeWithTag("preset-netbird").performClick()
        compose.onNodeWithTag("advanced-netbird").assertExists()
        compose.onNodeWithTag("header-1-value").performTextInput("a-long-value")
        shot("04-advanced-netbird-de")
        compose.onNodeWithTag("header-1-name").performTextClearance()
        compose.onNodeWithTag("header-1-name").performTextInput("authorization")
        compose.onNodeWithTag("advanced-save").performClick()
        compose.onNodeWithTag("advanced-refused").assertExists()
        assertTrue(saved.isEmpty())
        compose.onNodeWithTag("header-1-name").performTextClearance()
        compose.onNodeWithTag("header-1-name").performTextInput("X-Foyarr-Token")
        compose.onNodeWithTag("advanced-refused").assertDoesNotExist()
        compose.onNodeWithTag("advanced-save").performClick()
        assertEquals(listOf(CustomHeader("X-Foyarr-Token", "a-long-value")), saved.single().customHeaders)
    }

    @Test
    fun `setup - german`() {
        show("de") { Setup(waiting) }
        shot("01-setup-de")
    }

    @Test
    fun `setup - phone connected, other proxy asks for user and password`() {
        show { Setup(waiting.copy(flow = SignInState(phoneConnected = true, phase = SignInState.Phase.PROXY_SIGN_IN, stepTwoHint = StepTwoHint.CREDENTIALS))) }
        shot("01-setup-signing-in-credentials-en")
    }

    @Test
    fun `setup - problem moves focus to try again`() {
        var state by mutableStateOf(waiting)
        show("de") { Setup(state) }
        compose.onNodeWithTag("use-remote").assertIsFocused()
        state = waiting.copy(flow = SignInState(phase = SignInState.Phase.PROBLEM, problem = Problem.Unreachable(UnreachableReason.HOST_NOT_FOUND)))
        compose.waitForIdle()
        compose.onNodeWithTag("try-again").assertIsFocused()
        shot("01-setup-problem-de")
    }

    @Test
    fun `setup - no network`() {
        show { Setup(SignInUiState(code = "K7M4QX", noNetwork = true)) }
        shot("01-setup-no-network-en")
    }

    @Test
    fun `sign in once more - english and german, later is reachable`() {
        show { Setup(waiting, expired = true, resume = ResumeHint("Sandmeer", "1:09:12")) }
        compose.onNodeWithTag("use-remote").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("later").assertIsFocused()
        shot("03-expired-en")
    }

    @Test
    fun `sign in once more - german`() {
        show("de") { Setup(waiting, expired = true, resume = ResumeHint("Sandmeer", "1:09:12")) }
        shot("03-expired-de")
    }

    @Test
    fun `address with the remote - field focused, down reaches continue`() {
        show { AddressScreen(error = false, onContinue = {}, onBack = {}) }
        compose.onNodeWithTag("address").assertIsFocused()
        shot("10-address-en")
        press(Key.DirectionDown)
        compose.onNodeWithTag("address-continue").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag("address").assertIsFocused()
    }

    @Test
    fun `address with the remote - german with error`() {
        show("de") { AddressScreen(error = true, onContinue = {}, onBack = {}) }
        compose.onNodeWithTag("address-error").assertExists()
        shot("10-address-error-de")
    }

    @Test
    fun `advanced options - presets fill the header names`() {
        show { AdvancedOptionsScreen(current = null, onSave = {}, onCancel = {}) }
        compose.onNodeWithTag("advanced-address").assertIsFocused()
        shot("11-advanced-en")
        press(Key.DirectionDown)
        compose.onNodeWithTag("preset-none").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag("preset-pangolin").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag("header-1-name").assertTextContains("P-Access-Token-Id")
        compose.onNodeWithTag("header-2-name").assertTextContains("P-Access-Token")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onNodeWithTag("header-1-name").assertTextContains("CF-Access-Client-Id")
        compose.onNodeWithTag("header-2-name").assertTextContains("CF-Access-Client-Secret")
        // Down through both header rows to the save button, never losing focus.
        repeat(3) { press(Key.DirectionDown) }
        compose.onNodeWithTag("advanced-save").assertIsFocused()
    }

    @Test
    fun `advanced options - german, filled in`() {
        val config = ServerConfig(ServerAddress.parse("https://jellyfin.example.com")!!, listOf(CustomHeader("CF-Access-Client-Id", "abc.access"), CustomHeader("CF-Access-Client-Secret", "0123456789abcdef")))
        show("de") { AdvancedOptionsScreen(current = config, onSave = {}, onCancel = {}) }
        shot("11-advanced-de")
    }

    @Test
    fun `ok on the remote presses the focused button`() {
        var pressed = 0
        show { SignInScreen(waiting, null, false, null, onUseRemote = { pressed++ }, {}, {}, {}, {}) }
        press(Key.DirectionCenter)
        assertEquals(1, pressed)
    }

    @Test
    fun `signed in status`() {
        show { Setup(waiting.copy(flow = SignInState(phase = SignInState.Phase.SIGNED_IN, server = ServerInfo("id", "Living room", "12.4.0")))) }
        compose.onNodeWithTag("signed-in-check", useUnmergedTree = true).assertExists()
        shot("01-setup-signed-in-en")
    }
}
