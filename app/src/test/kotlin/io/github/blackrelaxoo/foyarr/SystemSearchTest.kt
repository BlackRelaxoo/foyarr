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
    fun `a result opens the title in the last profile, from the picker too`() {
        val c = container()
        c.profiles.markUsed("b")
        c.settings.updateDevice { it.copy(startScreen = StartScreen.ALWAYS_ASK) }
        val app = AppViewModel(c)
        assertEquals(Destination.Profiles("b"), app.destination.value)
        c.systemRequests.value = SystemRequest.Item(id1)
        assertEquals(Destination.Details("b", id1), app.destination.value)
        app.back("b")
        assertEquals(Destination.Home("b"), app.destination.value)
        c.systemRequests.value = SystemRequest.Search("perihel")
        assertEquals(Destination.Search("b", "perihel"), app.destination.value)
    }

    @Test
    fun `a result never opens a profile with a PIN`() {
        val c = container()
        c.profiles.markUsed("b")
        c.profiles.setPin("b", "1234")
        val app = AppViewModel(c)
        val before = app.destination.value
        c.systemRequests.value = SystemRequest.Item(id1)
        assertEquals(before, app.destination.value)
        assertNull(c.systemRequests.value)
    }
}
