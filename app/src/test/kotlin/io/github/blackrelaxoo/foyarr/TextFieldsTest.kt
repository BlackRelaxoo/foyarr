package io.github.blackrelaxoo.foyarr

import android.app.Application
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.common.NewPlaylistScreen
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.profiles.PinResetResult
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrCheck
import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrConfig
import io.github.blackrelaxoo.foyarr.core.network.CustomHeader
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.designsystem.PhoneText
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.profiles.ForgotPinScreen
import io.github.blackrelaxoo.foyarr.profiles.RenameServerScreen
import io.github.blackrelaxoo.foyarr.settings.SeerrScreen
import io.github.blackrelaxoo.foyarr.settings.WakeMacScreen
import io.github.blackrelaxoo.foyarr.signin.AddressScreen
import io.github.blackrelaxoo.foyarr.signin.AdvancedOptionsScreen
import io.github.blackrelaxoo.foyarr.signin.JellyfinLoginScreen
import io.github.blackrelaxoo.foyarr.signin.RemoteWebView
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A text field, the screen it is on, and where the keyboard's button leads. */
class FieldCase(
    val tag: String,
    /** The next text field or button. */
    val next: String,
    val nextIsField: Boolean = false,
    /** What the keyboard's button does besides, after [TYPED] was typed. */
    val does: List<String> = emptyList(),
    val screen: @Composable (events: MutableList<String>) -> Unit,
) {
    override fun toString() = tag
}

private const val TYPED = "7a"
private val server = ServerConfig(ServerAddress.parse("http://localhost:8096")!!, id = "s1", name = "")

private val login: @Composable (MutableList<String>) -> Unit = { events ->
    JellyfinLoginScreen(null, onSignIn = { user, password -> events += "sign in $user/$password" }, onQuickConnect = {}, onBack = { events += "back" })
}
private val advanced: @Composable (MutableList<String>) -> Unit = { events -> AdvancedOptionsScreen(null, onSave = { events += "save" }, onCancel = { events += "back" }) }
private val seerr: @Composable (MutableList<String>) -> Unit = { events ->
    SeerrScreen(null, check = { SeerrCheck.OK }, onSave = { events += "save" }, onBack = { events += "back" })
}
private val seerrBehindProxy: @Composable (MutableList<String>) -> Unit = { events ->
    val config = SeerrConfig(ServerAddress.parse("https://seerr.example.com")!!, "key", listOf(CustomHeader("Token-Id", "a"), CustomHeader("Token", "b")))
    SeerrScreen(config, check = { SeerrCheck.OK }, onSave = { events += "save" }, onBack = { events += "back" })
}

/** Every text field of the app but the search, which has [SearchFieldTest]. */
private val FIELDS = listOf(
    FieldCase("address", "address-continue", does = listOf("continue 7a")) { events -> AddressScreen(false, onContinue = { events += "continue $it" }, onBack = { events += "back" }) },
    FieldCase("login-user", "login-password", nextIsField = true, screen = login),
    FieldCase("login-password", "login-sign-in", screen = login),
    FieldCase("advanced-address", "preset-none", screen = advanced),
    FieldCase("header-1-name", "header-1-value", nextIsField = true, screen = advanced),
    FieldCase("header-1-value", "header-2-name", nextIsField = true, screen = advanced),
    FieldCase("header-2-name", "header-2-value", nextIsField = true, screen = advanced),
    FieldCase("header-2-value", "advanced-save", screen = advanced),
    FieldCase("forgot-password", "forgot-continue", does = listOf("reset 7a")) { events ->
        ForgotPinScreen(Profile("p1", "s1", "Sam"), reset = { events += "reset $it"; PinResetResult.WRONG_PASSWORD }, onDone = {}, onBack = { events += "back" })
    },
    FieldCase("server-name", "server-name-save", does = listOf("save localhost7a")) { events -> RenameServerScreen(server, onSave = { events += "save $it" }, onBack = { events += "back" }) },
    FieldCase("wake-mac", "wake-mac-save") { events -> WakeMacScreen("Home", null, onSave = { events += "save $it" }, onBack = { events += "back" }) },
    FieldCase("playlist-name", "playlist-create", does = listOf("save 7a")) { events -> NewPlaylistScreen("", onSave = { events += "save $it" }, onBack = { events += "back" }) },
    FieldCase("seerr-address", "seerr-key", nextIsField = true, screen = seerr),
    FieldCase("seerr-key", "preset-none", screen = seerr),
    FieldCase("seerr-header-1-name", "seerr-header-1-value", nextIsField = true, screen = seerrBehindProxy),
    FieldCase("seerr-header-1-value", "seerr-header-2-name", nextIsField = true, screen = seerrBehindProxy),
    FieldCase("seerr-header-2-name", "seerr-header-2-value", nextIsField = true, screen = seerrBehindProxy),
    FieldCase("seerr-header-2-value", "seerr-save", screen = seerrBehindProxy),
)

