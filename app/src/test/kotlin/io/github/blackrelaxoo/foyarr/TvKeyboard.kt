package io.github.blackrelaxoo.foyarr

import android.content.Context
import android.os.IBinder
import android.os.ResultReceiver
import android.os.SystemClock
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import org.junit.Assert.assertNotNull
import org.junit.rules.TestRule
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowInputMethodManager

/** Robolectric's, but the answer to "hide" says whether the keyboard was open, as Android's does. */
@Implements(InputMethodManager::class)
class AnsweringInputMethodManager : ShadowInputMethodManager() {
    @Implementation
    public override fun hideSoftInputFromWindow(windowToken: IBinder?, flags: Int, resultReceiver: ResultReceiver?): Boolean {
        val open = isSoftInputVisible
        super.hideSoftInputFromWindow(windowToken, flags, resultReceiver)
        return open
    }
}

/**
 * The remote together with the TV's on-screen keyboard. Keys take Android's way: the window first,
 * then the keyboard while it is open, then the app. What the keyboard types and does goes through
 * the connection the text field gives it. Needs [AnsweringInputMethodManager].
 */
class TvKeyboard(private val compose: AndroidComposeTestRule<out TestRule, out ComponentActivity>, private val kind: Kind) {
    enum class Kind {
        /** Closes itself on Back: Gboard and the keyboard of Android TV. */
        ANDROID_TV,

        /** Back is "Previous field" and never closes it; so is what the app does with it. */
        FIRE_TV,

        /** The same, and the app's window does not even see the key before the keyboard. */
        FIRE_TV_KEEPS_KEYS,
    }

    private val manager get() = shadowOf(compose.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
    val open: Boolean get() = manager.isSoftInputVisible

    /** The Back key of the remote. */
    fun back() {
        val start = SystemClock.uptimeMillis()
        // Whoever got the key going down also gets it coming up, as with a real keyboard.
        val toKeyboard = open
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val event = KeyEvent(start, start + 80L * action, action, KeyEvent.KEYCODE_BACK, 0)
            compose.runOnUiThread {
                if (kind != Kind.FIRE_TV_KEEPS_KEYS && compose.activity.window.decorView.dispatchKeyEventPreIme(event)) return@runOnUiThread
                if (!toKeyboard) {
                    compose.activity.dispatchKeyEvent(event)
                } else if (action == KeyEvent.ACTION_UP) {
                    if (kind == Kind.ANDROID_TV) manager.hideSoftInputFromWindow() else connection().performEditorAction(EditorInfo.IME_ACTION_PREVIOUS)
                }
            }
            compose.waitForIdle()
        }
    }

    private fun ShadowInputMethodManager.hideSoftInputFromWindow() = (this as AnsweringInputMethodManager).hideSoftInputFromWindow(null, 0, null)

    fun type(text: String) = compose.runOnUiThread { connection().commitText(text, 1) }.also { compose.waitForIdle() }

    /** The keyboard's own button, "Next", "Done", "Go" or "Search", whatever the field asks for. */
    fun button(action: Int? = null) {
        compose.runOnUiThread {
            val info = EditorInfo()
            connection(info).performEditorAction(action ?: (info.imeOptions and EditorInfo.IME_MASK_ACTION))
        }
        compose.waitForIdle()
    }

    private fun connection(info: EditorInfo = EditorInfo()): InputConnection {
        val connection = compose.activity.window.decorView.findFocus()?.onCreateInputConnection(info)
        assertNotNull("a text field the keyboard can type into", connection)
        return connection!!
    }
}
