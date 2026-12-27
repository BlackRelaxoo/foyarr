package io.github.blackrelaxoo.foyarr.core.designsystem

import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager

/** Closes the TV's on-screen keyboard. False when none was open. Main thread. */
fun View.closeKeyboard(): Boolean {
    // From Android 11 on the window knows; before that the answer below says whether it was open.
    if (Build.VERSION.SDK_INT >= 30 && rootWindowInsets?.isVisible(WindowInsets.Type.ime()) != true) return false
    val keyboards = context.getSystemService(InputMethodManager::class.java) ?: return false
    return keyboards.hideSoftInputFromWindow(windowToken, 0)
}

/**
 * Back closes the TV's keyboard and does nothing else; the next Back goes back as usual.
 *
 * Android TV's keyboards do this by themselves. Fire TV's does not: there Back means "previous
 * field", which reaches the app as the keyboard action "Previous", and the keyboard waits for the
 * app to do something (device test of 0.4.0-alpha.6: only Home led out of a text field). So a field
 * answers "Previous" by closing the keyboard, and this class takes the key itself before any
 * keyboard sees it.
 */
class BackClosesKeyboard(private val view: View) {
    private var taken = false
    private var closed = false

    /** Every key on its way to the keyboard; true when it was Back and closed the keyboard. */
    fun onKey(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) {
            mayOpen()
            return false
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) taken = close()
        return taken
    }

    /** Never twice in a row: with a keyboard that says it is open for good, Back still leads out. */
    fun close(): Boolean {
        closed = !closed && view.closeKeyboard()
        return closed
    }

    /** The keyboard may have opened again. */
    fun mayOpen() {
        closed = false
    }
}
