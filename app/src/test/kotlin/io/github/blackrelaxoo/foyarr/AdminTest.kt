package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertTextContains
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.library.NowWatching
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** For the owner as admin: who is watching (A1). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class AdminTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val fake = AppOnFakeServer(compose, FakeJellyfin().apply { users[0] = users[0].copy(admin = true) })
    private val profile = fake.addProfile("demo")
    private val other = fake.addProfile("alex")

    @After fun close() = fake.close()

    /** A session as Jellyfin 12 writes it, with the fields the SDK needs. */
    private fun session(id: String, user: String, device: String, playing: String = "", state: String = "") =
        """{"Id":"$id","UserId":"${fake.jellyfin.user(user).id}","UserName":"${user.replaceFirstChar { it.uppercase() }}","Client":"Foyarr","DeviceName":"$device","DeviceId":"d$id",
        "ApplicationVersion":"1","LastActivityDate":"2026-12-22T00:00:00Z","LastPlaybackCheckIn":"2026-12-22T00:00:00Z","IsActive":true,"SupportsMediaControl":false,"SupportsRemoteControl":false,
        "HasCustomDeviceName":false,"PlayableMediaTypes":[],"SupportedCommands":[],"ServerId":"s"$playing$state}"""

    private fun playing(name: String, extra: String = "") = ""","NowPlayingItem":{"Id":"a1000000000000000000000000000001","Name":"$name","Type":"Movie","MediaType":"Video","RunTimeTicks":72000000000$extra,
        "MediaStreams":[{"Type":"Video","Index":0,"Codec":"hevc","Width":3840,"Height":2160,"BitRate":24000000,"VideoRange":"HDR","VideoRangeType":"HDR10","AudioSpatialFormat":"None","IsInterlaced":false,"IsDefault":true,"IsForced":false,"IsOriginal":false,"IsHearingImpaired":false,"IsExternal":false,"IsTextSubtitleStream":false,"SupportsExternalStream":false},
        {"Type":"Audio","Index":1,"Codec":"eac3","Channels":6,"BitRate":640000,"VideoRange":"Unknown","VideoRangeType":"Unknown","AudioSpatialFormat":"None","IsInterlaced":false,"IsDefault":true,"IsForced":false,"IsOriginal":false,"IsHearingImpaired":false,"IsExternal":false,"IsTextSubtitleStream":false,"SupportsExternalStream":false}]}"""

    private fun state(method: String, paused: Boolean = false) =
        ""","PlayState":{"PositionTicks":18000000000,"CanSeek":true,"IsPaused":$paused,"IsMuted":false,"PlayMethod":"$method","AudioStreamIndex":1,"RepeatMode":"RepeatNone","PlaybackOrder":"Default"}"""

    private fun fill() {
        fake.jellyfin.sessions += listOf(
            profile.id to session("1", "demo", "Wohnzimmer", playing("Perihel"), state("DirectPlay")),
            other.id to session(
                "2", "alex", "Schlafzimmer", playing("Folge 4", ""","SeriesName":"Stille See","ParentIndexNumber":2,"IndexNumber":4"""),
                state("Transcode", paused = true) + ""","TranscodingInfo":{"VideoCodec":"h264","AudioCodec":"aac","IsVideoDirect":false,"IsAudioDirect":false,"Bitrate":8000000,"HardwareAccelerationType":"qsv","TranscodeReasons":["VideoCodecNotSupported"]}""",
            ),
            other.id to session("3", "alex", "Handy"),
        )
    }

    @Test
    fun `who watches what, how, and how much of the connection it takes`() = runBlocking<Unit> {
        fill()
        val all = fake.container.library(profile)!!.nowWatching()!!
        assertEquals("only those who play something", listOf("Alex", "Demo"), all.map { it.user })
        assertEquals(NowWatching.Delivery.TRANSCODE to 8_000_000, all[0].delivery to all[0].bitrate)
        assertTrue(all[0].hardware && all[0].paused)
        assertEquals(listOf("VideoCodecNotSupported"), all[0].reasons)
        assertEquals(NowWatching.Delivery.DIRECT_PLAY to 24_640_000, all[1].delivery to all[1].bitrate)
        assertEquals("others only see themselves", listOf("Alex"), fake.container.library(other)!!.nowWatching()!!.map { it.user })
    }

    private fun openSettings(id: String) {
        fake.show()
        val app = ViewModelProvider(compose.activity)[AppViewModel::class.java]
        compose.runOnUiThread { app.go(Destination.Settings(id, Destination.Home(id))) }
        fake.waitFor("settings")
    }

    @Test
    fun `from the settings, for admins only`() {
        fill()
        openSettings(profile.id)
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("setting-watching")) }.isSuccess }
        click("setting-watching")
        fake.waitFor("watching-Alex")
        fake.node("watching-total").assertTextContains("32.6", substring = true)
        fake.shot("90-watching")
        fake.press(Key.DirectionDown)
        fake.back()
        fake.waitFor("settings")
    }

    @Test
    fun `not in the settings of anyone else`() {
        openSettings(other.id)
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("setting-remove-server")) }.isSuccess }
        assertFalse(runCatching { compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("setting-watching")) }.isSuccess)
    }

    private fun click(tag: String) {
        val action = compose.onNodeWithTag(tag).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
        compose.runOnUiThread { action() }
        compose.waitForIdle()
    }
}
