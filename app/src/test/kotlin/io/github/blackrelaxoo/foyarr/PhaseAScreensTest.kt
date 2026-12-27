package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.data.profiles.PinCheck
import io.github.blackrelaxoo.foyarr.core.data.profiles.PinHash
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.profiles.ForgotPinScreen
import io.github.blackrelaxoo.foyarr.profiles.PinResetResult
import io.github.blackrelaxoo.foyarr.profiles.PinScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phase A screens: "Forgot PIN" and "Start over". */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class PhaseAScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val locked = Profile("j", "s", "Jonas", colorIndex = 2, pin = PinHash("c2FsdA==", "aGFzaA==", 1))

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

    @Test
    fun `PIN pad - Down reaches Forgot PIN, OK opens it`() {
        var forgot = 0
        show("de") { PinScreen(locked, choosing = false, check = { PinCheck.Right }, onUnlocked = {}, onChosen = {}, onBack = {}, onForgot = { forgot++ }) }
        compose.onNodeWithTag("key-0").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("pin-forgot").assertIsFocused()
        shot("A1-pin-forgot-de")
        press(Key.DirectionCenter)
        assertEquals(1, forgot)
        press(Key.DirectionUp)
        compose.onNodeWithTag("key-0").assertIsFocused()
    }

    @Test
    fun `choosing a new PIN offers no Forgot PIN`() {
        show { PinScreen(locked, choosing = true, check = { PinCheck.Right }, onUnlocked = {}, onChosen = {}, onBack = {}, onForgot = {}) }
        compose.onNodeWithTag("pin-forgot").assertDoesNotExist()
    }

    @Test
    fun `Forgot PIN - a wrong password says so, the right one continues`() {
        val tried = mutableListOf<String>()
        var done = 0
        show("de") {
            ForgotPinScreen(
                locked,
                reset = { password -> tried += password; if (password == "secret") PinResetResult.DONE else PinResetResult.WRONG_PASSWORD },
                onDone = { done++ },
                onBack = {},
            )
        }
        compose.onNodeWithTag("forgot-password").assertIsFocused()
        compose.onNodeWithTag("forgot-password").performTextInput("wrong")
        press(Key.DirectionDown)
        compose.onNodeWithTag("forgot-continue").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag("forgot-message").assertTextEquals("Das Passwort stimmt nicht.")
        shot("A1-forgot-pin-wrong-de")
        assertEquals(0, done)

        press(Key.DirectionUp)
        compose.onNodeWithTag("forgot-password").performTextInput("secret")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("wrong", "secret"), tried)
        assertEquals(1, done)
    }
}
