package io.github.blackrelaxoo.foyarr

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.SearchResults
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.settings.StartScreen
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.search.SystemRequest
import io.github.blackrelaxoo.foyarr.search.SystemSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Milestone 3, phase C: the TV's own search (classic Android TV). On the JVM, not on a TV. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class SystemSearchTest {
    private val store = object : SecretStore {
        val map = HashMap<String, ByteArray>()
        override fun get(name: String) = map[name]
        override fun put(name: String, value: ByteArray) { map[name] = value }
        override fun remove(name: String) { map.remove(name) }
    }

    private val id1 = "0123456789abcdef0123456789abcdef"
    private val id2 = "fedcba9876543210fedcba9876543210"

    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun reset() = Dispatchers.resetMain()

    private fun container() = AppContainer(ApplicationProvider.getApplicationContext(), store).apply {
        servers.save(ServerConfig(ServerAddress.parse("https://localhost:1")!!, id = "home"))
        profiles.save(Profile("a", "home", "Sam"), "token-a")
        profiles.save(Profile("b", "home", "Alex"), "token-b")
    }

    @Test
    fun `results - films, series and episodes with year, length and picture, people left out`() {
        val results = SearchResults(
            films = listOf(MediaItem(id1, "Perihel", ItemKind.MOVIE, year = 2025, runTimeTicks = 76_800_000_000, poster = ImageRef(id1, "Primary", "t1"))),
            episodes = listOf(MediaItem(id2, "Ebbe", ItemKind.EPISODE, seriesName = "Stille See", seasonNumber = 2, episodeNumber = 4)),
            people = listOf(MediaItem("p", "Mara Lind", ItemKind.PERSON)),
        )
        val rows = SystemSearch.rows(results) { "content://pictures/${it.itemId}" }
        assertEquals(2, rows.size)
        assertEquals(listOf(0L, "Perihel", "2025", "content://pictures/$id1", 2025, 7_680_000L, id1), rows[0].toList())
        assertEquals(listOf(1L, "Ebbe", "Stille See · S2 E4", null, null, null, id2), rows[1].toList())
    }

    @Test
    fun `pictures only for Jellyfin ids and the picture types of the results`() {
        assertEquals(ImageRef(id1, "Primary", "t"), SystemSearch.imageRef(id1, "Primary", "t"))
        assertNull(SystemSearch.imageRef("../Users", "Primary", "t"))
        assertNull(SystemSearch.imageRef(id1, "../../System/Info", "t"))
        assertNull(SystemSearch.imageRef(id1, "Primary", null))
    }

    @Test
    fun `the TV's search speaks for the last profile, never one with a PIN, and only when switched on`() {
        val c = container()
        assertNull(SystemSearch.profile(c))
        c.profiles.markUsed("b")
        assertEquals("b", SystemSearch.profile(c)?.id)
        c.profiles.setPin("b", "1234")
        assertNull(SystemSearch.profile(c))
        c.profiles.setPin("b", null)
        c.settings.updateDevice { it.copy(systemSearch = false) }
        assertNull(SystemSearch.profile(c))
    }

    @Test
    fun `intents - a result opens a title, a search opens search, anything else is ignored`() {
        assertEquals(SystemRequest.Item(id1), SystemRequest.from(Intent.ACTION_VIEW, Uri.parse("foyarr://item/$id1"), null))
        assertNull(SystemRequest.from(Intent.ACTION_VIEW, Uri.parse("foyarr://item/not-an-id"), null))
        assertNull(SystemRequest.from(Intent.ACTION_VIEW, Uri.parse("https://example.com/item/$id1"), null))
        assertEquals(SystemRequest.Search("perihel"), SystemRequest.from(Intent.ACTION_SEARCH, null, " perihel "))
        assertNull(SystemRequest.from(Intent.ACTION_MAIN, null, null))
    }

    @Test
    fun `a result always asks who is watching first, whatever the settings say`() {
        for (screen in StartScreen.entries) {
            val c = container()
            c.profiles.markUsed("b")
            c.settings.updateDevice { it.copy(startScreen = screen) }
            // Android starts Foyarr for the result.
            c.systemRequests.value = SystemRequest.Item(id1)
            val app = AppViewModel(c)
            assertEquals(Destination.Profiles("b"), app.destination.value)
            assertNull("nobody is in", c.activeProfileId)
            assertNull(c.systemRequests.value)
            app.choose(c.profiles.profiles.value.first { it.id == "a" })
            assertEquals("in the chosen profile, not the last one", Destination.Details("a", id1), app.destination.value)
            assertNull(app.wanted)
            app.back("a")
            assertEquals(Destination.Home("a"), app.destination.value)
        }
    }

    @Test
    fun `with one profile too, and a search text goes the same way`() {
        val c = container()
        c.profiles.remove("b")
        val app = AppViewModel(c)
        assertEquals(Destination.Home("a"), app.destination.value)
        c.systemRequests.value = SystemRequest.Search("perihel")
        assertEquals(Destination.Profiles("a"), app.destination.value)
        app.choose(c.profiles.profiles.value.single())
        assertEquals(Destination.Search("a", "perihel"), app.destination.value)
    }

    @Test
    fun `a profile with a PIN opens the title after the PIN, and Back from the PIN keeps it`() {
        val c = container()
        c.profiles.markUsed("a")
        c.profiles.setPin("b", "1234")
        val app = AppViewModel(c)
        c.systemRequests.value = SystemRequest.Item(id1)
        val locked = c.profiles.profiles.value.first { it.id == "b" }
        app.choose(locked)
        val pin = Destination.Pin("b", PinPurpose.UNLOCK)
        assertEquals(pin, app.destination.value)
        app.leavePin(pin)
        assertEquals(Destination.Profiles("b"), app.destination.value)
        app.choose(locked)
        app.unlocked(locked, PinPurpose.UNLOCK)
        assertEquals(Destination.Details("b", id1), app.destination.value)
    }

    @Test
    fun `left without a choice it is forgotten, and a second result replaces the first`() {
        val c = container()
        val app = AppViewModel(c)
        c.systemRequests.value = SystemRequest.Item(id1)
        app.forgetWanted()
        app.choose(c.profiles.profiles.value.first())
        assertEquals(Destination.Home("a"), app.destination.value)
        c.systemRequests.value = SystemRequest.Item(id1)
        c.systemRequests.value = SystemRequest.Item(id2)
        app.choose(c.profiles.profiles.value.first())
        assertEquals(Destination.Details("a", id2), app.destination.value)
    }

    @Test
    fun `a profile on another server gets its home and is told so`() {
        val c = container()
        c.servers.save(ServerConfig(ServerAddress.parse("https://localhost:2")!!, id = "away"))
        c.profiles.save(Profile("c", "away", "Robin"), "token-c")
        c.servers.select("home")
        c.profiles.markUsed("a")
        val app = AppViewModel(c)
        c.systemRequests.value = SystemRequest.Item(id1)
        app.choose(c.profiles.profiles.value.first { it.id == "c" })
        assertEquals(Destination.Home("c"), app.destination.value)
        assertEquals("Robin", app.notFor)
    }

    @Test
    fun `a sign-in is left alone, the title waits until it is done`() {
        val c = container()
        val app = AppViewModel(c)
        app.go(Destination.AddProfile)
        c.systemRequests.value = SystemRequest.Item(id1)
        assertEquals(Destination.AddProfile, app.destination.value)
        val new = Profile("d", "home", "Kim")
        c.profiles.save(new, "token-d")
        app.profileAdded(new)
        app.choose(new)
        assertEquals(Destination.Details("d", id1), app.destination.value)

        val away = Destination.SignInAgain(Destination.Home("d"))
        app.go(away)
        c.systemRequests.value = SystemRequest.Item(id2)
        assertEquals(away, app.destination.value)
        app.returnAfterSignIn(away.returnTo)
        assertEquals("then it asks who", Destination.Profiles("d"), app.destination.value)
    }

    @Test
    fun `without a server or a profile there is nothing to open`() {
        val empty = AppContainer(ApplicationProvider.getApplicationContext(), store)
        empty.systemRequests.value = SystemRequest.Item(id1)
        val app = AppViewModel(empty)
        assertEquals(Destination.Setup, app.destination.value)
        assertNull(app.wanted)
    }
}
