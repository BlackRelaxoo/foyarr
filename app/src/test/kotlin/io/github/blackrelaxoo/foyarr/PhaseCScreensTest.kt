package io.github.blackrelaxoo.foyarr

import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onAllNodesWithTag
import io.github.blackrelaxoo.foyarr.core.data.settings.WatchedMarks
import io.github.blackrelaxoo.foyarr.core.data.settings.LibraryView
import io.github.blackrelaxoo.foyarr.core.data.settings.GridSize
import io.github.blackrelaxoo.foyarr.core.data.settings.GridImage
import io.github.blackrelaxoo.foyarr.common.PosterTile
import io.github.blackrelaxoo.foyarr.common.LocalWatchedMarks
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.blackrelaxoo.foyarr.browse.BrowseScreen
import io.github.blackrelaxoo.foyarr.browse.BrowseViewModel
import io.github.blackrelaxoo.foyarr.browse.GenresScreen
import io.github.blackrelaxoo.foyarr.common.Images
import io.github.blackrelaxoo.foyarr.common.Loaded
import io.github.blackrelaxoo.foyarr.core.data.home.HomeRow
import io.github.blackrelaxoo.foyarr.core.data.home.HomeSignals
import io.github.blackrelaxoo.foyarr.core.data.home.HomeState
import io.github.blackrelaxoo.foyarr.core.data.library.LastWatched
import io.github.blackrelaxoo.foyarr.core.data.home.PageScope
import io.github.blackrelaxoo.foyarr.core.data.home.RowSpec
import io.github.blackrelaxoo.foyarr.core.data.library.BrowsePage
import io.github.blackrelaxoo.foyarr.core.data.library.BrowseQuery
import io.github.blackrelaxoo.foyarr.core.data.library.BrowseSort
import io.github.blackrelaxoo.foyarr.core.data.library.Chapter
import io.github.blackrelaxoo.foyarr.core.data.library.Credit
import io.github.blackrelaxoo.foyarr.core.data.library.ItemDetails
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.PersonDetails
import io.github.blackrelaxoo.foyarr.core.data.library.RemoteUserData
import io.github.blackrelaxoo.foyarr.core.data.library.SearchResults
import io.github.blackrelaxoo.foyarr.core.data.library.Track
import io.github.blackrelaxoo.foyarr.core.data.library.Version
import io.github.blackrelaxoo.foyarr.core.data.library.VideoRange
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrColors
import io.github.blackrelaxoo.foyarr.core.designsystem.FoyarrTheme
import io.github.blackrelaxoo.foyarr.details.DetailsActions
import io.github.blackrelaxoo.foyarr.details.DetailsScreen
import io.github.blackrelaxoo.foyarr.details.DetailsState
import io.github.blackrelaxoo.foyarr.details.DetailsViewModel
import io.github.blackrelaxoo.foyarr.details.PersonScreen
import io.github.blackrelaxoo.foyarr.home.HomeActions
import io.github.blackrelaxoo.foyarr.home.HomeNavigation
import io.github.blackrelaxoo.foyarr.home.HomeScreen
import io.github.blackrelaxoo.foyarr.home.MyListViewModel
import io.github.blackrelaxoo.foyarr.home.PageButton
import io.github.blackrelaxoo.foyarr.search.SearchActions
import io.github.blackrelaxoo.foyarr.search.SearchScreen
import io.github.blackrelaxoo.foyarr.search.SearchViewModel
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phase C: details, series, person, Films and Series pages, the grid, My list and search. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
class PhaseCScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()

    private fun show(lang: String = "en", content: @Composable (Images) -> Unit) {
        if (lang != "en") RuntimeEnvironment.setQualifiers("+$lang")
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            remember { inputMode.requestInputMode(InputMode.Keyboard) }
            val images = Images(ImageLoader(LocalContext.current)) { _, _, _ -> null }
            FoyarrTheme { Box(Modifier.fillMaxSize().background(FoyarrColors.Background)) { content(images) } }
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

    private fun film(name: String, position: Long = 0) = MediaItem(
        id = name.lowercase().replace(' ', '-'),
        name = name,
        kind = ItemKind.MOVIE,
        year = 2025,
        runTimeTicks = 76_800_000_000,
        positionTicks = position,
        genres = listOf("Science Fiction", "Drama"),
        communityRating = 7.8f,
        officialRating = "FSK 12",
        overview = "Die letzte Wartungscrew vor der Sonne hat noch elf Tage Funkstille vor sich.",
        people = listOf(
            Credit("p1", "Mara Lind", "Ilse Brandt", "Actor"),
            Credit("p2", "Jonas Weber", null, "Director"),
        ),
    )

    private fun version(name: String, range: VideoRange, width: Int) = Version(
        id = name,
        name = name,
        width = width,
        height = width * 9 / 16,
        range = range,
        videoCodec = "hevc",
        audio = listOf(
            Track(1, "Deutsch – Dolby TrueHD 7.1 Atmos", "ger", "truehd", 8, isDefault = true, atmos = true),
            Track(2, "English – AC3 5.1", "eng", "ac3", 6),
        ),
        subtitles = listOf(Track(3, "Deutsch", "ger", "subrip", text = true), Track(4, "English SDH", "eng", "pgssub", hearingImpaired = true)),
        defaultAudio = 1,
        defaultSubtitle = null,
        bitrate = 60_000_000,
        sizeBytes = null,
    )

    private val perihel = film("Perihel", position = 39_000_000_000)
    private val filmDetails = ItemDetails(
        item = perihel,
        versions = listOf(version("4K", VideoRange.DOLBY_VISION, 3840), version("1080p", VideoRange.SDR, 1920)),
        chapters = listOf(Chapter("Start", 0, null), Chapter("Funkstille", 6_000_000_000, null)),
        trailers = listOf(MediaItem("trailer", "Trailer", ItemKind.VIDEO, extraType = "Trailer")),
        similar = listOf(film("Sandmeer"), film("Nordgrat")),
    )

    private val actions = DetailsActions(
        play = { events += "play $it" },
        playSeries = { events += "series $it" },
        playEpisode = { episode, _ -> events += "episode ${episode.name}" },
        playExtra = { events += "extra ${it.name}" },
        setFavorite = { events += "favourite $it" },
        chooseAudio = { events += "audio $it" },
        selectSeason = { events += "season $it" },
    )

    @Test
    fun `design 09 - film details with resume, start over, trailer, my list, version, audio and subtitles`() {
        show("de") { images -> DetailsScreen(DetailsState(perihel, filmDetails), images, hideSpoilers = false, actions = actions) }
        compose.onNodeWithTag("details-title").assertTextEquals("Perihel")
        compose.onNodeWithTag("details-play").assertIsFocused()
        listOf("details-start-over", "details-trailer", "details-list", "details-version", "details-more", "details-audio", "details-subtitles", "details-end").forEach { compose.onNodeWithTag(it).assertExists() }
        compose.onNodeWithText("4K Dolby Vision").assertExists()
        compose.onNodeWithText("Dolby Atmos").assertExists()
        compose.onNodeWithTag("details-audio").assertTextEquals("Ton: Deutsch")
        compose.onNodeWithTag("details-subtitles").assertTextEquals("Untertitel: Aus")
        shot("C1-details-09-de")

        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("play false", "play true"), events)
    }

    @Test
    fun `audio choice opens from the info line and marks the current track`() {
        show { images -> DetailsScreen(DetailsState(perihel, filmDetails), images, hideSpoilers = false, actions = actions) }
        press(Key.DirectionDown)
        compose.onNodeWithTag("details-audio").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag("audio-1").assertIsFocused()
        shot("C2-audio-choice-en")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("audio 2"), events)
    }

    private val seasons = listOf(
        MediaItem("s1", "Staffel 1", ItemKind.SEASON, seasonNumber = 1),
        MediaItem("s2", "Staffel 2", ItemKind.SEASON, seasonNumber = 2),
    )

    private fun episodes(season: Int, watched: Int) = (1..6).map { number ->
        MediaItem(
            id = "e$season-$number",
            name = "Folge $number",
            kind = ItemKind.EPISODE,
            seriesId = "stille-see",
            seriesName = "Stille See",
            seasonId = "s$season",
            seasonNumber = season,
            episodeNumber = number,
            runTimeTicks = 29_400_000_000,
            played = number <= watched,
            positionTicks = if (number == watched + 1) 12_000_000_000 else 0,
            overview = "Geheimnis $season-$number",
        )
    }

    private val stilleSee = MediaItem("stille-see", "Stille See", ItemKind.SERIES, year = 2021, endYear = 2024, genres = listOf("Drama"), overview = "Ein Dorf am See.")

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
        override suspend fun setPlayed(itemId: String, played: Boolean) = true.also { events += "server played $itemId $played" }
        override suspend fun setFavorite(itemId: String, favorite: Boolean) = true.also { events += "server favourite $itemId $favorite" }
        override suspend fun hideFromResume(itemId: String) = true
        override suspend fun userData(itemId: String): RemoteUserData? = null
        override suspend fun sendPosition(itemId: String, positionTicks: Long, played: Boolean, at: Instant) = Unit
    }

    private val seriesLibrary = object : FakeLibrary() {
        override suspend fun details(itemId: String) = ItemDetails(stilleSee, seasons = seasons, nextUp = episodes(2, 3)[3])
        override suspend fun episodes(seriesId: String, seasonId: String) = if (seasonId == "s1") episodes(1, 6) else episodes(2, 3)
    }

    @Test
    fun `design 10 - series names the episode to continue and preselects its season`() {
        val model = DetailsViewModel(seriesLibrary, "stille-see", null)
        model.load()
        show("de") { images ->
            val state by model.state.collectAsState()
            DetailsScreen(state, images, hideSpoilers = false, actions = actions)
        }
        compose.idleUntil { model.state.value.episodes.size == 2 }
        compose.onNodeWithTag("details-play").assertTextEquals("Fortsetzen: Staffel 2, Folge 4")
        compose.onNodeWithTag("season-1").assertIsSelected()
        compose.onNodeWithTag("tile-Folge 4").assertExists()
        shot("C3-series-10-de")

        // Seasons are tabs: the episodes change at once, without loading.
        model.selectSeason(0)
        compose.waitForIdle()
        compose.onNodeWithTag("season-0").assertIsSelected()
        val request = model.seriesRequest()!!
        assertEquals("e2-4", request.itemId)
        assertEquals(listOf("e2-5", "e2-6"), request.queue)
    }

    @Test
    fun `hide spoilers keeps the descriptions of unwatched episodes away`() {
        val state = DetailsState(stilleSee, ItemDetails(stilleSee, seasons = seasons, nextUp = episodes(2, 3)[3]), season = 1, episodes = mapOf("s1" to episodes(1, 6), "s2" to episodes(2, 3)))
        show { images -> DetailsScreen(state, images, hideSpoilers = true, actions = actions) }
        press(Key.DirectionDown, 2)
        compose.onNodeWithTag("details-overview").assertTextEquals("")
        press(Key.DirectionLeft)
        compose.onNodeWithTag("details-overview").assertTextEquals("Geheimnis 2-3")
        press(Key.DirectionCenter)
        assertEquals("episode Folge 3", events.last())
    }

    @Test
    fun `episode preview - the focused episode's picture, number, length and longer description`() {
        val withPictures = episodes(2, 3).map { it.copy(wide = ImageRef(it.id, "Primary", "t"), premiereMs = 1_700_000_000_000) }
        val state = DetailsState(stilleSee.copy(backdrop = ImageRef("stille-see", "Backdrop", "b")), ItemDetails(stilleSee, seasons = seasons, nextUp = withPictures[3]), season = 1, episodes = mapOf("s1" to episodes(1, 6), "s2" to withPictures))
        show { images -> DetailsScreen(state, images, hideSpoilers = false, actions = actions) }
        compose.onNodeWithTag("details-episode-picture").assertDoesNotExist()
        press(Key.DirectionDown, 2)
        compose.onNodeWithTag("details-episode-picture").assertExists()
        compose.onNodeWithText("S2 · E4").assertExists()
        assertEquals(2, compose.onAllNodesWithText("49 min").fetchSemanticsNodes().size)
        compose.onNodeWithTag("details-overview").assertTextEquals("Geheimnis 2-4")
        shot("45-episode-preview-en")
    }

    @Test
    fun `person page - age, birthplace and filmography from the library`() {
        val person = PersonDetails(
            person = MediaItem("p1", "Mara Lind", ItemKind.PERSON, overview = "Schauspielerin aus Hamburg."),
            born = LocalDate.of(1980, 5, 2),
            died = null,
            birthPlace = "Hamburg, Germany",
            filmography = listOf(film("Perihel"), film("Sandmeer"), film("Nordgrat")),
        )
        show { images -> PersonScreen("Mara Lind", Loaded(person), images, today = LocalDate.of(2026, 12, 19)) { events += "open ${it.name}" } }
        compose.onNodeWithTag("person-facts").assertTextContains("age 46", substring = true)
        compose.onNodeWithTag("person-facts").assertTextContains("Hamburg, Germany", substring = true)
        shot("C4-person-en")
        press(Key.DirectionCenter)
        assertEquals(listOf("open Perihel"), events)
    }

    @Test
    fun `design 12 - Films page with All genres and A to Z at the top`() {
        val navigation = HomeNavigation()
        val rows = listOf(
            HomeRow(RowSpec.ContinueWatching, listOf(perihel)),
            HomeRow(RowSpec.RecentFilms, listOf("Sandmeer", "Nordgrat", "Ufer").map { film(it) }),
        )
        show {
            HomeScreen(
                HomeState(rows, placeholder = false),
                navigation,
                ImageLoader(LocalContext.current),
                { _, _, _ -> null },
                HomeActions(exit = { events += "exit" }),
                scope = PageScope.FILMS,
                pageButtons = listOf(PageButton("All genres", "button-genres") { events += "genres" }, PageButton("Films A to Z", "button-az") { events += "az" }),
            )
        }
        compose.onNodeWithTag("row-recent-films").assertExists()
        compose.onNodeWithText("New for you").assertExists()
        shot("C5-films-12-en")

        press(Key.DirectionUp)
        assertTrue(navigation.inButtons)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.pressBack()
        assertEquals(listOf("az", "exit"), events)
    }

    @Test
    fun `genre picker - every genre leads to its own page`() {
        show { GenresScreen(films = true, state = Loaded(listOf("Action", "Comedy", "Horror", "Science Fiction", "Thriller"))) { events += it } }
        shot("C6-genres-en")
        press(Key.DirectionRight, 2)
        press(Key.DirectionCenter)
        assertEquals(listOf("Horror"), events)
    }

    private val grid = (0 until 250).map { film("Film %03d".format(it)) }

    private val gridLibrary = object : FakeLibrary() {
        override suspend fun browse(query: BrowseQuery, start: Int, limit: Int) = BrowsePage(grid.drop(start).take(limit), grid.size)
        override suspend fun letterIndex(query: BrowseQuery, letter: Char) = 120
        override suspend fun genres(films: Boolean, libraryId: String?) = listOf("Drama", "Horror")
    }

    @Test
    fun `A to Z grid - total, sorts kept for the profile, quick letter jump`() {
        val saved = mutableListOf<BrowseQuery>()
        val model = BrowseViewModel(gridLibrary, BrowseQuery()) { saved += it }
        model.start()
        show { images -> BrowseScreen(model, images, onOpen = { events += "open ${it.name}" }, onPlay = { _, _ -> }) }
        compose.idleUntil { model.items.total != null }
        compose.onNodeWithTag("browse-total").assertTextEquals("250 films")
        compose.onNodeWithTag("letters").assertExists()
        shot("C7-films-a-to-z-en")

        // Changes made outside the UI reach it with the next snapshot notification.
        model.jumpTo('M')
        Snapshot.sendApplyNotifications()
        compose.idleUntil { model.jump == null && model.focused == 120 }
        press(Key.DirectionCenter)
        assertEquals("open Film 120", events.last())

        model.sort(BrowseSort.DATE_ADDED)
        Snapshot.sendApplyNotifications()
        compose.waitForIdle()
        assertEquals(BrowseSort.DATE_ADDED, saved.last().sort)
        assertTrue(saved.last().descending)
        compose.onNodeWithTag("letters").assertDoesNotExist()
        model.change(model.query.copy(uhd = true, unseen = true))
        Snapshot.sendApplyNotifications()
        compose.waitForIdle()
        compose.onNodeWithTag("browse-filter").assertTextEquals("Filter (2)")
    }

    @Test
    fun `library view - thumbnails across, banners, sizes, kept per library`() {
        val model = BrowseViewModel(gridLibrary, BrowseQuery()) {}
        model.start()
        var view by mutableStateOf(LibraryView())
        show { images -> BrowseScreen(model, images, onOpen = {}, onPlay = { _, _ -> }, view = view, onView = { view = it }) }
        compose.idleUntil { model.items.total != null }
        press(Key.DirectionUp)
        press(Key.DirectionRight, 2)
        compose.onNodeWithTag("browse-view").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag("view-picture").assertTextEquals("Picture: poster")
        press(Key.DirectionCenter)
        assertEquals(GridImage.THUMB, view.image)
        press(Key.DirectionDown, 2)
        press(Key.DirectionCenter)
        assertTrue(view.across)
        shot("48-view-menu-en")
        press(Key.Back)
        compose.waitForIdle()
        // Back returns to the button the menu was opened with.
        compose.onNodeWithTag("browse-view").assertIsFocused()
        shot("48-grid-thumbs-across-en")
        view = LibraryView(GridImage.BANNER, GridSize.SMALL)
        compose.waitForIdle()
        shot("48-grid-banners-en")
        view = LibraryView(GridImage.POSTER, GridSize.LARGE)
        compose.waitForIdle()
        shot("48-grid-large-posters-en")
    }

    @Test
    fun `watched marks - always, series and episodes only, never`() {
        var marks by mutableStateOf(WatchedMarks.ALWAYS)
        show { images ->
            CompositionLocalProvider(LocalWatchedMarks provides marks) {
                androidx.compose.foundation.layout.Row {
                    PosterTile(film("Perihel").copy(played = true), images, onClick = {})
                    PosterTile(stilleSee.copy(played = true), images, onClick = {})
                }
            }
        }
        assertEquals(2, compose.onAllNodesWithTag("watched", useUnmergedTree = true).fetchSemanticsNodes().size)
        marks = WatchedMarks.EPISODES_ONLY
        compose.waitForIdle()
        assertEquals(1, compose.onAllNodesWithTag("watched", useUnmergedTree = true).fetchSemanticsNodes().size)
        marks = WatchedMarks.NEVER
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithTag("watched", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun `missing episodes are left out when the profile does not want them`() {
        val withMissing = episodes(2, 3) + MediaItem("e2-7", "Folge 7", ItemKind.EPISODE, seasonId = "s2", seasonNumber = 2, episodeNumber = 7, missing = true)
        val state = DetailsState(stilleSee, ItemDetails(stilleSee, seasons = seasons, nextUp = withMissing[3]), season = 1, episodes = mapOf("s2" to withMissing))
        var showMissing by mutableStateOf(true)
        show { images -> DetailsScreen(state, images, hideSpoilers = false, actions = actions, showMissing = showMissing) }
        compose.onNodeWithTag("details-episodes").performScrollToNode(androidx.compose.ui.test.hasTestTag("tile-Folge 7"))
        compose.onNodeWithTag("tile-Folge 7").assertExists()
        showMissing = false
        compose.waitForIdle()
        compose.onNodeWithTag("tile-Folge 7").assertDoesNotExist()
    }

    @Test
    fun `My list - favourites in a row per kind, removed at once`() {
        val rows = MyListViewModel.rows(listOf(film("Perihel"), stilleSee, episodes(2, 3)[0], film("Sandmeer")))
        assertEquals(listOf("list-movie", "list-series", "list-episode"), rows.map { it.spec.key })
        assertEquals(2, rows[0].items.size)
        assertTrue(rows[2].spec.wide)
    }

    @Test
    fun `search - results while typing, each kind in its own row`() {
        val library = object : FakeLibrary() {
            override suspend fun search(term: String) = SearchResults(
                films = listOf(film("Perihel")),
                series = listOf(stilleSee),
                episodes = listOf(episodes(2, 3)[0]),
                people = listOf(MediaItem("p1", "Mara Lind", ItemKind.PERSON)),
            )
        }
        val model = SearchViewModel(library, pauseMs = 0)
        show { images ->
            val state by model.state.collectAsState()
            SearchScreen(state, images, phone = null, actions = SearchActions(type = model::type, open = { events += "open ${it.name}" }, voice = {}))
        }
        compose.onNodeWithTag("search-field").assertIsFocused()
        model.type("pe")
        compose.idleUntil { model.state.value.results != null }
        listOf("results-films", "results-series", "results-episodes", "results-people").forEach { compose.onNodeWithTag(it).assertExists() }
        compose.onNodeWithTag("search-voice").assertExists()
        shot("C8-search-en")
    }
}
