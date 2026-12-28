package io.github.blackrelaxoo.foyarr.core.data.music

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.proxyChallenge
import io.github.blackrelaxoo.foyarr.core.data.library.BrowsePage
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.library.hex
import io.github.blackrelaxoo.foyarr.core.data.library.toMediaItem
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.artistApi
import org.jellyfin.sdk.api.client.extensions.genreApi
import org.jellyfin.sdk.api.client.extensions.instantMixApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.lyricApi
import org.jellyfin.sdk.api.client.extensions.playlistApi
import org.jellyfin.sdk.api.client.extensions.userDataApi
import org.jellyfin.sdk.api.client.extensions.userViewApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetAlbumArtistsRequest
import org.jellyfin.sdk.model.api.request.GetArtistsRequest
import org.jellyfin.sdk.model.api.request.GetGenresRequest
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.serializer.toUUID

/** An artist or album a song names, to open it. */
data class NamedId(val id: String, val name: String)

/** One song, with what the player needs to decide whether this TV can play the file as it is. */
data class Song(
    val id: String,
    val name: String,
    val artists: List<NamedId> = emptyList(),
    val artist: String? = null,
    val album: NamedId? = null,
    val albumArtist: String? = null,
    val disc: Int? = null,
    val track: Int? = null,
    val durationMs: Long = 0,
    val cover: ImageRef? = null,
    val favorite: Boolean = false,
    val hasLyrics: Boolean = false,
    val mediaSourceId: String? = null,
    /** Jellyfin's names: "flac", "mp3", "mov,mp4,m4a"; the codec "aac", "alac" … */
    val container: String? = null,
    val codec: String? = null,
    val bitrate: Int? = null,
    val sampleRate: Int? = null,
    val bitDepth: Int? = null,
    val channels: Int? = null,
)

/** One line of the lyrics; [startMs] is null when the server only has plain text. */
data class LyricLine(val text: String, val startMs: Long? = null)

/** The complete lists behind the buttons of the Music page. */
enum class MusicList { ARTISTS, ALBUM_ARTISTS, ALBUMS, SONGS, PLAYLISTS, GENRES }

enum class MusicSort { NAME, NEWEST, YEAR, MOST_PLAYED, LAST_PLAYED, RANDOM }

/** The curated rows of the Music page; empty ones are not shown. */
data class MusicPage(
    val recentAlbums: List<MediaItem> = emptyList(),
    val newAlbums: List<MediaItem> = emptyList(),
    val favoriteAlbums: List<MediaItem> = emptyList(),
    val favoriteArtists: List<MediaItem> = emptyList(),
    val favoriteSongs: List<Song> = emptyList(),
    val mostPlayed: List<Song> = emptyList(),
    val playlists: List<MediaItem> = emptyList(),
    val discover: List<MediaItem> = emptyList(),
    val genres: List<MediaItem> = emptyList(),
) {
    val isEmpty: Boolean
        get() = listOf(recentAlbums, newAlbums, favoriteAlbums, favoriteArtists, favoriteSongs, mostPlayed, playlists, discover, genres).all { it.isEmpty() }
}

/** An album, artist, playlist or genre with what belongs to it. */
data class MusicDetails(val item: MediaItem, val songs: List<Song> = emptyList(), val albums: List<MediaItem> = emptyList(), val appearsOn: List<MediaItem> = emptyList())

data class MusicResults(val songs: List<Song> = emptyList(), val albums: List<MediaItem> = emptyList(), val artists: List<MediaItem> = emptyList()) {
    val isEmpty: Boolean get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

/** Which of these the server has for this user. */
data class MusicAndPhotos(val music: Boolean, val photos: Boolean)

/** One profile's music. Null means the server did not answer; an expired proxy session throws. */
interface MusicLibrary {
    suspend fun available(): MusicAndPhotos?
    suspend fun page(): MusicPage?
    suspend fun list(list: MusicList, sort: MusicSort, favorites: Boolean, start: Int, limit: Int): BrowsePage?
    suspend fun songs(sort: MusicSort, favorites: Boolean, start: Int, limit: Int): Pair<List<Song>, Int>?
    suspend fun details(itemId: String): MusicDetails?

    /** The songs with these ids, in this order; what is not a song is left out. */
    suspend fun songs(ids: List<String>): List<Song>? = null

    /** Songs that go with a song, album, artist, playlist or genre, chosen by the server. */
    suspend fun instantMix(itemId: String): List<Song>?

