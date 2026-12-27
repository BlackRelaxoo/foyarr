package io.github.blackrelaxoo.foyarr

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.auth.TestPhone
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneAction
import io.github.blackrelaxoo.foyarr.core.auth.pairing.PhoneScreen
import io.github.blackrelaxoo.foyarr.core.auth.pairing.RemoteKey
import io.github.blackrelaxoo.foyarr.core.data.settings.DeviceSettings
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTextField
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.designsystem.PhoneText
import io.github.blackrelaxoo.foyarr.remote.NowPlaying
import io.github.blackrelaxoo.foyarr.remote.PhoneConnectedNote
import io.github.blackrelaxoo.foyarr.remote.PhoneRemote
import io.github.blackrelaxoo.foyarr.remote.PhoneRemoteState
import io.github.blackrelaxoo.foyarr.remote.PhoneRemoteView
import java.net.InetAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** IDEAS C1: a real encrypted phone against the TV side of the remote. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class PhoneRemoteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val pressed = java.util.concurrent.CopyOnWriteArrayList<KeyEvent>()
    private val typed = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val sought = java.util.concurrent.CopyOnWriteArrayList<Long>()
    private val playing = MutableStateFlow<NowPlaying?>(null)
    private val remote = PhoneRemote(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        assets = { null },
        tvName = "TV",
        findAddress = { InetAddress.getByName("127.0.0.1") },
        settings = { DeviceSettings() },
        nowPlaying = playing,
    ).also {
        it.keys = pressed::add
        it.text = typed::add
    }

    @After fun close() = remote.close()

    private fun until(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!check()) {
            assertTrue(what, System.currentTimeMillis() < end)
            Thread.sleep(20)
        }
    }

    private fun open(): TestPhone {
        remote.open()
        until("server started") { remote.state.value.lanAddress != null }
        return phone()
    }

    private fun phone() = TestPhone("http://${remote.state.value.lanAddress}/".toHttpUrl())

    @Test
    fun `keys, seeking and text reach the TV`() {
        val phone = open()
        assertEquals(PhoneScreen.Remote(), phone.connect(remote.state.value.code)!!.screen)
        until("note on the TV") { remote.state.value.connected }

        phone.send(PhoneAction.Key(RemoteKey.UP))
        until("up") { pressed.size == 2 }
        assertEquals(listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP), pressed.map { it.action })
        assertTrue(pressed.all { it.keyCode == KeyEvent.KEYCODE_DPAD_UP })
        pressed.clear()
        phone.send(PhoneAction.Key(RemoteKey.HOLD))
        until("held OK") { pressed.size == 3 }
        assertEquals(1, pressed[1].repeatCount)
        phone.send(PhoneAction.TypeText("perihel"))
        until("text") { typed == listOf("perihel") }

        playing.value = NowPlaying("Perihel", true, 60_000, 600_000, sought::add)
        assertEquals(PhoneScreen.Remote("Perihel", true, 60_000, 600_000), phone.send(PhoneAction.Poll)!!.screen)
        phone.send(PhoneAction.Seek(900_000))
        until("seek stays inside the film") { sought == listOf(600_000L) }
    }

    @Test
    fun `a second phone is refused and nothing it sends counts`() {
        val first = open()
        val code = remote.state.value.code
        assertNotNull(first.connect(code))
        val second = phone()
        assertNull(second.connect(code))
        assertEquals(409, second.lastStatus)
        first.send(PhoneAction.Key(RemoteKey.OK))
        until("the first still works") { pressed.size == 2 }
    }

    @Test
    fun `it ends when the TV leaves the app or the phone says bye`() {
        val phone = open()
        phone.connect(remote.state.value.code)
        until("connected") { remote.state.value.connected }
        remote.close()
        assertEquals(PhoneRemoteState(), remote.state.value)
        assertTrue("the page is gone", runCatching { phone.send(PhoneAction.Key(RemoteKey.OK)) }.getOrNull() == null)
        assertTrue(pressed.isEmpty())

        val again = open()
        again.connect(remote.state.value.code)
        again.send(PhoneAction.Bye)
        until("closed by the phone") { !remote.state.value.open }
    }

    @Test
    fun `text goes into the field with the focus, and nowhere without one`() {
        val value = mutableStateOf("")
        val focus = FocusRequester()
        val shown = mutableStateOf(true)
        compose.setContent {
            FoyarrTheme { if (shown.value) FoyarrTextField(value.value, { value.value = it }, Modifier.focusRequester(focus)) }
        }
        compose.runOnIdle { assertFalse(PhoneText.type("x")) }
        compose.runOnIdle { focus.requestFocus() }
        compose.runOnIdle { assertTrue(PhoneText.type("Nordlicht")) }
        compose.runOnIdle { assertEquals("Nordlicht", value.value) }
        shown.value = false
        compose.runOnIdle { assertFalse(PhoneText.type("y")) }
    }

    @Test
    fun `the TV's screen`() {
        compose.setContent {
            FoyarrTheme {
                Box(Modifier.fillMaxSize()) {
                    PhoneRemoteView(PhoneRemoteState(open = true, lanAddress = "192.0.2.10:8099", code = "ABC123")) {}
                    PhoneConnectedNote()
                }
            }
        }
        compose.onNodeWithTag("remote-code").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/82-phone-remote.png")
    }
}
