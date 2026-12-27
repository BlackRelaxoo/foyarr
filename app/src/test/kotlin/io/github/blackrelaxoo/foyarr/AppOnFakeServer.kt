package io.github.blackrelaxoo.foyarr

import android.app.Instrumentation
import android.os.Bundle
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import java.net.InetAddress
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.rules.TestRule
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController

/** The whole app against the fake Jellyfin, signed in as one profile: every screen as a person reaches it. */
class AppOnFakeServer(
    private val compose: AndroidComposeTestRule<out TestRule, out ComponentActivity>,
    val jellyfin: FakeJellyfin = FakeJellyfin(),
) : AutoCloseable {
    val store = object : SecretStore {
        val map = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
        override fun get(name: String) = map[name]
        override fun put(name: String, value: ByteArray) { map[name] = value }
        override fun remove(name: String) { map.remove(name) }
    }

    /** Set: answers instead of the fake Jellyfin, as a server in trouble would; null leaves it to Jellyfin. */
    @Volatile var fault: ((RecordedRequest) -> MockResponse?)? = null

    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = fault?.invoke(request) ?: jellyfin.handle(request)
        }
        start(InetAddress.getByName("127.0.0.1"), 0)
    }

    val address = ServerAddress.parse("http://localhost:${web.port}")!!
    val container = AppContainer(ApplicationProvider.getApplicationContext(), store).apply {
        servers.save(ServerConfig(address, id = jellyfin.serverId, name = "Demo"))
    }

    fun addProfile(user: String, name: String = user.replaceFirstChar { it.uppercase() }, colorIndex: Int = 0): Profile =
        Profile(jellyfin.user(user).id, jellyfin.serverId, name, colorIndex = colorIndex).also { container.profiles.save(it, jellyfin.issueToken(user)) }

    init {
        // Robolectric's native code looks up the java.nio classes once; done first on one of the
        // app's worker threads it finds none and ends the whole test process.
        android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(4))
    }

    private var painted = false

    /** Coloured pictures instead of empty ones, different for every item. */
    fun paint(width: Int = 480, height: Int = 480) {
        painted = true
        jellyfin.pictures = { id ->
            val hue = (id.hashCode() and 0xffff) % 360f
            val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            val colors = intArrayOf(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.9f)), android.graphics.Color.HSVToColor(floatArrayOf((hue + 70) % 360, 0.7f, 0.35f)))
            paint.shader = android.graphics.LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), colors, null, android.graphics.Shader.TileMode.CLAMP)
            android.graphics.Canvas(bitmap).apply {
                drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                paint.shader = null
                paint.color = android.graphics.Color.argb(70, 255, 255, 255)
                drawCircle(width * 0.68f, height * 0.36f, height * 0.22f, paint)
            }
            java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }.toByteArray()
        }
    }

    fun show() {
        compose.setContent(app(container))
        compose.waitForIdle()
    }

    /** From one place for every activity: Compose finds saved state by the place in the code it was saved at. */
    private fun app(container: AppContainer): @Composable () -> Unit = {
        val inputMode = LocalInputModeManager.current
        remember { inputMode.requestInputMode(InputMode.Keyboard) }
        FoyarrTheme { FoyarrAppUi(container) }
    }

    /**
     * Android closes the app in the background, and the person comes back: a new activity and a new
     * [AppContainer], as in a new process, with nothing but what Android keeps, written out as bytes.
     * [from]: the activity on screen, the test's own or one that came back like this before.
     */
    fun closedByAndroid(from: ComponentActivity = compose.activity, before: () -> Unit = {}): Reopened {
        val saved = Bundle()
        lateinit var again: ActivityController<ComponentActivity>
        lateinit var next: AppContainer
        compose.runOnUiThread {
            val lifecycle = from.lifecycle as LifecycleRegistry
            lifecycle.currentState = Lifecycle.State.CREATED
            Instrumentation().callActivityOnSaveInstanceState(from, saved)
            container.stopMusic()
        }
        before()
        val kept = throughParcel(saved)
        compose.runOnUiThread {
            next = AppContainer(ApplicationProvider.getApplicationContext(), store).apply { clearWebLogins = {} }
            again = Robolectric.buildActivity(ComponentActivity::class.java)
            again.create(kept)
            again.get().setContent(content = app(next))
            again.start().restoreInstanceState(kept).resume().visible()
        }
        compose.waitForIdle()
        return Reopened(next, again.get(), ViewModelProvider(again.get())[AppViewModel::class.java], sizeOf(saved)) { compose.runOnUiThread { again.pause().stop().destroy() } }
    }

    /** The app after [closedByAndroid]. */
    class Reopened(val container: AppContainer, val activity: ComponentActivity, val app: AppViewModel, val savedBytes: Int, val close: () -> Unit)

    private fun sizeOf(bundle: Bundle): Int = Parcel.obtain().let { parcel -> parcel.writeBundle(bundle); parcel.dataSize().also { parcel.recycle() } }

    /** Written out and read back, as between two processes. */
    fun throughParcel(bundle: Bundle): Bundle {
        val out = Parcel.obtain()
        out.writeBundle(bundle)
        val bytes = out.marshall()
        out.recycle()
        val back = Parcel.obtain()
        back.unmarshall(bytes, 0, bytes.size)
        back.setDataPosition(0)
        return back.readBundle(javaClass.classLoader)!!.also { back.recycle() }
    }

    fun waitFor(tag: String) = compose.waitUntil("$tag on screen", 15_000) {
        compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    fun waitGone(tag: String) = compose.waitUntil("$tag gone", 15_000) {
        compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
    }

    fun press(key: Key, times: Int = 1) {
        repeat(times) {
            compose.onRoot().performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }
    }

    fun back() = compose.pressBack()

    fun node(tag: String): SemanticsNodeInteraction = compose.onNodeWithTag(tag, useUnmergedTree = true)

    /** The id of the node with Compose's focus, to see that it did not move. */
    fun focusedId(): Int = compose.onNode(isFocused()).fetchSemanticsNode().id

    fun shot(name: String) {
        // Pictures come over the network, from outside Compose's clock.
        if (painted) repeat(10) { Thread.sleep(30); compose.waitForIdle() }
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    override fun close() = web.close()
}

/**
 * Waits for [condition] and lets the main thread carry on meanwhile. Plain `waitUntil` does not do
 * that by itself: what comes back from another thread would wait there until the time is up.
 */
fun ComposeTestRule.idleUntil(condition: () -> Boolean) = waitUntil(15_000) {
    waitForIdle()
    condition()
}
