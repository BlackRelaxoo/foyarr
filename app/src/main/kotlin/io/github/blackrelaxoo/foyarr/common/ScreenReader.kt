package io.github.blackrelaxoo.foyarr.common

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay

/** Whether a screen reader (TalkBack, on Fire TV VoiceView) is on; false in tests and previews that do not say so. */
val LocalScreenReader = staticCompositionLocalOf { false }

/**
 * Asks Android whether a service that speaks is switched on. TalkBack takes the arrow keys itself
 * and goes to the nearest thing it can see, so with it the home rows keep every neighbour of the
 * focused title within its reach, and their tiles say more than the title.
 */
@Composable
fun rememberScreenReader(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) } ?: return false
    var on by remember(manager) { mutableStateOf(manager.speaks()) }
    DisposableEffect(manager) {
        val state = AccessibilityManager.AccessibilityStateChangeListener { on = manager.speaks() }
        val exploring = AccessibilityManager.TouchExplorationStateChangeListener { on = manager.speaks() }
        manager.addAccessibilityStateChangeListener(state)
        manager.addTouchExplorationStateChangeListener(exploring)
        onDispose {
            manager.removeAccessibilityStateChangeListener(state)
            manager.removeTouchExplorationStateChangeListener(exploring)
        }
    }
    // Switched on beside another service (a button mapper), neither listener may hear of it.
    LifecycleResumeEffect(manager) {
        on = manager.speaks()
        onPauseOrDispose {}
    }
    return on
}

private fun AccessibilityManager.speaks() = isEnabled && getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isNotEmpty()

/**
 * True once a screen reader can have noticed something that is [visible]; always true without one.
 * Compose tells it when the focus moves to something it knows already, but not when something
 * appears with the focus on it: titles that have just loaded, or that were behind a menu until now.
 * So there the focus has to come a moment later, or nothing would be read out.
 */
@Composable
fun rememberNoticed(visible: Boolean = true): () -> Boolean {
    val reader = LocalScreenReader.current
    val noticed = remember(reader) { mutableStateOf(!reader) }
    if (reader) LaunchedEffect(visible) {
        noticed.value = false
        if (visible) {
            delay(NOTICE_MS)
            noticed.value = true
        }
    }
    return remember(noticed) { { noticed.value } }
}

/** Compose reports what is on screen every 100 ms. */
private const val NOTICE_MS = 250L

/**
 * For text that belongs to a tile which already says it: otherwise a screen reader would stop at
 * every line under every picture.
 */
val SeenOnly = Modifier.semantics { hideFromAccessibility() }
