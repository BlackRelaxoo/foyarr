package io.github.blackrelaxoo.foyarr

import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import org.junit.rules.TestRule

/**
 * Back as a remote sends it: a key-down and a key-up through the activity, so every key handler on
 * screen sees it first and the activity turns the key-up into a back press. Calling the back
 * dispatcher directly skipped the key-down and hid a player that could never be left (device test
 * of 0.2.0-alpha.1).
 */
fun AndroidComposeTestRule<out TestRule, out ComponentActivity>.pressBack() {
    val now = SystemClock.uptimeMillis()
    runOnUiThread {
        activity.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0))
        activity.dispatchKeyEvent(KeyEvent(now, now + 80, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0))
    }
    waitForIdle()
}

/**
 * Holding OK as a remote sends it: a key-down, repeated key-downs every 50 ms after half a second,
 * then the key-up. The screen may change while the key is held, as it does on a TV.
 */
fun AndroidComposeTestRule<out TestRule, out ComponentActivity>.holdOk(repeats: Int = 6) {
    val start = SystemClock.uptimeMillis()
    fun send(action: Int, at: Long, repeat: Int) {
        runOnUiThread { activity.dispatchKeyEvent(KeyEvent(start, at, action, KeyEvent.KEYCODE_DPAD_CENTER, repeat)) }
        waitForIdle()
    }
    send(KeyEvent.ACTION_DOWN, start, 0)
    for (repeat in 1..repeats) send(KeyEvent.ACTION_DOWN, start + 450 + 50L * repeat, repeat)
    send(KeyEvent.ACTION_UP, start + 500 + 50L * repeats, 0)
}