/** Every text field, with each kind of keyboard, on the Android of the owner's Fire TV Stick and on a new one. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [25, 35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class, shadows = [AnsweringInputMethodManager::class])
class LeaveTextFieldTest(private val field: FieldCase, private val kind: TvKeyboard.Kind) {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val keyboard = TvKeyboard(compose, kind)
    private val events = mutableListOf<String>()

    private fun open() {
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            FoyarrTheme { field.screen(events) }
        }
        compose.waitForIdle()
        compose.onNodeWithTag(field.tag).requestFocus()
        compose.waitForIdle()
        assertTrue("the keyboard opens with the field", keyboard.open)
    }

    @Test
    fun `Back closes the keyboard, the next Back goes back`() {
        open()
        keyboard.type(TYPED)
        keyboard.back()
        assertFalse("closed", keyboard.open)
        compose.onNodeWithTag(field.tag).assertIsFocused()
        assertEquals("nothing else happened", emptyList<String>(), events)
        keyboard.back()
        assertEquals(listOf("back"), events)
    }

    @Test
    fun `the keyboard's button goes on to the next field or button`() {
        open()
        keyboard.type(TYPED)
        keyboard.button()
        compose.onNodeWithTag(field.next).assertIsFocused()
        assertEquals("open only for a field", field.nextIsField, keyboard.open)
        assertEquals(field.does, events)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}, {1}")
        fun cases() = FIELDS.flatMap { field -> TvKeyboard.Kind.entries.map { arrayOf(field, it) } }
    }
}

/** What all text fields share. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [25], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = Application::class, shadows = [AnsweringInputMethodManager::class])
class TextFieldsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val events = mutableListOf<String>()

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            FoyarrTheme { content() }
        }
        compose.waitForIdle()
    }

    @Test
    fun `a keyboard that sends another action than asked for still goes on`() {
        val keyboard = TvKeyboard(compose, TvKeyboard.Kind.FIRE_TV)
        show { login(events) }
        listOf(EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_SEND, EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_NEXT).forEach { action ->
            compose.onNodeWithTag("login-user").requestFocus()
            compose.waitForIdle()
            keyboard.button(action)
            compose.onNodeWithTag("login-password").assertIsFocused()
        }
    }

    @Test
    fun `signing in with the keyboard alone, from the first letter to the button`() {
        val keyboard = TvKeyboard(compose, TvKeyboard.Kind.FIRE_TV)
        show { login(events) }
        compose.onNodeWithTag("login-user").assertIsFocused()
        keyboard.type("sam")
        keyboard.button()
        keyboard.type("secret")
        keyboard.button()
        assertEquals(listOf("sign in sam/secret"), events)
        compose.onNodeWithTag("login-sign-in").assertIsFocused()
        assertFalse(keyboard.open)
    }

    @Test
    fun `Back closes the keyboard each time it was opened again`() {
        val keyboard = TvKeyboard(compose, TvKeyboard.Kind.FIRE_TV)
        show { login(events) }
        repeat(3) {
            keyboard.back()
            assertFalse(keyboard.open)
            compose.onNodeWithTag("login-password").requestFocus()
            compose.waitForIdle()
            compose.onNodeWithTag("login-user").requestFocus()
            compose.waitForIdle()
            assertTrue(keyboard.open)
        }
        assertEquals(emptyList<String>(), events)
    }

    /** The phone's Back never meets the TV's keyboard, so the app asks the field first. */
    @Test
    fun `Back on the phone closes the TV's keyboard first, too`() {
        val keyboard = TvKeyboard(compose, TvKeyboard.Kind.ANDROID_TV)
        assertFalse("no field", PhoneText.closeKeyboard())
        show { login(events) }
        assertTrue(compose.runOnUiThread<Boolean> { PhoneText.closeKeyboard() })
        assertFalse(keyboard.open)
        assertFalse("the next one goes back", compose.runOnUiThread<Boolean> { PhoneText.closeKeyboard() })
    }

    /** The proxy's sign-in page on the TV is a web page with text fields of its own. */
    @Test
    fun `the sign-in page - Previous closes the keyboard, everything else is the page's`() {
        val sent = mutableListOf<Int>()
        compose.runOnUiThread {
            val web = RemoteWebView(compose.activity)
            compose.activity.setContentView(web)
            val page = object : BaseInputConnection(web, true) {
                override fun performEditorAction(actionCode: Int): Boolean = sent.add(actionCode)
            }
            val connection = web.leavable(page)
            val manager = compose.activity.getSystemService(InputMethodManager::class.java)
            manager.showSoftInput(web, 0)
            connection.performEditorAction(EditorInfo.IME_ACTION_GO)
            assertEquals(listOf(EditorInfo.IME_ACTION_GO), sent)
            connection.performEditorAction(EditorInfo.IME_ACTION_PREVIOUS)
        }
        compose.waitForIdle()
        assertEquals(listOf(EditorInfo.IME_ACTION_GO), sent)
        val manager = compose.activity.getSystemService(InputMethodManager::class.java)
        assertFalse(shadowOf(manager).isSoftInputVisible)
    }

    /** One field for all of them, so what is fixed there is fixed everywhere. */
    @Test
    fun `there is no other text field in the app`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val sources = root.walk().onEnter { it.name != "build" && !it.name.startsWith(".") }
            .filter { it.extension == "kt" && "/src/main/" in it.path }.toList()
        val others = sources.filter { file -> file.name != "TextField.kt" && Regex("\\b(BasicTextField|BasicSecureTextField|OutlinedTextField|EditText)\\b").containsMatchIn(file.readText()) }
        assertEquals(emptyList<File>(), others)
        val here = sources.filter { "FoyarrTextField(" in it.readText() && it.name != "TextField.kt" }
            .flatMap { file -> file.readText().split("FoyarrTextField(").drop(1).map { Regex("testTag\\(\"([^\"]+)\"\\)").find(it)!!.groupValues[1] } }
        // A new field belongs into FIELDS above.
        val known = FIELDS.map { it.tag.replace(Regex("^(seerr-)?header-[12]"), Regex.escapeReplacement("\$tag")) } + "search-field"
        assertEquals(known.toSet(), here.toSet())
    }
}
