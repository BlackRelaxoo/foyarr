package io.github.blackrelaxoo.foyarr.macrobenchmark

import android.os.SystemClock
import android.view.KeyEvent
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.Metric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.ByteArrayOutputStream

const val PACKAGE = "io.github.blackrelaxoo.foyarr.benchmark"

/**
 * The app's own work on the main thread: composing, and measuring with placing (new tiles of a row
 * are composed there). Unlike whole frames these do not depend on how fast an emulator draws.
 */
@OptIn(ExperimentalMetricApi::class)
fun ownWork(): List<Metric> = mapOf("compose" to "Recomposer:recompose", "layout" to "AndroidOwner:measureAndLayout").flatMap { (label, section) ->
    listOf(TraceSectionMetric(section, TraceSectionMetric.Mode.Sum, label), TraceSectionMetric(section, TraceSectionMetric.Mode.Max, label))
}

/** Signs "Foyarr Benchmark" in to [DemoServer] with the remote, unless it still is. Before every benchmark. */
fun signIn() {
    DemoServer.start()
    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    // From the start, also when the benchmark before this one stopped halfway.
    device.executeShellCommand("am force-stop $PACKAGE")
    device.executeShellCommand("am start -W -n $PACKAGE/io.github.blackrelaxoo.foyarr.MainActivity")
    // With one profile and no PIN the app skips the picker and opens the home screen.
    device.need(oneOf("home", "profiles", "use-remote"), "neither signed in nor the first start")
    if (!device.hasObject(By.res("use-remote"))) return
    // Without an on-screen keyboard the keys go straight to the field, and nothing covers "Sign in".
    // Switching the app itself off also works right after the TV has started, "ime disable" alone does not.
    device.executeShellCommand("ime list -a -s").lines().map { it.trim() }.filter { "/" in it }.forEach {
        device.executeShellCommand("ime disable $it")
        device.executeShellCommand("pm disable-user --user 0 ${it.substringBefore('/')}")
    }
    device.focus("use-remote")
    device.pressDPadCenter()
    device.need(By.res("address"), "no field for the address")
    device.type("address", DemoServer.ADDRESS)
    device.pressEnter()
    device.need(By.res("login-user"), "no fields for the user")
    device.type("login-user", "demo")
    device.pressDPadDown()
    device.pressDPadDown()
    // Down from the password leads to the button in the middle, Quick Connect; "Sign in" is left of it.
    device.pressDPadLeft()
    device.focus("login-sign-in")
    device.pressDPadCenter()
    // Signed in, the app greets the new profile and shows the picker.
    device.need(oneOf("home", "profiles"), "not signed in")
}

private fun oneOf(vararg ids: String): BySelector = By.res(java.util.regex.Pattern.compile(ids.joinToString("|")))

private fun UiDevice.need(what: BySelector, problem: String) {
    if (wait(Until.hasObject(what), 30_000)) return
    val screen = ByteArrayOutputStream().also(::dumpWindowHierarchy).toString()
    val ids = Regex("""(?:text|resource-id)="([^"]+)"""").findAll(screen).map { it.groupValues[1] }.toList()
    error("$problem; on screen: $ids")
}

/** Waits until [id] has the focus; the screens put it on their first button themselves. */
private fun UiDevice.focus(id: String) {
    need(By.res(id), "no $id")
    repeat(20) {
        if (findObject(By.res(id))?.let { it.isFocused || it.hasObject(By.focused(true)) } == true) return
        waitForIdle(500)
        Thread.sleep(250)
    }
    println("Foyarr benchmark: $id did not get the focus")
}

private fun UiDevice.type(id: String, text: String) {
    focus(id)
    executeShellCommand("input text $text")
    waitForIdle(1_000)
    // Should a keyboard show all the same: Back closes it.
    if (hasObject(By.pkg(java.util.regex.Pattern.compile(".*inputmethod.*")))) pressBack()
}

/** Waits for the home screen with its pictures, through the profile picker if that is shown. */
fun MacrobenchmarkScope.openHome() {
    device.need(oneOf("home", "profiles"), "neither the home screen nor the profiles")
    if (device.hasObject(By.res("profiles"))) device.pressKeyCode(KeyEvent.KEYCODE_DPAD_CENTER)
    device.need(By.res("home"), "no home screen")
    waitForPictures()
    device.waitForIdle(2_000)
}

/**
 * Up to 0.4.0-alpha.4 the rows cannot be found by name: one area that takes the remote's keys covers
 * them (docs/AUDIT.md, L17), and those versions are measured too. So look at the screen; a run
 * without pictures must not count. The first time after the sign-in takes long: the made-up server
 * draws its pictures then.
 */
fun waitForPictures() {
    val end = SystemClock.elapsedRealtime() + 90_000
    while (!picturesInLowerHalf()) {
        check(SystemClock.elapsedRealtime() < end) { "The home screen did not show pictures" }
        Thread.sleep(20)
    }
}

/** Posters are colourful; the background, placeholders and text are black, grey and white. */
private fun picturesInLowerHalf(): Boolean {
    val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return false
    var colourful = 0
    var looked = 0
    val hsv = FloatArray(3)
    for (y in shot.height / 2 until shot.height step 16) for (x in shot.width / 10 until shot.width step 16) {
        android.graphics.Color.colorToHSV(shot.getPixel(x, y), hsv)
        looked++
        if (hsv[1] > 0.25f && hsv[2] > 0.2f) colourful++
    }
    shot.recycle()
    return colourful > looked / 8
}

/** Holds a direction like a person browsing: down through the rows, along some of them. */
fun MacrobenchmarkScope.browseHome() {
    repeat(12) { row ->
        device.pressKeyCode(KeyEvent.KEYCODE_DPAD_DOWN)
        repeat(if (row % 3 == 0) 8 else 2) { device.pressKeyCode(KeyEvent.KEYCODE_DPAD_RIGHT) }
        device.waitForIdle(200)
    }
    repeat(12) { device.pressKeyCode(KeyEvent.KEYCODE_DPAD_UP) }
}

/** Opens the navigation rail, goes through some entries and closes it again. */
fun MacrobenchmarkScope.useRail() {
    repeat(6) {
        device.pressKeyCode(KeyEvent.KEYCODE_MENU)
        Thread.sleep(400)
        repeat(3) { device.pressKeyCode(KeyEvent.KEYCODE_DPAD_UP) }
        device.pressKeyCode(KeyEvent.KEYCODE_DPAD_RIGHT)
        Thread.sleep(400)
    }
}