    /** Everything in random order, or only [item]'s songs. */
    suspend fun shuffled(item: MediaItem? = null): List<Song>?
    suspend fun lyrics(songId: String): List<LyricLine>?
    suspend fun search(term: String): MusicResults?
    suspend fun setFavorite(itemId: String, favorite: Boolean): Boolean
}

/** Through the Jellyfin SDK, for the user [userId]. */
class SdkMusicLibrary(apis: JellyfinApiFactory, address: ServerAddress, userId: String, token: String) : MusicLibrary {
    private val api = apis.create(address, token)
    private val user = userId.toUUID()

    override suspend fun available(): MusicAndPhotos? = call {
        val views = api.userViewApi.getUserViews(userId = user).content.items
        val photoViews = views.filter { it.collectionType?.serialName in PHOTO_TYPES }
        // "Home videos and photos" is one type in Jellyfin; it only counts with a photo in it.
        val photos = photoViews.any { view ->
            items(GetItemsRequest(parentId = view.id, includeItemTypes = listOf(BaseItemKind.PHOTO), limit = 1)).items.isNotEmpty()
        }
        MusicAndPhotos(music = views.any { it.collectionType?.serialName == "music" }, photos = photos)
    }

    override suspend fun page(): MusicPage? = call<MusicPage?> {
        coroutineScope {
            val failed = AtomicBoolean()
            suspend fun <T> part(block: suspend () -> List<T>): List<T> = call(block) ?: emptyList<T>().also { failed.set(true) }
            fun albums(request: GetItemsRequest) = async { part { items(request.copy(includeItemTypes = ALBUM, limit = ROW)).items.map { it.toMediaItem() } } }
            fun tracks(request: GetItemsRequest) = async { part { items(request.copy(includeItemTypes = SONG, limit = ROW), SONG_FIELDS).items.map { it.toSong() } } }
            val recent = async { part { recentAlbums() } }
            val new = albums(GetItemsRequest(sortBy = listOf(ItemSortBy.DATE_CREATED), sortOrder = DESC))
            val favoriteAlbums = albums(GetItemsRequest(isFavorite = true, sortBy = listOf(ItemSortBy.SORT_NAME)))
            val favoriteArtists = async { part { artists(albumArtists = false, MusicSort.NAME, favorites = true, 0, ROW).items.map { it.toMediaItem() } } }
            val favoriteSongs = tracks(GetItemsRequest(isFavorite = true, sortBy = listOf(ItemSortBy.SORT_NAME)))
            val most = tracks(GetItemsRequest(filters = listOf(ItemFilter.IS_PLAYED), sortBy = listOf(ItemSortBy.PLAY_COUNT), sortOrder = DESC))
            val playlists = async { part { playlists(MusicSort.NAME, false, 0, ROW).items.map { it.toMediaItem() } } }
            val discover = albums(GetItemsRequest(sortBy = listOf(ItemSortBy.RANDOM)))
            val genres = async { part { genres(0, ROW).items.map { it.toMediaItem() } } }
            val page = MusicPage(
                recent.await(), new.await(), favoriteAlbums.await(), favoriteArtists.await(), favoriteSongs.await(),
                most.await(), playlists.await(), discover.await(), genres.await(),
            )
            // Nothing because nothing answered is not "no music".
            page.takeUnless { it.isEmpty && failed.get() }
        }
    }

    /** Jellyfin keeps "last played" on the songs, so the albums come from them. */
    private suspend fun recentAlbums(): List<MediaItem> {
        val played = items(GetItemsRequest(includeItemTypes = SONG, filters = listOf(ItemFilter.IS_PLAYED), sortBy = listOf(ItemSortBy.DATE_PLAYED), sortOrder = DESC, limit = RECENT_SONGS)).items
        val ids = played.mapNotNull { it.albumId }.distinct().take(ROW)
        if (ids.isEmpty()) return emptyList()
        val found = items(GetItemsRequest(ids = ids)).items.associateBy { it.id }
        return ids.mapNotNull { found[it]?.toMediaItem() }
    }

