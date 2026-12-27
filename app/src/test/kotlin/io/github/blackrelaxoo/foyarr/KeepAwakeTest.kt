package io.github.blackrelaxoo.foyarr

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.player.DeviceCapabilities
import io.github.blackrelaxoo.foyarr.core.player.PlayOptions
import io.github.blackrelaxoo.foyarr.core.player.PlaybackApi
import io.github.blackrelaxoo.foyarr.core.player.PlaybackSession
import io.github.blackrelaxoo.foyarr.core.player.PlaybackStream
import io.github.blackrelaxoo.foyarr.player.KeepAwake
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.jellyfin.sdk.model.api.DeviceProfile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The TV's own screensaver must not start in the middle of a film, and may when it is paused. */
@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class KeepAwakeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun awake(view: View = compose.activity.window.decorView): Boolean =
        view.keepScreenOn || (view as? ViewGroup)?.let { group -> (0 until group.childCount).any { awake(group.getChildAt(it)) } } == true

    @Test
    fun `awake while playing only`() {
        val player = ExoPlayer.Builder(compose.activity).build()
        val listeners = mutableListOf<Player.Listener>()
        val watched = object : ExoPlayer by player {
            override fun addListener(listener: Player.Listener) { listeners += listener }
            override fun removeListener(listener: Player.Listener) { listeners -= listener }
        }
        val api = object : PlaybackApi {
            override suspend fun open(itemId: String, startPositionMs: Long, profile: DeviceProfile, options: PlayOptions): PlaybackStream = error("not used")
            override suspend fun reportStart(stream: PlaybackStream, positionMs: Long, paused: Boolean) = true
            override suspend fun reportProgress(stream: PlaybackStream, positionMs: Long, paused: Boolean) = true
            override suspend fun reportStopped(stream: PlaybackStream, positionMs: Long) = true
        }
        val scope = CoroutineScope(Dispatchers.Main)
        val session = PlaybackSession(watched, api, { error("not used") as DeviceCapabilities }, scope, scope)
        compose.setContent { KeepAwake(session) }
        compose.waitForIdle()
        fun playing(on: Boolean) = compose.runOnUiThread { listeners.toList().forEach { it.onIsPlayingChanged(on) } }
        assertFalse(awake())
        playing(true)
        compose.waitForIdle()
        assertTrue(awake())
        playing(false)
        compose.waitForIdle()
        assertFalse(awake())
        compose.runOnUiThread { player.release() }
    }
}
