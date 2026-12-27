package io.github.blackrelaxoo.foyarr

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import org.junit.rules.TestRule
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/**
 * Stands in for TalkBack, which does not run on a computer. It gets exactly what the app gives
 * Android (`AccessibilityNodeInfo`, events) and does what TalkBack does on a TV as far as Google
 * describes it: it takes the arrow keys itself, goes to the nearest thing it can see in that
 * direction, reads it, and OK clicks it. How TalkBack measures "nearest" is an approximation.
 */
class FakeScreenReader(private val compose: AndroidComposeTestRule<out TestRule, out ComponentActivity>) {
    enum class Direction { LEFT, RIGHT, UP, DOWN }

    /** Something it can stop at. */
    class Stop(val id: Int, val says: String, val bounds: Rect, val info: AccessibilityNodeInfo)

    /** Where it is; the id stays when the thing moves. */
    private var at: Int? = null

    private val manager get() = compose.activity.getSystemService(AccessibilityManager::class.java)

    fun switchOn(on: Boolean = true) = compose.runOnUiThread {
        shadowOf(manager).setEnabledAccessibilityServiceList(if (on) listOf(AccessibilityServiceInfo().apply { feedbackType = AccessibilityServiceInfo.FEEDBACK_SPOKEN }) else emptyList())
        shadowOf(manager).setTouchExplorationEnabled(on)
        shadowOf(manager).setEnabled(on)
    }

    private val view: View
        get() {
            fun find(view: View): View? = if (view.accessibilityNodeProvider != null) view else (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it)) } }
            return checkNotNull(find(compose.activity.findViewById(android.R.id.content))) { "no Compose view" }
        }

    private fun <T> onView(block: (View) -> T): T = compose.runOnUiThread { block(view) }

    private fun node(id: Int): AccessibilityNodeInfo? = onView { it.accessibilityNodeProvider.createAccessibilityNodeInfo(id) }

    /** Everything it could stop at now: visible, with something to say, and not only part of a button. */
    fun stops(): List<Stop> {
        compose.waitForIdle()
        val screen = Rect(0, 0, view.width, view.height)
        return compose.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { semantics ->
            val info = node(semantics.id) ?: return@mapNotNull null
            val says = says(info)
            val partOfOther = generateSequence(semantics.parent) { it.parent }.any { parent -> node(parent.id)?.let { it.isClickable || it.isFocusable } == true }
            val bounds = Rect().also(info::getBoundsInScreen)
            val seen = Rect(bounds)
            if (says.isBlank() || !info.isVisibleToUser || partOfOther) return@mapNotNull null
            if (!seen.intersect(screen) || seen.width() < VISIBLE_PX || seen.height() < VISIBLE_PX) return@mapNotNull null
            Stop(semantics.id, says, seen, info)
        }
    }

    /** Its own text, or for a button what is on it, without what the app hides from screen readers. */
    private fun says(info: AccessibilityNodeInfo): String = (info.contentDescription ?: info.text)?.toString()
        ?: if (!info.isClickable && !info.isFocusable) "" else (0 until info.childCount)
            .mapNotNull { node(virtualId(ReflectionHelpers.callInstanceMethod(info, "getChildId", ClassParameter.from(Int::class.java, it)))) }
            .filter { it.isVisibleToUser }.map(::says).filter(String::isNotBlank).joinToString(" ")

    /** Android packs the id of a node inside a view into the upper half. */
    private fun virtualId(id: Long) = (id shr 32).toInt()

    val here: Stop get() = checkNotNull(stops().firstOrNull { it.id == at }) { "it lost its place; now readable: ${stops().map { it.says }}" }

    /** Starts where the app has its focus, as when a page opens. */
    fun start(): String {
        val focused = stops().filter { it.info.isFocused }
        at = checkNotNull(focused.singleOrNull()) { "the focus is on ${focused.map { it.says }}, readable are ${stops().map { it.says }}" }.id
        return here.says
    }

    /** An arrow key. The new place's text, or null when there is nothing in that direction. */
    fun go(direction: Direction): String? {
        val from = here.bounds
        val next = stops().filter { it.id != at && ahead(from, it.bounds, direction) }.minByOrNull { distance(from, it.bounds, direction) } ?: return null
        at = next.id
        act(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
        // The app's focus follows wherever the app lets it.
        if (next.info.isFocusable && !next.info.isFocused) act(AccessibilityNodeInfo.ACTION_FOCUS)
        // What it says is what it found; the page may move under it now.
        return next.says
    }

    /** OK, and holding OK. */
    fun click() = act(AccessibilityNodeInfo.ACTION_CLICK)
    fun longClick() = act(AccessibilityNodeInfo.ACTION_LONG_CLICK)

    private fun act(action: Int): Boolean = onView { it.accessibilityNodeProvider.performAction(checkNotNull(at), action, null) }.also { compose.waitForIdle() }

    /** What the app reported since [block] began: the focus moved there. */
    fun focusEvents(block: () -> Unit): List<String> {
        val before = compose.runOnUiThread { shadowOf(manager).sentAccessibilityEvents.size }
        // Compose reports every 100 ms, between the frames; in one go the reports would melt into one.
        compose.mainClock.autoAdvance = false
        block()
        repeat(40) {
            compose.mainClock.advanceTimeBy(25)
            compose.waitForIdle()
        }
        compose.mainClock.autoAdvance = true
        // An event only names its node; a screen reader asks for the text itself. The view as a whole has none.
        val readable = stops().associate { it.id to it.says }
        return compose.runOnUiThread { shadowOf(manager).sentAccessibilityEvents.drop(before) }
            .filter { it.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED }
            .mapNotNull { event -> readable[virtualId(ReflectionHelpers.callInstanceMethod(event, "getSourceNodeId"))] }
    }

    /** Android's own rule for the arrow keys (`FocusFinder`). */
    private fun ahead(from: Rect, to: Rect, direction: Direction) = when (direction) {
        Direction.LEFT -> (from.right > to.right || from.left >= to.right) && from.left > to.left
        Direction.RIGHT -> (from.left < to.left || from.right <= to.left) && from.right < to.right
        Direction.UP -> (from.bottom > to.bottom || from.top >= to.bottom) && from.top > to.top
        Direction.DOWN -> (from.top < to.top || from.bottom <= to.top) && from.bottom < to.bottom
    }

    /** Straight ahead first, then the nearest; the way Android weighs it for the arrow keys. */
    private fun distance(from: Rect, to: Rect, direction: Direction): Long {
        val sideways = direction == Direction.LEFT || direction == Direction.RIGHT
        val along = when (direction) {
            Direction.LEFT -> from.left - to.right
            Direction.RIGHT -> to.left - from.right
            Direction.UP -> from.top - to.bottom
            Direction.DOWN -> to.top - from.bottom
        }.coerceAtLeast(0).toLong()
        val across = (if (sideways) to.centerY() - from.centerY() else to.centerX() - from.centerX()).toLong()
        val straight = if (sideways) to.top < from.bottom && to.bottom > from.top else to.left < from.right && to.right > from.left
        return 13 * along * along + across * across + if (straight) 0 else 1L shl 40
    }

    private companion object {
        /** TalkBack passes over what shows less. */
        const val VISIBLE_PX = 15
    }
}
