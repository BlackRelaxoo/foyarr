package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.core.data.livetv.Channel
import io.github.blackrelaxoo.foyarr.core.data.livetv.Program
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.livetv.GuideGrid
import io.github.blackrelaxoo.foyarr.livetv.LivePlayerScreen
import io.github.blackrelaxoo.foyarr.livetv.LiveUi
import io.github.blackrelaxoo.foyarr.livetv.LiveZapper
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeLiveTv
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Live TV as a person reaches it, against a server that answers like Jellyfin 12. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class LiveTvScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val jellyfin = FakeJellyfin()
    private val live = FakeLiveTv(jellyfin.serverId).apply {
        fill()
        enabledUsers += jellyfin.user("demo").id
        recordingUsers += jellyfin.user("demo").id
    }
    private val fake = AppOnFakeServer(compose, jellyfin)
    private val profile = fake.addProfile("demo")
    private val app get() = ViewModelProvider(compose.activity)[AppViewModel::class.java]

    @After fun close() = fake.close()

    private fun click(tag: String) {
        fake.waitFor(tag)
        compose.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    private fun start(destination: Destination = Destination.Home(profile.id), liveTv: Boolean = true) {
        if (liveTv) jellyfin.liveTv = live
        fake.show()
        compose.runOnUiThread { app.section(profile.id, destination) }
        compose.waitForIdle()
    }

    /** Lets the app's main thread go on while waiting for something only the server knows. */
    private fun until(what: String, condition: () -> Boolean) = compose.waitUntil(what, 15_000) {
        compose.waitForIdle()
        condition()
    }

    private fun guideLoaded() = compose.waitUntil("the guide's programmes", 15_000) {
        compose.onAllNodes(androidx.compose.ui.test.hasText("Lädt …") or androidx.compose.ui.test.hasText("Loading …"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
    }

    /** What the network layer reports when an answer is the proxy's sign-in page. */
    private fun expire() {
        val report = io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor::class.java.methods.first { it.name.startsWith("report") }
        report.invoke(fake.container.proxyMonitor, io.github.blackrelaxoo.foyarr.core.network.ProxyChallenge.CloudflareAccess(null))
    }

    private fun known() = fake.container.settings.profile(profile.id).value

    @Test
    fun `a server without Live TV shows nothing of it`() = runBlocking<Unit> {
        start(liveTv = false)
        fake.waitFor("home")
        fake.container.checkSections(profile)
        assertFalse(known().liveTv)
        fake.node("rail-live-tv").assertDoesNotExist()
        assertFalse(jellyfin.requests.any { "/LiveTv/Programs" in it })
    }

    @Test
    fun `found on the home screen, remembered, and gone again with the tuner`() = runBlocking<Unit> {
        start()
        until("found") { known().liveTv }
        fake.waitFor("rail-live-tv")
        assertTrue("My media does not list it twice", fake.container.library(profile)!!.libraries()!!.none { it.collectionType == "livetv" })
        val row = fake.container.library(profile)!!.homeRow(io.github.blackrelaxoo.foyarr.core.data.home.RowSpec.OnNow, 1)!!
        assertTrue(row.first().id in live.channels.map { it.id })
        assertTrue(row.first().progress in 0.001f..1f)
        fake.container.settings.updateProfile(profile.id) { it.copy(kids = true) }
        assertFalse("channels have no age rating", fake.container.hasLiveTv(profile))
        fake.container.settings.updateProfile(profile.id) { it.copy(kids = false) }
        jellyfin.liveTv = null
        fake.container.checkSections(profile)
        assertFalse(known().liveTv)
    }

    @Test
    fun `the page - what is on, what comes, by kind, record from its menu`() {
        live.favorites += live.channels[2].id
        start(Destination.LiveTv(profile.id))
        fake.waitFor("row-on-now")
        fake.node("button-guide").assertIsFocused()
        fake.waitFor("row-favourites")
        fake.shot("93-live-tv")
        fake.press(Key.DirectionDown, 3)
        compose.onNodeWithTag("live-tv").performScrollToNode(hasTestTag("row-sport"))
        compose.onNodeWithTag("live-tv").performScrollToNode(hasTestTag("row-channels"))
        compose.onNodeWithTag("live-tv").performScrollToNode(hasTestTag("row-film"))
        fake.shot("94-live-tv-rows")
    }

    @Test
    fun `the guide - time, channels, filters, favourites, the day, and the edges`() {
        start(Destination.Guide(profile.id))
        fake.waitFor("guide-focused")
        fake.waitFor("guide-now")
        guideLoaded()
        fake.shot("95-guide")
        fake.press(Key.DirectionDown, 2)
        fake.press(Key.DirectionRight, 2)
        fake.waitFor("guide-focused")
        click("guide-kind")
        click("kind-sport")
        fake.waitGone("item-menu")
        fake.shot("96-guide-filter")
        // Up from the first channel reaches the buttons; Down comes back.
        compose.runOnIdle { }
        compose.onNodeWithTag("guide-grid").performSemanticsAction(SemanticsActions.RequestFocus)
        fake.press(Key.DirectionUp, 3)
        fake.node("guide-kind").assertIsFocused()
        fake.press(Key.DirectionDown)
        compose.onNodeWithTag("guide-grid").assertIsFocused()
        click("guide-day")
        click("day-1")
        fake.node("guide-now").assertDoesNotExist()
        fake.waitFor("guide-focused")
        click("guide-channels")
        click("channels-favourites")
        fake.waitGone("guide-grid")
        assertTrue(known().guideFavourites)
    }

    @Test
    fun `the guide says Loading until the visible programmes are there, not only the later ones`() {
        // The guide comes in blocks of hours; here the block on screen is the slow one.
        fake.fault = { request ->
            Regex("MinEndDate\":\"([^\"]+)").find(request.body?.utf8().orEmpty().takeIf { request.url.encodedPath == "/LiveTv/Programs" }.orEmpty())?.let {
                val visible = java.time.ZonedDateTime.parse(it.groupValues[1]).toInstant() < java.time.Instant.now()
                Thread.sleep(if (visible) 1_200 else 400)
            }
            null
        }
        start(Destination.Guide(profile.id))
        fake.waitFor("guide-focused")
        guideLoaded()
        val now = System.currentTimeMillis()
        val running = live.programs.first { it.channelId == live.channels[0].id && it.end.toEpochMilli() > now }
        compose.onNode(hasTestTag("guide-focused") and hasAnyDescendant(hasText(running.name, substring = true)), useUnmergedTree = true).assertExists()
    }

    @Test
    fun `record a series from the guide, with options, and cancel it under Recordings`() {
        start(Destination.Guide(profile.id))
        fake.waitFor("guide-focused")
        val now = System.currentTimeMillis()
        val rows = live.channels.map { channel -> live.programs.filter { it.channelId == channel.id }.sortedBy { it.start } }
        val row = rows.indexOfFirst { list -> list.first { it.start.toEpochMilli() > now }.series }
        val next = rows[row].first { it.start.toEpochMilli() > now }
        guideLoaded()
        fake.press(Key.DirectionDown, row)
        fake.press(Key.DirectionRight)
        until("the focused programme") { runCatching { fake.node("guide-focused") .fetchSemanticsNode() }.isSuccess }
        fake.press(Key.DirectionCenter)
        fake.waitFor("program-record")
        fake.shot("97-programme")
        click("program-series")
        fake.waitFor("option-new")
        click("option-keep")
        fake.shot("98-series-options")
        click("options-confirm")
        // The server plans the single episodes a moment after the series itself.
        until("planned") { live.seriesTimers.isNotEmpty() && live.timers.isNotEmpty() }
        assertEquals("1", live.seriesTimers.values.single()["KeepUpTo"].toString())
        compose.runOnUiThread { app.open(Destination.Recordings(profile.id)) }
        fake.waitFor("row-series-recordings")
        fake.waitFor("row-planned")
        fake.shot("99-recordings")
        click("series-${next.name}")
        click("series-cancel")
        until("cancelled") { live.seriesTimers.isEmpty() && live.timers.isEmpty() }
        fake.waitGone("row-series-recordings")
        fake.back()
        fake.waitFor("guide-grid")
    }

    @Test
    fun `flipping through channels opens one tuner at a time, and leaving gives it back`() {
        live.tuners = 1
        start(Destination.LiveTv(profile.id))
        fake.waitFor("row-on-now")
        compose.runOnUiThread { app.open(Destination.LivePlayer(profile.id, live.channels[0].id)) }
        fake.waitFor("live-player")
        until("first channel") { live.open.isNotEmpty() }
        fake.press(Key.ChannelUp, 3)
        fake.node("live-card-channel").assertTextContains(live.channels[3].name, substring = true)
        until("last channel") { known().lastChannel == live.channels[3].id }
        assertFalse("the ones between were never opened", jellyfin.requests.any { "PlaybackInfo" in it && (live.channels[1].id in it.replace("-", "") || live.channels[2].id in it.replace("-", "")) })
        assertEquals(1, live.mostOpen)
        compose.runOnUiThread { app.liveGuide(profile.id) }
        fake.waitFor("guide-grid")
        until("tuner free") { live.open.isEmpty() }
        fake.back()
        fake.waitFor("live-tv")
        fake.waitFor("button-last-channel")
    }

    @Test
    fun `the proxy session ends while watching - sign in once more, then the same channel`() {
        start(Destination.LivePlayer(profile.id, live.channels[1].id))
        fake.waitFor("live-player")
        until("tuned") { live.open.isNotEmpty() }
        expire()
        until("asked") { app.destination.value is Destination.SignInAgain }
        assertEquals(Destination.LivePlayer(profile.id, live.channels[1].id), (app.destination.value as Destination.SignInAgain).returnTo)
    }

    @Test
    fun `the card, the number keys, the channel list and what a broken channel says`() {
        val now = System.currentTimeMillis()
        fun program(channel: String, title: String, from: Long, to: Long) = Program("$channel-$title", channel, null, title, null, 2, 5, null, now + from * 60_000, now + to * 60_000, null, emptySet(), null, true)
        val channels = listOf("Kanal Eins", "Zweites", "Sport 1", "Radio Eins").mapIndexed { i, name ->
            Channel("c$i", name, "${i + 1}", null, i == 1, i == 3, program("c$i", "Sendung ${i + 1}", -30, 30))
        }
        val ui = androidx.compose.runtime.mutableStateOf(LiveUi(channels[0], "", channels[0].now, program("c0", "Tagesschau", 30, 45), now))
        val chosen = mutableListOf<String>()
        var backs = 0
        compose.setContent {
            FoyarrTheme {
                LivePlayerScreen(
                    ui.value, channels, Images(fake.container.imageLoader) { _, _, _ -> null }, onChannel = { chosen += it.id; ui.value = ui.value.copy(channel = it, now = it.now) },
                    onPause = {}, onRetry = { chosen += "retry" }, onBack = { backs++ },
                    surface = { Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF20405A), Color(0xFF7A5A30))))) },
                )
            }
        }
        compose.waitForIdle()
        fun key(key: Key) { compose.onRoot().performKeyInput { pressKey(key) }; compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/100-live-player.png")
        key(Key.DirectionUp)
        key(Key.DirectionUp)
        key(Key.DirectionUp) // after the last TV channel comes the first; radio is on its own
        key(Key.DirectionDown)
        assertEquals(listOf("c1", "c2", "c0", "c2"), chosen)
        key(Key.Two)
        fake.waitFor("live-number")
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertEquals("c1", chosen.last())
        key(Key.DirectionLeft)
        fake.waitFor("live-channel-Zweites")
        fake.node("live-channel-Zweites").assertIsFocused()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/101-live-channels.png")
        fake.back()
        fake.waitGone("item-menu")
        ui.value = ui.value.copy(failure = io.github.blackrelaxoo.foyarr.core.player.PlaybackSession.Failure.UNAVAILABLE)
        fake.waitFor("live-failed")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/102-live-failed.png")
        key(Key.DirectionCenter)
        assertEquals("retry", chosen.last())
        fake.back()
        assertEquals(1, backs)
    }

    @Test
    fun `the focus in the guide follows the time`() {
        val half = GuideGrid.STEP_MS
        val t = 1_000 * half
        fun program(id: String, from: Long, to: Long) = Program(id, "c", null, id, null, null, null, null, from, to, null, emptySet())
        val a = listOf(program("a", t - half, t + half), program("b", t + half, t + 6 * half), program("c", t + 6 * half, t + 7 * half))
        val b = listOf(program("x", t, t + 2 * half), program("y", t + 2 * half, t + 9 * half))
        var grid = GuideGrid.at(t + 60_000)
        assertEquals("a", grid.focused(a)!!.id)
        assertNull("the first programme: the rail opens", grid.left(a))
        grid = grid.right(a)
        assertEquals("b", grid.focused(a)!!.id)
        assertEquals("same time one channel down", "x", grid.down(2).focused(b)!!.id)
        assertNull(grid.up())
        val later = grid.right(a)
        assertEquals("c" to t + 6 * half, later.focused(a)!!.id to later.windowMs)
        assertEquals("b", later.left(a)!!.focused(a)!!.id)
        assertEquals("without programmes by half an hour", t + 60_000 + half, GuideGrid.at(t + 60_000).right(null).atMs)
        assertEquals("time goes on", t + half, GuideGrid.at(t).tick(t + half + 5).windowMs)
        assertEquals("not into the past", t, GuideGrid.at(t).jump(0).windowMs)
        fun channel(id: String, number: String) = Channel(id, id, number, null, false, false, null)
        val channels = listOf(channel("a", "2.1"), channel("b", "2"), channel("c", "11.3"))
        assertEquals("b", LiveZapper.numbered(channels, "02")!!.id)
        assertEquals("c", LiveZapper.numbered(channels, "11")!!.id)
        assertNull(LiveZapper.numbered(channels, "7"))
    }
}
