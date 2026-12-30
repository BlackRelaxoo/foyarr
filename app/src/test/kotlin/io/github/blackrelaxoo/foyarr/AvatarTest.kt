package io.github.blackrelaxoo.foyarr

import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.profiles.Avatar
import io.github.blackrelaxoo.foyarr.profiles.AvatarChoice
import io.github.blackrelaxoo.foyarr.profiles.AvatarColour
import io.github.blackrelaxoo.foyarr.profiles.AvatarDrawing
import io.github.blackrelaxoo.foyarr.profiles.AvatarGround
import io.github.blackrelaxoo.foyarr.profiles.AvatarGroup
import io.github.blackrelaxoo.foyarr.profiles.AvatarSaved
import io.github.blackrelaxoo.foyarr.profiles.forKids
import io.github.blackrelaxoo.foyarr.profiles.shapesOf
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Foyarr's own profile pictures (milestone 6, phase D), against the fake Jellyfin. On the JVM, not on a TV. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class AvatarTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val jellyfin = FakeJellyfin()
    private val fake = AppOnFakeServer(compose, jellyfin)
    private val container = fake.container
    private val app get() = ViewModelProvider(compose.activity)[AppViewModel::class.java]

    @After fun close() = fake.close()

    private fun now(profile: Profile) = container.profiles.profiles.value.first { it.id == profile.id }
    private fun open(to: Destination) {
        compose.runOnUiThread { app.go(to) }
        compose.waitForIdle()
    }

    private fun click(tag: String) {
        fake.node(tag).performClick()
        compose.waitForIdle()
    }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag), true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `the pictures - about 24, a third of them funny, more for kids, all different and in three colours`() {
        assertEquals(mapOf(AvatarGroup.CALM to 16, AvatarGroup.FUNNY to 8, AvatarGroup.KIDS to 8), Avatar.entries.groupingBy { it.group }.eachCount())
        val drawn = Avatar.entries.associateWith { avatar ->
            val bitmap = AvatarDrawing.bitmap(AvatarChoice(avatar), 100).asAndroidBitmap()
            IntArray(100 * 100).also { bitmap.getPixels(it, 0, 100, 0, 0, 100, 100) }
        }
        val three = listOf(0x000000, 0xF4ECDF, 0xD6B98A)
        drawn.forEach { (avatar, pixels) ->
            val counts = pixels.toList().groupingBy { it and 0xFFFFFF }.eachCount()
            assertTrue("$avatar shows something", three.drop(1).sumOf { counts[it] ?: 0 } > 900)
            assertTrue("$avatar uses light and champagne", three.drop(1).all { (counts[it] ?: 0) > 20 })
            assertTrue("$avatar: only the three colours, apart from the soft edges", three.sumOf { counts[it] ?: 0 } > 8_000)
        }
        assertEquals(drawn.size, drawn.values.map { it.contentHashCode() }.toSet().size)
        assertTrue(Avatar.entries.all { avatar -> shapesOf(avatar).none { it.path.isBlank() } })
        // The ground is behind the picture and in its cut-outs.
        val night = AvatarDrawing.bitmap(AvatarChoice(Avatar.FOX, AvatarGround.NIGHT), 100).asAndroidBitmap()
        assertEquals(0xFF16233A.toInt(), night.getPixel(2, 50))
        assertTrue(shapesOf(Avatar.FOX).any { it.colour == AvatarColour.GROUND })
    }

    @Test
    fun `kids never get the ones with a wink`() {
        assertFalse(Avatar.PIG.forKids)
        assertTrue(Avatar.entries.filter { it.group == AvatarGroup.FUNNY }.none { it.forKids })
        assertTrue(Avatar.entries.filter { it.group == AvatarGroup.KIDS }.all { it.forKids })
    }

    @Test
    fun `what is stored, and a picture a later version may have`() {
        val choice = AvatarChoice(Avatar.OWL, AvatarGround.PLUM)
        assertEquals("OWL/PLUM", choice.toString())
        assertEquals(choice, AvatarChoice.of("OWL/PLUM"))
        assertEquals(AvatarChoice(Avatar.OWL), AvatarChoice.of("OWL/RAINBOW"))
        assertNull(AvatarChoice.of("DRAGON/BLACK"))
        assertNull(AvatarChoice.of(null))
    }

    @Test
    fun `from the options - picture, colour, saved in Jellyfin too, and shown where the profile is`() {
        val sam = fake.addProfile("demo", name = "Sam")
        fake.show()
        fake.waitFor("home")
        open(Destination.ProfileMenu(sam.id))
        click("menu-picture")
        fake.node("avatar-REEL").assertIsFocused()
        fake.shot("97-avatars-en")
        fake.press(Key.DirectionRight, 3)
        fake.node("avatar-FOX").assertIsFocused()
        fake.node("avatar-name").assertTextContains("Fox")
        fake.press(Key.DirectionCenter)
        fake.node("ground-BLACK").assertIsFocused()
        assertNull("nothing is stored after the first step", now(sam).avatar)
        fake.press(Key.DirectionRight)
        fake.shot("98-avatar-colours-en")
        // Back leads to the picture again.
        fake.back()
        compose.waitForIdle()
        fake.node("avatar-FOX").assertIsFocused()
        fake.press(Key.DirectionCenter)
        fake.press(Key.DirectionRight)
        fake.press(Key.DirectionCenter)
        fake.waitFor("menu-picture")

        val stored = now(sam)
        assertEquals("FOX/NIGHT", stored.avatar)
        assertEquals(stored.imageTag, stored.avatarTag)
        assertEquals("tag1", stored.imageTag)
        val png = jellyfin.userPictures.getValue(sam.id).second
        assertArrayEquals(AvatarDrawing.png(AvatarChoice(Avatar.FOX, AvatarGround.NIGHT)), png)
        BitmapFactory.decodeByteArray(png, 0, png.size).let { assertEquals(512 to 512, it.width to it.height) }

        open(Destination.Profiles(sam.id))
        fake.waitFor("profiles")
        fake.shot("99-profiles-avatar-en")
        // The next picture gets a new tag, so nobody keeps showing the old one.
        assertEquals(AvatarSaved.EVERYWHERE, runBlocking { app.choosePicture(now(sam), AvatarChoice(Avatar.OWL)) })
        assertEquals("tag2", now(sam).imageTag)
    }

    @Test
    fun `a picture from Jellyfin stays until another one is chosen, and the screen says that it replaces it`() {
        jellyfin.users.replaceAll { if (it.name == "demo") it.copy(hasImage = true) else it }
        val sam = fake.addProfile("demo", name = "Sam").let { container.profiles.save(it.copy(imageTag = "own"), container.profiles.token(it.id)!!) }
        fake.show()
        fake.waitFor("home")
        open(Destination.ChoosePicture(sam.id))
        click("avatar-MOON")
        fake.node("avatar-hint").assertTextContains("This replaces your picture in Jellyfin", substring = true)
        fake.back()
        compose.waitForIdle()
        fake.back()
        fake.waitFor("menu-picture")
        assertEquals("own", now(sam).imageTag)
        assertNull(now(sam).avatar)
        assertTrue(jellyfin.userPictures.isEmpty())
    }

    @Test
    fun `a server that does not allow it, and one that is away - only on this TV, and it says so`() {
        jellyfin.users.replaceAll { if (it.name == "demo") it.copy(ownSettings = false) else it }
        val sam = fake.addProfile("demo", name = "Sam")
        fake.show()
        fake.waitFor("home")
        open(Destination.ChoosePicture(sam.id))
        click("avatar-CAT")
        click("ground-PLUM")
        fake.waitFor("avatar-problem")
        fake.node("avatar-problem").assertTextContains("does not let you change your picture", substring = true)
        fake.node("avatar-done").assertIsFocused()
        fake.shot("100-avatar-only-here-en")
        assertEquals("CAT/PLUM", now(sam).avatar)
        assertNull(now(sam).avatarTag)
        fake.press(Key.DirectionCenter)
        fake.waitFor("menu-picture")

        jellyfin.unreachable = true
        assertEquals(AvatarSaved.NO_ANSWER, runBlocking { app.choosePicture(now(sam), AvatarChoice(Avatar.DOG)) })
        assertEquals("DOG/BLACK", now(sam).avatar)
        assertTrue(jellyfin.userPictures.isEmpty())
    }

    @Test
    fun `after adding a profile - offered once, not to somebody who has a picture`() {
        val sam = fake.addProfile("demo", name = "Sam")
        fake.show()
        fake.waitFor("home")
        compose.runOnUiThread { app.profileAdded(sam) }
        fake.waitFor("avatars")
        fake.node("avatar-title").assertTextContains("A picture for Sam")
        fake.press(Key.DirectionUp)
        fake.node("avatar-later").assertIsFocused()
        fake.press(Key.DirectionCenter)
        fake.waitFor("profiles")
        assertNull(now(sam).avatar)

        compose.runOnUiThread { app.profileAdded(sam.copy(imageTag = "own")) }
        compose.waitForIdle()
        assertEquals(Destination.Profiles(sam.id), app.destination.value)
    }

    @Test
    @Config(sdk = [35], qualifiers = "de-w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
    fun `a kids' profile - its own ones first, none with a wink, and a cigar goes when it becomes one`() {
        val mia = fake.addProfile("demo", name = "Mia")
        fake.show()
        fake.waitFor("home")
        assertEquals(AvatarSaved.EVERYWHERE, runBlocking { app.choosePicture(mia, AvatarChoice(Avatar.PIG, AvatarGround.FOREST)) })
        container.settings.updateProfile(mia.id) { it.copy(kids = true) }
        open(Destination.ChoosePicture(mia.id))
        fake.node("avatar-BEAR").assertIsFocused()
        assertFalse(has("avatar-PIG"))
        assertFalse(has("avatar-CUP"))
        assertTrue(has("avatar-MOON"))
        fake.shot("101-avatars-kids-de")
        container.profiles.setPin(mia.id, "1234")
        open(Destination.ProfileMenu(mia.id))
        fake.shot("103-profile-options-de")

        container.settings.updateProfile(mia.id) { it.copy(kids = false) }
        container.profiles.setPin(mia.id, "1234")
        val adult = fake.addProfile("alex", name = "Alex")
        container.profiles.setPin(adult.id, "4321")
        jellyfin.users.replaceAll { if (it.name == "alex") it.copy(admin = true) else it }
        compose.runOnUiThread { app.unlocked(now(mia), PinPurpose.KIDS_ON) }
        compose.waitUntil(15_000) { compose.waitForIdle(); now(mia).avatar == "BEAR/FOREST" }
        assertNotEquals(null, now(mia).avatarTag)
    }

    @Test
    fun `signing in again - the picture stays, unless Jellyfin has another one since`() {
        val sam = fake.addProfile("demo", name = "Sam")
        val token = container.profiles.token(sam.id)!!
        container.profiles.setAvatar(sam.id, "FOX/BLACK", "tag1")
        assertEquals("FOX/BLACK", container.profiles.save(sam.copy(imageTag = "tag1"), token).avatar)
        container.profiles.save(sam.copy(imageTag = "photo"), token).let {
            assertNull(it.avatar)
            assertEquals("photo", it.imageTag)
        }
        // One that never got to Jellyfin is this TV's own.
        container.profiles.setAvatar(sam.id, "FOX/BLACK", null)
        assertEquals("FOX/BLACK", container.profiles.save(sam.copy(imageTag = "photo"), token).avatar)
    }

    @Test
    fun `the last rows can be reached`() {
        val sam = fake.addProfile("demo", name = "Sam")
        fake.show()
        fake.waitFor("home")
        open(Destination.ChoosePicture(sam.id))
        fake.press(Key.DirectionDown, 3)
        fake.node("avatar-BEAR").assertIsFocused()
        fake.shot("102-avatars-end-en")
        fake.node("avatar-CHICK").performScrollTo()
    }
}
