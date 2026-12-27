package io.github.blackrelaxoo.foyarr

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.LocalPlaylistPicker
import io.github.blackrelaxoo.foyarr.common.PlaylistPicker
import io.github.blackrelaxoo.foyarr.common.rememberPlaylistPicker
import io.github.blackrelaxoo.foyarr.core.data.home.HomeSignals
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.library.BrowsePage
import io.github.blackrelaxoo.foyarr.core.data.library.BrowseQuery
import io.github.blackrelaxoo.foyarr.core.data.library.ItemDetails
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.LastWatched
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.OnlineTrailer
import io.github.blackrelaxoo.foyarr.core.data.library.PersonDetails
import io.github.blackrelaxoo.foyarr.core.data.library.PlaylistChoice
import io.github.blackrelaxoo.foyarr.core.data.library.RemoteUserData
import io.github.blackrelaxoo.foyarr.core.data.library.SearchResults
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.details.DetailsActions
import io.github.blackrelaxoo.foyarr.details.DetailsScreen
import io.github.blackrelaxoo.foyarr.details.DetailsState
import io.github.blackrelaxoo.foyarr.details.DetailsViewModel
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Milestone 3, phase C: playlists, deleting from the server and trailers on the web. On the JVM, not on a TV. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class PlaylistsAndDeleteScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    private val film = MediaItem("perihel", "Perihel", ItemKind.MOVIE, year = 2025, runTimeTicks = 76_800_000_000, genres = listOf("Drama"), overview = "Die letzte Wartungscrew vor der Sonne.")

    private open inner class FakeLibrary : LibraryRepository {
        override suspend fun lastWatched(): LastWatched? = null
        override suspend fun homeRow(spec: RowSpec, seed: Long, scope: PageScope): List<MediaItem>? = null
        override suspend fun homeSignals(scope: PageScope): HomeSignals? = null
        override suspend fun item(itemId: String): MediaItem? = null
        override suspend fun details(itemId: String): ItemDetails? = null
        override suspend fun episodes(seriesId: String, seasonId: String): List<MediaItem>? = null
        override suspend fun person(personId: String): PersonDetails? = null
        override suspend fun browse(query: BrowseQuery, start: Int, limit: Int): BrowsePage? = null
        override suspend fun letterIndex(query: BrowseQuery, letter: Char): Int? = null
        override suspend fun genres(films: Boolean, libraryId: String?): List<String>? = null
        override suspend fun libraries(): List<MediaItem>? = null
        override suspend fun children(parent: MediaItem, start: Int, limit: Int): BrowsePage? = null
        override suspend fun favorites(): List<MediaItem>? = null
        override suspend fun search(term: String): SearchResults? = null
        override suspend fun setPlayed(itemId: String, played: Boolean) = true
        override suspend fun setFavorite(itemId: String, favorite: Boolean) = true
        override suspend fun hideFromResume(itemId: String) = true
        override suspend fun userData(itemId: String): RemoteUserData? = null
        override suspend fun sendPosition(itemId: String, positionTicks: Long, played: Boolean, at: Instant) = Unit
        override suspend fun playlists() = listOf(PlaylistChoice("pl1", "Sunday evening", 4), PlaylistChoice("pl2", "For the train", 12))
        override suspend fun addToPlaylist(playlistId: String, itemIds: List<String>) = true.also { events += "add $playlistId $itemIds" }
        override suspend fun createPlaylist(name: String, itemIds: List<String>) = "new".also { events += "create $name $itemIds" }
    }

    private fun show(library: LibraryRepository = FakeLibrary(), content: @Composable (Images) -> Unit) {
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            val images = Images(ImageLoader(LocalContext.current)) { _, _, _ -> null }
            val picker = rememberPlaylistPicker()
            FoyarrTheme {
                Box(Modifier.fillMaxSize().background(FoyarrColors.Background)) {
                    CompositionLocalProvider(LocalPlaylistPicker provides picker) { content(images) }
                    PlaylistPicker(picker, library)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun press(key: Key, times: Int = 1) {
        repeat(times) { compose.onRoot().performKeyInput { pressKey(key) } }
        compose.waitForIdle()
    }

    /** From Play to More and open it: Play, My list, More. */
    private fun openMore() {
        press(Key.DirectionRight, 2)
        compose.onNodeWithTag("details-more").assertIsFocused()
        press(Key.DirectionCenter)
    }

    private fun choose(tag: String) {
        var steps = 0
        while (runCatching { compose.onNodeWithTag(tag).assertIsFocused() }.isFailure) {
            press(Key.DirectionDown)
            check(++steps < 12) { "$tag not reached" }
        }
        press(Key.DirectionCenter)
    }

    @Test
    fun `add to a playlist from the details page`() {
        show { images -> DetailsScreen(DetailsState(film, ItemDetails(film)), images, hideSpoilers = false, actions = DetailsActions()) }
        openMore()
        choose("menu-playlist")
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("playlist-pl1").assertExists() }.isSuccess }
        compose.onNodeWithTag("playlist-pl1").assertIsFocused()
        compose.onNodeWithTag("playlist-new").assertExists()
        shot("49-playlist-picker-en")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.idleUntil { events.isNotEmpty() }
        assertEquals(listOf("add pl2 [perihel]"), events)
        compose.onNodeWithText("Added to “For the train”").assertExists()
        press(Key.DirectionCenter)
        compose.onNodeWithTag("item-menu").assertDoesNotExist()
        compose.waitForIdle()
        compose.onNodeWithTag("details-more").assertIsFocused()
    }

    @Test
    fun `a new playlist takes the title's name unless changed`() {
        show { images -> DetailsScreen(DetailsState(film, ItemDetails(film)), images, hideSpoilers = false, actions = DetailsActions()) }
        openMore()
        choose("menu-playlist")
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("playlist-new").assertExists() }.isSuccess }
        choose("playlist-new")
        compose.onNodeWithTag("new-playlist").assertExists()
        shot("49-new-playlist-en")
        press(Key.DirectionDown)
        compose.onNodeWithTag("playlist-create").assertIsFocused()
        press(Key.DirectionCenter)
        compose.idleUntil { events.isNotEmpty() }
        assertEquals(listOf("create Perihel [perihel]"), events)
        compose.onNodeWithText("Added to “Perihel”").assertExists()
    }

    @Test
    fun `delete asks first, keep is the first answer, a refusal is said`() {
        val deletable = film.copy(canDelete = true)
        var fail = true
        show {
            DetailsScreen(
                DetailsState(deletable, ItemDetails(deletable)), it, hideSpoilers = false,
                actions = DetailsActions(delete = { onFailed -> events += "delete"; if (fail) onFailed() }),
            )
        }
        openMore()
        choose("more-delete")
        compose.onNodeWithTag("delete-no").assertIsFocused()
        compose.onNodeWithText("Delete “Perihel” from the server, files included?").assertExists()
        shot("50-delete-confirm-en")
        press(Key.DirectionCenter)
        assertEquals(emptyList<String>(), events)
        openMore()
        choose("more-delete")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("delete"), events)
        compose.onNodeWithText("The server did not delete it.").assertExists()
        fail = false
    }

    @Test
    fun `no delete for profiles the server does not let delete`() {
        show { DetailsScreen(DetailsState(film, ItemDetails(film)), it, hideSpoilers = false, actions = DetailsActions()) }
        openMore()
        compose.onNodeWithTag("more-delete").assertDoesNotExist()
    }

    @Test
    fun `a trailer on the web opens another app, mixed trailers get a list`() {
        val online = OnlineTrailer("Official trailer", "https://example.com/watch?v=1")
        val actions = DetailsActions(playExtra = { events += "play ${it.name}" }, openTrailer = { trailer, _ -> events += "open ${trailer.url}" })
        var details by androidx.compose.runtime.mutableStateOf(ItemDetails(film, onlineTrailers = listOf(online)))
        show { DetailsScreen(DetailsState(film, details), it, hideSpoilers = false, actions = actions) }
        press(Key.DirectionRight)
        compose.onNodeWithTag("details-trailer").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf("open https://example.com/watch?v=1"), events)

        details = ItemDetails(film, trailers = listOf(MediaItem("t", "Teaser", ItemKind.VIDEO, extraType = "Trailer")), onlineTrailers = listOf(online))
        compose.waitForIdle()
        press(Key.DirectionCenter)
        compose.onNodeWithTag("trailer-0").assertIsFocused()
        compose.onNodeWithText("Official trailer (opens another app)").assertExists()
        shot("51-trailers-online-en")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals("open https://example.com/watch?v=1", events.last())
    }

    @Test
    fun `a playlist plays from the top in its own order`() {
        val members = listOf(
            film.copy(id = "a", name = "A", played = true),
            film.copy(id = "b", name = "B"),
            film.copy(id = "c", name = "C"),
        )
        val playlist = MediaItem("pl1", "Sunday evening", ItemKind.PLAYLIST, childCount = 3)
        val library = object : FakeLibrary() {
            override suspend fun details(itemId: String) = ItemDetails(playlist, members = members)
        }
        val model = DetailsViewModel(library, "pl1", playlist)
        model.load()
        show(library) { images ->
            val state by model.state.collectAsState()
            DetailsScreen(state, images, hideSpoilers = false, actions = DetailsActions())
        }
        compose.idleUntil { model.state.value.details != null }
        compose.onNodeWithTag("details-play").assertIsEnabled()
        compose.onNodeWithText("3 titles", substring = true).assertExists()
        shot("49-playlist-details-en")
        val request = model.collectionRequest()!!
        assertEquals("a", request.itemId)
        assertEquals(listOf("b", "c"), request.queue)
    }
}