    override suspend fun list(list: MusicList, sort: MusicSort, favorites: Boolean, start: Int, limit: Int): BrowsePage? = call {
        val result = when (list) {
            MusicList.ARTISTS, MusicList.ALBUM_ARTISTS -> artists(list == MusicList.ALBUM_ARTISTS, sort, favorites, start, limit)
            MusicList.ALBUMS -> items(request(sort, favorites, start, limit).copy(includeItemTypes = ALBUM), total = true)
            MusicList.SONGS -> items(request(sort, favorites, start, limit).copy(includeItemTypes = SONG), total = true)
            MusicList.PLAYLISTS -> playlists(sort, favorites, start, limit)
            MusicList.GENRES -> genres(start, limit)
        }
        BrowsePage(result.items.map { it.toMediaItem() }, result.totalRecordCount)
    }

    override suspend fun songs(sort: MusicSort, favorites: Boolean, start: Int, limit: Int): Pair<List<Song>, Int>? = call {
        val result = items(request(sort, favorites, start, limit).copy(includeItemTypes = SONG), SONG_FIELDS, total = true)
        result.items.map { it.toSong() } to result.totalRecordCount
    }

    private fun request(sort: MusicSort, favorites: Boolean, start: Int, limit: Int) = GetItemsRequest(
        startIndex = start, limit = limit, isFavorite = true.takeIf { favorites }, sortBy = sort.keys(), sortOrder = sort.order(),
    )

    private suspend fun artists(albumArtists: Boolean, sort: MusicSort, favorites: Boolean, start: Int, limit: Int, term: String? = null): BaseItemDtoQueryResult {
        val filters = if (favorites) listOf(ItemFilter.IS_FAVORITE) else null
        return if (albumArtists) {
            api.artistApi.getAlbumArtists(
                GetAlbumArtistsRequest(
                    userId = user, startIndex = start, limit = limit, filters = filters, sortBy = sort.keys(), sortOrder = sort.order(), searchTerm = term,
                    enableUserData = true, imageTypeLimit = 1, enableImageTypes = IMAGES,
                ),
            ).content
        } else {
            api.artistApi.getArtists(
                GetArtistsRequest(
                    userId = user, startIndex = start, limit = limit, filters = filters, sortBy = sort.keys(), sortOrder = sort.order(), searchTerm = term,
                    enableUserData = true, imageTypeLimit = 1, enableImageTypes = IMAGES,
                ),
            ).content
        }
    }

    private suspend fun playlists(sort: MusicSort, favorites: Boolean, start: Int, limit: Int) =
        items(request(sort, favorites, start, limit).copy(includeItemTypes = listOf(BaseItemKind.PLAYLIST), mediaTypes = listOf(MediaType.AUDIO)), total = true)

    /** Jellyfin answers with music genres only when asked for one music library, so each is asked. */
    private suspend fun genres(start: Int, limit: Int): BaseItemDtoQueryResult {
        val libraries = api.userViewApi.getUserViews(userId = user).content.items.filter { it.collectionType?.serialName == "music" }
        val all = libraries.flatMap { library ->
            api.genreApi.getGenres(GetGenresRequest(userId = user, parentId = library.id, sortBy = listOf(ItemSortBy.SORT_NAME), enableImageTypes = IMAGES, imageTypeLimit = 1)).content.items
        }.distinctBy { it.id }
        return BaseItemDtoQueryResult(items = all.drop(start).take(limit), totalRecordCount = all.size, startIndex = start)
    }

    override suspend fun songs(ids: List<String>): List<Song>? = call {
        // In parts: every id is in the address, and an address has an end.
        val found = ids.distinct().chunked(IDS_AT_ONCE).flatMap { part ->
            items(GetItemsRequest(ids = part.map { it.toUUID() }, includeItemTypes = SONG), SONG_FIELDS).items
        }.associate { it.id.hex() to it.toSong() }
        ids.mapNotNull { found[it] }
    }

