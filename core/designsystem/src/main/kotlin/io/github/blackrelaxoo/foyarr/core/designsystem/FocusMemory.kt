package io.github.blackrelaxoo.foyarr.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.currentCompositeKeyHashCode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.delay

/**
 * Remembers which item of a screen has the focus, so Back returns to it: after a menu over the
 * screen closes, and after another screen was open (the memory is saved with the screen's scroll
 * position, see `Destinations`). Items made with [remoteClickable] and text fields take part by
 * themselves; an item is known by its place in the composition, lazy items by their key.
 */
class FocusMemory internal constructor(private var returnTo: Long? = null) {
    private var item: Long? = null
    private var itemRequester: FocusRequester? = null
    private var returnRequester: FocusRequester? = null

    /** True once the focus went back to an item of an earlier visit. */
    var restored = false
        private set

    internal val saved: Long? get() = returnTo ?: item

    /** There is an item of an earlier visit, and the focus did not go back to it yet. */
    internal val returning: Boolean get() = returnTo != null

    internal fun placed(key: Long, requester: FocusRequester) {
        if (key == returnTo) returnRequester = requester
    }

    internal fun gained(key: Long, requester: FocusRequester) {
        item = key
        itemRequester = requester
    }

    /** Something opens over the screen: whatever takes the focus meanwhile, it returns to this item. */
    internal fun cover() {
        if (returnTo != null) return
        returnTo = item
        returnRequester = itemRequester
    }

    /** One attempt to go back; true when the item has the focus. */
    internal fun tryReturn(): Boolean {
        val target = returnTo ?: return false
        val requester = returnRequester ?: return false
        // A row that restores its own focus may send the first request elsewhere in the row.
        repeat(2) {
            runCatching { requester.requestFocus() }
            if (item == target) {
                returnTo = null
                returnRequester = null
                return true
            }
        }
        return false
    }

    /** Goes back to the item of the last visit; false when there was none or it is gone. */
    internal suspend fun comeBack(): Boolean {
        if (returnTo == null) return false
        repeat(TRIES) {
            if (tryReturn()) {
                restored = true
                return true
            }
            withFrameNanos {}
        }
        returnTo = null
        returnRequester = null
        return false
    }

    internal companion object {
        /** Lazy items and lists that load from memory are there after a few frames. */
        const val TRIES = 10
        val Saver = Saver<FocusMemory, Long>(save = { it.saved }, restore = { FocusMemory(it) })
    }
}

val LocalFocusMemory = staticCompositionLocalOf<FocusMemory?> { null }

@Composable
fun rememberFocusMemory(): FocusMemory = rememberSaveable(saver = FocusMemory.Saver) { FocusMemory() }

/** Lets the screen's [FocusMemory] know this item. Before the item's focusable modifier. */
internal fun Modifier.remembersFocus(): Modifier = composed {
    val memory = LocalFocusMemory.current ?: return@composed this
    val key = currentCompositeKeyHashCode
    val requester = remember(memory, key) { FocusRequester().also { memory.placed(key, it) } }
    this
        .focusRequester(requester)
        .onFocusChanged { if (it.isFocused) memory.gained(key, requester) }
}

/**
 * Where the focus starts: on the item it had when this screen was left, or else on [first]. Asked
 * again when one of [keys] changes; nothing happens while [ready] is false or a menu is open.
 *
 * [complete]: everything that can have the focus is on the screen. After Android closed the app in
 * the background a screen loads anew; the focus then waits a moment for the item it belongs to.
 */
@Composable
fun InitialFocus(first: FocusRequester, vararg keys: Any?, memory: FocusMemory? = LocalFocusMemory.current, ready: Boolean = true, complete: Boolean = true, otherwise: FocusRequester? = null) {
    val overlays = LocalFocusOverlays.current
    var patient by remember { mutableStateOf(memory?.returning == true) }
    LaunchedEffect(Unit) {
        if (!patient) return@LaunchedEffect
        delay(PATIENCE_MS)
        patient = false
    }
    val now = ready && (complete || !patient)
    LaunchedEffect(now, *keys) {
        if (!now || overlays.open) return@LaunchedEffect
        withFrameNanos {} // lazy items are attached during the first layout
        if (memory?.comeBack() == true || overlays.open) return@LaunchedEffect
        val done = runCatching { first.requestFocus() }.getOrDefault(false)
        if (!done && otherwise != null) runCatching { otherwise.requestFocus() }
    }
}

/** How long the focus waits for its item; a server that does not answer must not leave a screen without focus. */
private const val PATIENCE_MS = 4_000L

/** The menus and dialogs over a screen, and the screens' memories below them. */
class FocusOverlays {
    private var count = 0
    private val below = mutableListOf<FocusMemory>()

    val open: Boolean get() = count > 0

    internal fun add(memory: FocusMemory) {
        below += memory
    }

    internal fun remove(memory: FocusMemory) {
        below -= memory
    }

    internal fun opened() {
        count++
        below.forEach { it.cover() }
    }

    internal fun closed() {
        count--
        // At once, so a screen that wants the focus elsewhere after a choice still has the last word.
        if (count == 0) below.toList().forEach { it.tryReturn() }
    }
}

val LocalFocusOverlays = staticCompositionLocalOf { FocusOverlays() }

/** A menu or dialog over a screen: when it leaves, the focus returns to the item it was opened from. */
@Composable
fun FocusOverlay(content: @Composable () -> Unit) {
    val overlays = LocalFocusOverlays.current
    DisposableEffect(overlays) {
        overlays.opened()
        onDispose { overlays.closed() }
    }
    CompositionLocalProvider(LocalFocusOverlays provides remember { FocusOverlays() }, content = content)
}

@Composable
internal fun RegisterMemory(memory: FocusMemory) {
    val overlays = LocalFocusOverlays.current
    DisposableEffect(overlays, memory) {
        overlays.add(memory)
        onDispose { overlays.remove(memory) }
    }
}
