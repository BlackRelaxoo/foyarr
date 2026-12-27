package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.home.SilentTrailer
import io.github.blackrelaxoo.foyarr.home.SilentTrailers
import io.github.blackrelaxoo.foyarr.home.SpeedMeter
import io.github.blackrelaxoo.foyarr.home.TRAILER_REST_MS
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Silent trailers (N5), "Coming soon" (N11) and low-power mode (W22). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class ComfortTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val fake = AppOnFakeServer(compose, FakeJellyfin().apply { generate(films = 5, series = 3) })
    private val profile = fake.addProfile("demo")
    private val settings get() = fake.container.settings

    @After fun close() = fake.close()

    private fun airs(id: Int, series: FakeJellyfin.Item, days: Long, number: Int) = FakeJellyfin.Item(
        "e9$id".padEnd(32, '0'), "Folge $number", type = "Episode", seriesId = series.id, seasonNumber = 4, episodeNumber = number,
        missing = true, premiere = LocalDate.now().plusDays(days).atTime(12, 0).toInstant(ZoneOffset.UTC), libraryId = series.libraryId,
    )

    @Test
    fun `coming soon - by day, from the Series page to the series and back`() {
        val series = fake.jellyfin.items.filter { it.type == "Series" }
        fake.jellyfin.items += listOf(airs(1, series[0], 0, 5), airs(2, series[1], 1, 2), airs(3, series[0], 7, 6), airs(4, series[0], -3, 4))
        fake.show()
        val app = ViewModelProvider(compose.activity)[AppViewModel::class.java]
        compose.runOnUiThread { app.choose(profile) }
        fake.waitFor("home")
        compose.runOnUiThread { app.go(Destination.Page(profile.id, io.github.blackrelaxoo.foyarr.core.data.home.PageScope.SERIES)) }
        fake.waitFor("button-coming-soon")
        fake.shot("88-series-page")
        compose.runOnUiThread { app.open(Destination.ComingSoon(profile.id)) }
        fake.waitFor("coming-${LocalDate.now()}")
        fake.node("coming-${LocalDate.now().plusDays(1)}").assertExists()
        fake.node("coming-${LocalDate.now().minusDays(3)}").assertDoesNotExist()
        fake.shot("89-coming-soon")
        fake.press(Key.DirectionDown)
        fake.press(Key.DirectionCenter)
        assertEquals(series[1].id, (app.destination.value as Destination.Details).itemId)
        fake.back()
        assertEquals(Destination.ComingSoon(profile.id), app.destination.value)
        fake.back()
        assertTrue(app.destination.value is Destination.Page)
    }

    @Test
    fun `coming soon - hidden when Jellyfin knows of nothing`() {
        fake.show()
        val app = ViewModelProvider(compose.activity)[AppViewModel::class.java]
        compose.runOnUiThread { app.choose(profile) }
        compose.runOnUiThread { app.go(Destination.Page(profile.id, io.github.blackrelaxoo.foyarr.core.data.home.PageScope.SERIES)) }
        fake.waitFor("button-az")
        compose.idleUntil { fake.jellyfin.requests.any { "/Shows/Upcoming" in it } }
        compose.waitForIdle()
        fake.node("button-coming-soon").assertDoesNotExist()
    }

    private fun film(id: String) = MediaItem(id, "Perihel", ItemKind.MOVIE, backdrop = ImageRef(id, "Backdrop", "t"))

    @Test
    fun `a trailer is looked for after two seconds of rest, once`() {
        val asked = mutableListOf<String>()
        compose.mainClock.autoAdvance = false
        compose.setContent { SilentTrailer(film("a1"), { asked += it.id; null }) { error("no player without a trailer") } }
        compose.mainClock.advanceTimeBy(TRAILER_REST_MS - 100)
        assertTrue(asked.isEmpty())
        compose.mainClock.advanceTimeBy(200)
        assertEquals(listOf("a1"), asked)
    }

    @Test
    fun `only trailers the TV plays as they are - the server never converts one`() = runBlocking<Unit> {
        val film = fake.jellyfin.items.first { it.type == "Movie" }
        val trailers = SilentTrailers(fake.container, profile)
        assertNull("no trailer", trailers.find(film(film.id)))
        val id = "b7".padEnd(32, '0')
        fake.jellyfin.items += FakeJellyfin.Item(id, "Trailer", type = "Trailer", runTimeTicks = 1_200_000_000, videoCodec = "mpeg1video")
        fake.jellyfin.items[fake.jellyfin.items.indexOf(film)] = film.copy(localTrailers = listOf(id))
        assertNull("would be converted", trailers.find(film(film.id)))
        fake.jellyfin.items.replaceAll { if (it.id == id) it.copy(videoCodec = "h264") else it }
        assertNotNull(fake.container.library(profile)!!.localTrailer(film.id))
        assertTrue("nothing is reported as watched", fake.jellyfin.reports.isEmpty())
    }

    @Test
    fun `low-power mode switches on after three misses, says so once and can be undone`() {
        val speed = SpeedMeter(settings, store = { it.run() })
        assertFalse(settings.device.value.reduceMotion)
        repeat(2) { speed.frames(100, 20) }
        assertFalse(speed.switchedToLowPower.value)
        speed.frames(100, 20)
        assertTrue(speed.switchedToLowPower.value)
        assertTrue(settings.device.value.reduceMotion && settings.device.value.smallImages)
        assertTrue("no video behind the menus then", fake.container.weak(settings.device.value))
        assertTrue(fake.container.images()!!.url(ImageRef("a", "Primary", "t"), 300, 450).contains("fillWidth=200"))
        speed.answered(keep = false)
        assertFalse(settings.device.value.reduceMotion || settings.device.value.smallImages)
        repeat(6) { speed.frames(100, 20) }
        assertFalse("never again by itself", speed.switchedToLowPower.value || settings.device.value.smallImages)
    }
}