    override suspend fun details(itemId: String): MusicDetails? = call {
        val id = itemId.toUUID()
        val item = api.libraryApi.getItem(itemId = id, userId = user).content.toMediaItem()
        coroutineScope {
            when (item.kind) {
                ItemKind.ARTIST -> {
                    val byYear = listOf(ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME)
                    val albums = async { part { items(GetItemsRequest(albumArtistIds = listOf(id), includeItemTypes = ALBUM, sortBy = byYear, sortOrder = DESC)).items.map { it.toMediaItem() } } }
                    val others = async { part { items(GetItemsRequest(contributingArtistIds = listOf(id), includeItemTypes = ALBUM, sortBy = byYear, sortOrder = DESC)).items.map { it.toMediaItem() } } }
                    val songs = items(GetItemsRequest(artistIds = listOf(id), includeItemTypes = SONG, sortBy = listOf(ItemSortBy.PLAY_COUNT, ItemSortBy.SORT_NAME), sortOrder = listOf(SortOrder.DESCENDING, SortOrder.ASCENDING), limit = ARTIST_SONGS), SONG_FIELDS)
                    val own = albums.await()
                    MusicDetails(item, songs.items.map { it.toSong() }, own, others.await().filter { other -> own.none { it.id == other.id } })
                }
                ItemKind.MUSIC_GENRE -> {
                    val albums = async { part { items(GetItemsRequest(genreIds = listOf(id), includeItemTypes = ALBUM, sortBy = listOf(ItemSortBy.SORT_NAME), limit = GENRE_ALBUMS)).items.map { it.toMediaItem() } } }
                    val songs = items(GetItemsRequest(genreIds = listOf(id), includeItemTypes = SONG, sortBy = listOf(ItemSortBy.PLAY_COUNT, ItemSortBy.RANDOM), sortOrder = DESC, limit = ARTIST_SONGS), SONG_FIELDS)
                    MusicDetails(item, songs.items.map { it.toSong() }, albums.await())
                }
                else -> MusicDetails(item, songsOf(item))
            }
        }
    }

    /** An album by disc and track, a playlist in its own order. */
    private suspend fun songsOf(item: MediaItem): List<Song> = when (item.kind) {
        ItemKind.PLAYLIST -> api.playlistApi.getPlaylistItems(
            playlistId = item.id.toUUID(), userId = user, fields = SONG_FIELDS, enableUserData = true, imageTypeLimit = 1, enableImageTypes = IMAGES,
        ).content.items.filter { it.type == BaseItemKind.AUDIO }
        else -> items(
            GetItemsRequest(parentId = item.id.toUUID(), includeItemTypes = SONG, sortBy = listOf(ItemSortBy.PARENT_INDEX_NUMBER, ItemSortBy.INDEX_NUMBER, ItemSortBy.SORT_NAME)), SONG_FIELDS,
        ).items
    }.map { it.toSong() }

    override suspend fun instantMix(itemId: String): List<Song>? = call {
        api.instantMixApi.getInstantMixFromItem(itemId = itemId.toUUID(), userId = user, limit = MIX, fields = SONG_FIELDS, enableUserData = true, imageTypeLimit = 1, enableImageTypes = IMAGES)
            .content.items.filter { it.type == BaseItemKind.AUDIO }.map { it.toSong() }
    }

    override suspend fun shuffled(item: MediaItem?): List<Song>? = call {
        val request = GetItemsRequest(includeItemTypes = SONG, sortBy = listOf(ItemSortBy.RANDOM), limit = MIX)
        when (item?.kind) {
            null -> items(request, SONG_FIELDS).items.map { it.toSong() }
            ItemKind.ARTIST -> items(request.copy(artistIds = listOf(item.id.toUUID())), SONG_FIELDS).items.map { it.toSong() }
            ItemKind.MUSIC_GENRE -> items(request.copy(genreIds = listOf(item.id.toUUID())), SONG_FIELDS).items.map { it.toSong() }
            else -> songsOf(item).shuffled()
        }
    }

    override suspend fun lyrics(songId: String): List<LyricLine>? = call {
        val lyrics = try {
            api.lyricApi.getLyrics(itemId = songId.toUUID()).content
        } catch (e: InvalidStatusException) {
            // "Not found" is Jellyfin's way to say there are none.
            if (e.status == 404) return@call emptyList() else throw e
        }
        // LRC files may shift all lines; a positive offset shows them earlier.
        val shift = lyrics.metadata.offset ?: 0
        lyrics.lyrics.map { line -> LyricLine(line.text.trim(), line.start?.let { ((it - shift) / TICKS_PER_MS).coerceAtLeast(0) }) }
    }

    override suspend fun search(term: String): MusicResults? = call {
        val text = term.trim()
        if (text.isEmpty()) return@call MusicResults()
        coroutineScope {
            val songs = async { part { items(GetItemsRequest(searchTerm = text, includeItemTypes = SONG, limit = ROW), SONG_FIELDS).items.map { it.toSong() } } }
            val albums = async { part { items(GetItemsRequest(searchTerm = text, includeItemTypes = ALBUM, limit = ROW)).items.map { it.toMediaItem() } } }
            val artists = async { part { artists(albumArtists = false, MusicSort.NAME, false, 0, ROW, text).items.map { it.toMediaItem() } } }
            MusicResults(songs.await(), albums.await(), artists.await())
        }
    }

