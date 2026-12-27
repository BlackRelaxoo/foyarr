package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Photo albums and the slideshow, against a server that answers like Jellyfin 12. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class PhotoScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val jellyfin = FakeJellyfin().apply { addPhotos() }
    private val fake = AppOnFakeServer(compose, jellyfin)
    private val profile = fake.addProfile("demo")
    private val app get() = ViewModelProvider(compose.activity)[AppViewModel::class.java]

    @After fun close() = fake.close()

    private fun start(destination: Destination) {
        fake.paint(960, 640)
        fake.show()
        compose.runOnUiThread { app.section(profile.id, destination) }
        compose.waitForIdle()
    }

    private fun click(tag: String) {
        fake.waitFor(tag)
        compose.onNodeWithTag(tag, useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    private fun tile(name: String) = compose.waitUntil("tile $name", 15_000) { compose.onAllNodes(androidx.compose.ui.test.hasText(name), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun shown() = fake.node("slideshow").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()

    private fun shows(name: String) = compose.waitUntil("$name instead of ${runCatching { shown() }.getOrNull()}", 15_000) { compose.waitForIdle(); shown() == name }

    @Test
    fun `a single photo library opens at once, its slideshow runs through everything`() {
        start(Destination.Home(profile.id))
        compose.waitUntil("found", 15_000) { compose.waitForIdle(); fake.container.settings.profile(profile.id).value.photos }
        click("rail-photos")
        fake.waitFor("media-slideshow")
        tile("City at Night")
        fake.shot("118-photos")
        click("media-slideshow")
        fake.waitFor("slideshow")
        shows("Garden 1")
        fake.node("rail-photos").assertDoesNotExist()
        fake.node("slideshow").assertIsFocused()
        fake.shot("119-slideshow")
        // The next one comes by itself.
        compose.waitUntil("the next photo", 60_000) { compose.mainClock.advanceTimeBy(500); compose.waitForIdle(); shown() != "Garden 1" }
        fake.back()
        fake.waitFor("media-slideshow")
    }

    @Test
    fun `by hand from one photo, with the options`() {
        val album = jellyfin.item("City at Night").id
        start(Destination.Slideshow(profile.id, album, jellyfin.item("City at Night 2").id))
        shows("City at Night 2")
        fake.press(Key.DirectionRight)
        shows("City at Night 3")
        fake.press(Key.DirectionLeft, 3)
        shows("City at Night 4")
        fake.press(Key.DirectionDown)
        fake.waitFor("photos-duration")
        fake.shot("120-slideshow-options")
        click("photos-duration")
        click("seconds-20")
        assertEquals(20, fake.container.settings.profile(profile.id).value.slideshowSeconds)
        fake.waitGone("seconds-20")
        fake.node("slideshow").assertIsFocused()
        fake.press(Key.DirectionDown)
        click("photos-favourite")
        compose.waitUntil("favourite", 15_000) { compose.waitForIdle(); jellyfin.data("demo", "City at Night 4").favorite }
        fake.press(Key.DirectionDown)
        click("photos-random")
        assertTrue(fake.container.settings.profile(profile.id).value.slideshowRandom)
        shows("City at Night 4")
        fake.back()
        fake.waitGone("slideshow")
    }

    @Test
    fun `an album, and one photo of it`() {
        start(Destination.Photos(profile.id))
        fake.waitFor("media-slideshow")
        val album = jellyfin.item("Lake in Summer")
        compose.runOnUiThread { app.open(Destination.Photos(profile.id, io.github.blackrelaxoo.foyarr.core.data.library.MediaItem(id = album.id, name = album.name, kind = io.github.blackrelaxoo.foyarr.core.data.library.ItemKind.FOLDER))) }
        compose.waitForIdle()
        fake.waitFor("media-slideshow")
        tile("Lake in Summer 2")
        fake.shot("121-photo-album")
        // OK on a photo opens that one, not the slideshow of all.
        fake.press(Key.DirectionRight)
        fake.press(Key.DirectionCenter)
        fake.waitFor("slideshow")
        shows("Lake in Summer 2")
        fake.back()
        tile("Lake in Summer 2")
        fake.back()
        fake.waitFor("media-slideshow")
    }

    @Test
    fun `an empty folder says so`() {
        start(Destination.Slideshow(profile.id, jellyfin.item("Perihel").id))
        compose.waitUntil("said", 15_000) { compose.onAllNodes(androidx.compose.ui.test.hasText(compose.activity.getString(R.string.photos_none)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }
}
