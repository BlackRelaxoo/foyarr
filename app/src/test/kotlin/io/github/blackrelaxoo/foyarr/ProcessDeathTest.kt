package io.github.blackrelaxoo.foyarr

import io.github.blackrelaxoo.foyarr.core.data.seerr.SeerrKind
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.input.key.Key
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.music.MusicList
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Hardening (docs/AUDIT.md, stability): Android ends the app in the background, and the person comes
 * back. Android hands the saved state of the old screen to a new process with none of the app's
 * objects left. From every screen the app must come up again without a crash: on the picker, whatever
 * "When the app starts" says, and with the same profile chosen again where that person was.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class ProcessDeathTest : FocusOnTv() {
    private val crashes = CopyOnWriteArrayList<Throwable>()
    private var before: Thread.UncaughtExceptionHandler? = null

    @Before fun watchCrashes() {
        before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> crashes += error }
    }

    @After fun handlerBack() = Thread.setDefaultUncaughtExceptionHandler(before)

    private fun screens(): List<Destination> = listOf(
        Destination.Home(profile.id),
        Destination.Page(profile.id, PageScope.FILMS),
        Destination.ComingSoon(profile.id),
        Destination.MyList(profile.id),
        Destination.Discover(profile.id),
        Destination.Outside(profile.id, SeerrKind.FILM, 603),
        Destination.SeerrSignIn(profile.id, Destination.Settings(profile.id, Destination.Home(profile.id), seerr = true)),
        Destination.Search(profile.id, "Xanten"),
        Destination.Details(profile.id, film().id),
        Destination.Details(profile.id, jellyfin.item("Xanten").id),
        Destination.Genres(profile.id, films = true),
        Destination.Browse(profile.id, films = true),
        Destination.MyMedia(profile.id),
        Destination.LiveTv(profile.id),
        Destination.Guide(profile.id),
        Destination.Recordings(profile.id),
        Destination.Music(profile.id),
        Destination.MusicLists(profile.id, MusicList.ALBUMS),
        Destination.Photos(profile.id),
        Destination.Settings(profile.id, Destination.Home(profile.id)),
        Destination.Diagnostics(Destination.Home(profile.id)),
        Destination.Servers,
        Destination.Advanced(),
        Destination.ProfileMenu(profile.id), Destination.ChoosePicture(profile.id),
        Destination.Pin(profile.id, PinPurpose.CHOOSE),
        Destination.Profiles(profile.id),
    )

    @Test
    fun `the app comes back from every screen`() {
        fake.show()
        screens().forEach { screen ->
            compose.runOnUiThread { if (screen is ProfileScreen) app.section(profile.id, screen) else app.go(screen) }
            compose.waitForIdle()
            repeat(4) { Thread.sleep(25); compose.waitForIdle() }
            fake.press(Key.DirectionDown, 2)
            // What Android keeps when it ends the process: only this, as bytes.
            val saved = Bundle()
            compose.runOnUiThread {
                android.app.Instrumentation().callActivityOnSaveInstanceState(compose.activity, saved)
                // Saving counts as leaving the screen; the next round needs this one again.
                (compose.activity.lifecycle as LifecycleRegistry).currentState = Lifecycle.State.RESUMED
            }
            val kept = fake.throughParcel(saved)
            compose.runOnUiThread {
                val again = Robolectric.buildActivity(ComponentActivity::class.java)
                again.create(kept)
                again.get().setContent { FoyarrTheme { FoyarrAppUi(fake.container) } }
                again.start().restoreInstanceState(kept).resume().visible()
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                val restored = ViewModelProvider(again.get())[AppViewModel::class.java]
                assertEquals("after $screen", Destination.Profiles(profile.id), restored.destination.value)
                // The place of someone who was in: nobody is on the picker and in its sign-in screens.
                restored.choose(profile)
                val inside = when (screen) {
                    is ProfileScreen, is Destination.Diagnostics -> screen
                    // Its phone is gone: back on the page it was opened from.
                    is Destination.SeerrSignIn -> screen.returnTo
                    else -> Destination.Home(profile.id)
                }
                assertEquals("the same profile again", inside, restored.destination.value)
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                again.pause().stop().destroy()
            }
            compose.waitForIdle()
            assertEquals("after $screen", emptyList<Throwable>(), crashes.toList())
        }
    }
}