    override suspend fun setFavorite(itemId: String, favorite: Boolean): Boolean = call {
        if (favorite) api.userDataApi.markFavoriteItem(itemId = itemId.toUUID(), userId = user) else api.userDataApi.unmarkFavoriteItem(itemId = itemId.toUUID(), userId = user)
        true
    } ?: false

    private suspend fun items(request: GetItemsRequest, fields: List<ItemFields> = FIELDS, total: Boolean = false): BaseItemDtoQueryResult = api.libraryApi.getItems(
        request.copy(
            userId = user, recursive = true, fields = fields, enableUserData = true, imageTypeLimit = 1, enableImageTypes = IMAGES, enableTotalRecordCount = total,
        ),
    ).content

    private suspend fun <T> call(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e is ProxyExpiredException || e.proxyChallenge()) throw ProxyExpiredException()
        AppLog.w(TAG, "Music request failed", e)
        null
    }

    /** One row that fails does not take the page with it. */
    private suspend fun <T> part(block: suspend () -> List<T>): List<T> = call(block).orEmpty()

    private fun MusicSort.keys(): List<ItemSortBy> = when (this) {
        MusicSort.NAME -> listOf(ItemSortBy.SORT_NAME)
        MusicSort.NEWEST -> listOf(ItemSortBy.DATE_CREATED, ItemSortBy.SORT_NAME)
        MusicSort.YEAR -> listOf(ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME)
        MusicSort.MOST_PLAYED -> listOf(ItemSortBy.PLAY_COUNT, ItemSortBy.SORT_NAME)
        MusicSort.LAST_PLAYED -> listOf(ItemSortBy.DATE_PLAYED, ItemSortBy.SORT_NAME)
        MusicSort.RANDOM -> listOf(ItemSortBy.RANDOM)
    }

    private fun MusicSort.order(): List<SortOrder> = if (this == MusicSort.NAME || this == MusicSort.RANDOM) listOf(SortOrder.ASCENDING) else listOf(SortOrder.DESCENDING, SortOrder.ASCENDING)

    private companion object {
        const val TAG = "Music"
        const val TICKS_PER_MS = 10_000L
        const val ROW = 24
        const val RECENT_SONGS = 120
        const val ARTIST_SONGS = 50
        const val GENRE_ALBUMS = 60
        const val MIX = 200
        const val IDS_AT_ONCE = 100
        val PHOTO_TYPES = setOf("homevideos", "photos")
        val ALBUM = listOf(BaseItemKind.MUSIC_ALBUM)
        val SONG = listOf(BaseItemKind.AUDIO)
        val DESC = listOf(SortOrder.DESCENDING)
        val FIELDS = listOf(ItemFields.CHILD_COUNT, ItemFields.DATE_CREATED, ItemFields.GENRES)
        val SONG_FIELDS = listOf(ItemFields.MEDIA_SOURCES)
        val IMAGES = listOf(ImageType.PRIMARY, ImageType.BACKDROP, ImageType.THUMB)
    }
}

internal fun BaseItemDto.toSong(): Song {
    val source = mediaSources?.firstOrNull()
    val audio = source?.mediaStreams?.firstOrNull { it.type == MediaStreamType.AUDIO }
    val own = imageTags?.get(ImageType.PRIMARY)?.let { ImageRef(id.hex(), "Primary", it) }
    return Song(
        id = id.hex(),
        name = name.orEmpty(),
        artists = artistItems.orEmpty().map { NamedId(it.id.hex(), it.name.orEmpty()) },
        artist = artists?.filter { it.isNotBlank() }?.joinToString(", ")?.takeIf { it.isNotBlank() } ?: albumArtist,
        album = albumId?.let { NamedId(it.hex(), album.orEmpty()) },
        albumArtist = albumArtist,
        disc = parentIndexNumber,
        track = indexNumber,
        durationMs = (runTimeTicks ?: 0) / 10_000,
        cover = albumId?.let { album -> albumPrimaryImageTag?.let { ImageRef(album.hex(), "Primary", it) } } ?: own,
        favorite = userData?.isFavorite ?: false,
        hasLyrics = hasLyrics ?: false,
        mediaSourceId = source?.id,
        container = source?.container ?: container,
        codec = audio?.codec,
        bitrate = source?.bitrate,
        sampleRate = audio?.sampleRate,
        bitDepth = audio?.bitDepth,
        channels = audio?.channels,
    )
}
