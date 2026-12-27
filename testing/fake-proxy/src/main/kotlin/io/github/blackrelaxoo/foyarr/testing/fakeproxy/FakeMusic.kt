package io.github.blackrelaxoo.foyarr.testing.fakeproxy

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import mockwebserver3.MockResponse
import okhttp3.HttpUrl
import okio.Buffer

/** A music library as Jellyfin 12 answers it: artists, albums, songs, playlists, genres, instant mix, lyrics and streams. */
class FakeMusic(private val serverId: String = "f0b3381645f04afb9a0e392e74b6a1b0") {
    data class Artist(val id: String, val name: String)
    data class Album(val id: String, val name: String, val artist: Artist, val year: Int, val genre: String, val order: Int, val cover: Boolean = true)
    data class Track(
        val id: String, val name: String, val album: Album, val number: Int, val disc: Int = 1, val seconds: Int = 200,
        val codec: String = "flac", val container: String = "flac", val bitrate: Int = 900_000, val guest: Artist? = null,
    )
    data class Playlist(val id: String, val name: String, val tracks: List<String>)

    val albums = CopyOnWriteArrayList<Album>()
    val tracks = CopyOnWriteArrayList<Track>()
    val playlists = CopyOnWriteArrayList<Playlist>()

    /** Lyrics by song id: text and start in ms, or null for lyrics without times. */
    val lyrics = ConcurrentHashMap<String, List<Pair<String, Long?>>>()

    /** "userId/itemId" of favourites; play counts by the same key. */
    val favorites = CopyOnWriteArrayList<String>()
    val playCounts = ConcurrentHashMap<String, Int>()

    /** The bytes of every song. */
    @Volatile var file: ByteArray = "fake-song".toByteArray()

    /** Songs the server converted, by id, and the streams that were asked for. */
    val converted = CopyOnWriteArrayList<String>()
    val streams = CopyOnWriteArrayList<String>()

    private val artists: List<Artist> get() = (albums.map { it.artist } + tracks.mapNotNull { it.guest }).distinct().sortedBy { it.name.lowercase() }

    fun artist(name: String) = artists.first { it.name == name }
    fun album(name: String) = albums.first { it.name == name }
    fun track(name: String) = tracks.first { it.name == name }

    /** Twelve invented albums by six invented artists, two playlists, and lyrics with and without times. */
    fun fill() = apply {
        val names = listOf("Velvet Harbour", "Nora Lindqvist", "The Paper Kites Club", "Kolibri", "Mondlicht Trio", "Static Garden")
        val titles = listOf("Low Tide", "Harbour Lights", "Winterlicht", "Second Skin", "Paper Planes at Dawn", "Rooftop Letters", "Kolibri", "Im Flug", "Nachtstücke", "Blaue Stunde", "Overgrown", "Signal and Moss")
        val genres = listOf("Indie", "Folk", "Indie", "Electronic", "Jazz", "Electronic")
        val words = listOf("Open Water", "Lanterns", "Slow Return", "Paper Moon", "Glass Houses", "Undertow", "Northbound", "Afterglow")
        val people = names.mapIndexed { i, name -> Artist(id("a", i), name) }
        titles.forEachIndexed { i, title ->
            val album = Album(id("b", i), title, people[i / 2], 2010 + i, genres[i / 2], i, cover = i != 5)
            albums += album
            repeat(8) { n ->
                val number = i * 8 + n
                tracks += Track(
                    id("c", number), if (i == 0) words[n] else "${words[n]} ${i + 1}", album, n + 1, disc = if (i == 1 && n >= 4) 2 else 1, seconds = 170 + (number * 37) % 140,
                    codec = if (i == 3) "alac" else "flac", container = if (i == 3) "mov,mp4,m4a" else "flac", guest = if (i == 0 && n == 3) people[1] else null,
                )
            }
        }
        playlists += Playlist(id("d", 0), "Sunday Morning", listOf(0, 9, 34, 65).map { id("c", it) })
        playlists += Playlist(id("d", 1), "Road Trip", listOf(12, 40, 81).map { id("c", it) })
        lyrics[id("c", 0)] = listOf("Out past the harbour wall" to 0L, "the water learns our names" to 4_000L, "" to 8_000L, "Hold the lantern a little higher" to 12_000L, "until the coast is gone" to 16_000L, "Open water, open sky" to 20_000L)
        lyrics[id("c", 1)] = List(24) { "A line without a time, number ${it + 1}" to null }
    }

    private fun id(kind: String, number: Int) = "e$kind" + number.toString().padStart(30, '0')

    private fun knows(id: String) = albums.any { it.id == id } || tracks.any { it.id == id } || playlists.any { it.id == id } || artists.any { it.id == id } || genreNamed(id) != null

    private fun genreNamed(id: String) = albums.map { it.genre }.distinct().firstOrNull { genreId(it) == id }
    private fun genreId(name: String) = UUID.nameUUIDFromBytes("music/$name".toByteArray()).toString().replace("-", "")

    /** The answer, or null when the request is not about music. */
    fun handle(method: String, url: HttpUrl, userId: String): MockResponse? {
        val path = url.encodedPath
        val parts = path.trim('/').split('/')
        fun q(name: String) = url.queryParameterNames.firstOrNull { it.equals(name, ignoreCase = true) }?.let { n -> url.queryParameterValues(n).filterNotNull().flatMap { it.split(',', '|') }.filter { it.isNotEmpty() } }.orEmpty()
        fun ids(name: String) = q(name).map { it.replace("-", "") }
        val id = parts.getOrNull(1)?.replace("-", "").orEmpty()
        fun liked(item: String) = "$userId/$item" in favorites
        fun plays(item: String) = playCounts["$userId/$item"] ?: 0
        fun page(all: List<JsonElement>): MockResponse {
            val start = q("startIndex").firstOrNull()?.toInt() ?: 0
            return json(buildJsonObject {
                put("Items", JsonArray(all.drop(start).take(q("limit").firstOrNull()?.toInt() ?: Int.MAX_VALUE)))
                put("TotalRecordCount", all.size)
                put("StartIndex", start)
            }.toString())
        }
        val favoritesOnly = q("isFavorite") == listOf("true") || "IsFavorite" in q("filters")
        val term = q("searchTerm").firstOrNull()
        val descending = q("sortOrder").firstOrNull() == "Descending"
        fun <T> List<T>.ordered(name: (T) -> String, year: (T) -> Int, added: (T) -> Int, count: (T) -> Int): List<T> {
            val key: Comparator<T> = when (q("sortBy").firstOrNull()) {
                "DateCreated" -> compareBy(added)
                "ProductionYear" -> compareBy(year)
                "PlayCount", "DatePlayed" -> compareBy(count)
                "Random" -> return shuffled(java.util.Random(7))
                "SortName", null -> compareBy { name(it).lowercase() }
                else -> return this
            }
            return sortedWith(if (descending) key.reversed() else key)
        }
        return when {
            path == "/Artists" || path == "/Artists/AlbumArtists" -> {
                val from = if (path == "/Artists") artists else albums.map { it.artist }.distinct().sortedBy { it.name.lowercase() }
                page(from.filter { (!favoritesOnly || liked(it.id)) && (term == null || it.name.contains(term, true)) }.let { if (descending) it.reversed() else it }.map { artistJson(it, userId) })
            }
            path == "/Genres" && ids("parentId").firstOrNull() == LIBRARY -> page(albums.map { it.genre }.distinct().sorted().map(::genreJson))
            path == "/Items" -> {
                val types = q("includeItemTypes")
                val asked = ids("ids")
                val parent = ids("parentId").firstOrNull()
                val genre = ids("genreIds").firstOrNull()?.let(::genreNamed)
                when {
                    asked.isNotEmpty() && asked.all(::knows) -> page(asked.mapNotNull { one -> itemJson(one, userId) })
                    types == listOf("Audio") -> page(
                        tracks.filter { track ->
                            (!favoritesOnly || liked(track.id)) && (term == null || track.name.contains(term, true)) && ("IsPlayed" !in q("filters") || plays(track.id) > 0) &&
                                (parent == null || parent == LIBRARY || track.album.id == parent) && (genre == null || track.album.genre == genre) &&
                                (ids("artistIds").firstOrNull()?.let { it == track.album.artist.id || it == track.guest?.id } ?: true)
                        }.ordered({ it.name }, { it.album.year }, { it.album.order }, { plays(it.id) }).map { trackJson(it, userId) },
                    )
                    types == listOf("MusicAlbum") -> page(
                        albums.filter { album ->
                            (!favoritesOnly || liked(album.id)) && (term == null || album.name.contains(term, true)) && (genre == null || album.genre == genre) &&
                                (ids("albumArtistIds").firstOrNull()?.let { it == album.artist.id } ?: true) &&
                                (ids("contributingArtistIds").firstOrNull()?.let { guest -> tracks.any { it.album == album && it.guest?.id == guest } } ?: true)
                        }.ordered({ it.name }, { it.year }, { it.order }, { 0 }).map { albumJson(it, userId) },
                    )
                    types == listOf("Playlist") && "Audio" in q("mediaTypes") -> page(playlists.filter { !favoritesOnly || liked(it.id) }.map { playlistJson(it, userId) })
                    else -> null
                }
            }
            parts.size < 2 || !knows(id) -> null
            parts[0] == "Playlists" && parts.getOrNull(2) == "Items" -> page(playlists.first { it.id == id }.tracks.map { one -> trackJson(tracks.first { it.id == one }, userId) })
            parts[0] == "UserFavoriteItems" -> {
                favorites.remove("$userId/$id")
                if (method == "POST") favorites += "$userId/$id"
                json(userData(id, userId).toString())
            }
            parts[0] == "Items" && parts.size == 2 && method == "GET" -> json(itemJson(id, userId).toString())
            parts[0] == "Items" && parts.getOrNull(2) == "InstantMix" -> {
                val genreName = tracks.firstOrNull { it.id == id }?.album?.genre ?: albums.firstOrNull { it.id == id }?.genre ?: albums.firstOrNull { it.artist.id == id }?.genre ?: genreNamed(id)
                val own = tracks.firstOrNull { it.id == id }
                page((listOfNotNull(own) + tracks.filter { it != own && (genreName == null || it.album.genre == genreName) }).map { trackJson(it, userId) })
            }
            parts[0] == "Items" && parts.getOrNull(2) == "PlaybackInfo" -> {
                converted += id
                json(buildJsonObject {
                    putJsonArray("MediaSources") { add(source(tracks.first { it.id == id }, "/audio/$id/main.m3u8?MediaSourceId=$id&PlaySessionId=music$id")) }
                    put("PlaySessionId", "music$id")
                }.toString())
            }
            parts[0].equals("Audio", true) && parts.getOrNull(2) == "Lyrics" -> lyrics[id]?.let { lines ->
                json(buildJsonObject {
                    putJsonObject("Metadata") {}
                    putJsonArray("Lyrics") { lines.forEach { (text, start) -> add(buildJsonObject { put("Text", text); start?.let { put("Start", it * 10_000) } }) } }
                }.toString())
            } ?: MockResponse.Builder().code(404).build()
            parts[0].equals("Audio", true) -> {
                streams += path + "?" + url.encodedQuery.orEmpty()
                MockResponse.Builder().code(200).addHeader("Content-Type", "audio/flac").body(Buffer().write(file)).build()
            }
            else -> null
        }
    }

    private fun json(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "application/json; charset=utf-8").body(body).build()

    private fun itemJson(id: String, userId: String): JsonObject? =
        albums.firstOrNull { it.id == id }?.let { albumJson(it, userId) } ?: tracks.firstOrNull { it.id == id }?.let { trackJson(it, userId) }
            ?: artists.firstOrNull { it.id == id }?.let { artistJson(it, userId) } ?: playlists.firstOrNull { it.id == id }?.let { playlistJson(it, userId) }
            ?: genreNamed(id)?.let(::genreJson)

    private fun base(id: String, name: String, type: String, folder: Boolean, image: Boolean, more: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}) = buildJsonObject {
        put("Name", name); put("ServerId", serverId); put("Id", id); put("Type", type); put("IsFolder", folder)
        putJsonObject("ImageTags") { if (image) put("Primary", "mu${id.takeLast(6)}") }
        putJsonArray("BackdropImageTags") {}
        more()
    }

    private fun userData(id: String, userId: String) = buildJsonObject {
        val count = playCounts["$userId/$id"] ?: 0
        put("PlaybackPositionTicks", 0); put("PlayCount", count); put("IsFavorite", "$userId/$id" in favorites); put("Played", count > 0); put("Key", id); put("ItemId", id)
    }

    private fun named(artist: Artist) = buildJsonObject { put("Name", artist.name); put("Id", artist.id) }

    private fun artistJson(artist: Artist, userId: String) = base(artist.id, artist.name, "MusicArtist", true, true) {
        put("Overview", "${artist.name} make quiet songs for long evenings.")
        put("UserData", userData(artist.id, userId))
    }

    private fun albumJson(album: Album, userId: String) = base(album.id, album.name, "MusicAlbum", true, album.cover) {
        put("ProductionYear", album.year); put("AlbumArtist", album.artist.name)
        putJsonArray("AlbumArtists") { add(named(album.artist)) }
        putJsonArray("ArtistItems") { add(named(album.artist)) }
        putJsonArray("Artists") { add(JsonPrimitive(album.artist.name)) }
        putJsonArray("Genres") { add(JsonPrimitive(album.genre)) }
        put("ChildCount", tracks.count { it.album == album })
        put("UserData", userData(album.id, userId))
    }

    private fun playlistJson(playlist: Playlist, userId: String) = base(playlist.id, playlist.name, "Playlist", true, true) {
        put("MediaType", "Audio"); put("ChildCount", playlist.tracks.size); put("UserData", userData(playlist.id, userId))
    }

    private fun genreJson(name: String) = base(genreId(name), name, "MusicGenre", true, false)

    private fun trackJson(track: Track, userId: String) = base(track.id, track.name, "Audio", false, false) {
        val by = listOfNotNull(track.album.artist, track.guest)
        put("MediaType", "Audio"); put("RunTimeTicks", track.seconds * 10_000_000L); put("IndexNumber", track.number); put("ParentIndexNumber", track.disc)
        put("Album", track.album.name); put("AlbumId", track.album.id); put("AlbumArtist", track.album.artist.name); put("ProductionYear", track.album.year)
        if (track.album.cover) put("AlbumPrimaryImageTag", "mu${track.album.id.takeLast(6)}")
        putJsonArray("Artists") { by.forEach { add(JsonPrimitive(it.name)) } }
        putJsonArray("ArtistItems") { by.forEach { add(named(it)) } }
        put("HasLyrics", lyrics.containsKey(track.id))
        putJsonArray("MediaSources") { add(source(track, null)) }
        put("UserData", userData(track.id, userId))
    }

    private fun source(track: Track, transcoding: String?) = buildJsonObject {
        put("Protocol", "File"); put("Id", track.id); put("Type", "Default"); put("Container", track.container); put("Name", track.name)
        put("IsRemote", false); put("RunTimeTicks", track.seconds * 10_000_000L); put("SupportsTranscoding", true)
        put("SupportsDirectStream", transcoding == null); put("SupportsDirectPlay", transcoding == null); put("IsInfiniteStream", false)
        put("RequiresOpening", false); put("RequiresClosing", false); put("RequiresLooping", false); put("SupportsProbing", true)
        put("ReadAtNativeFramerate", false); put("IgnoreDts", false); put("IgnoreIndex", false); put("GenPtsInput", false)
        put("Bitrate", track.bitrate); put("TranscodingSubProtocol", if (transcoding == null) "http" else "hls"); put("HasSegments", false)
        transcoding?.let { put("TranscodingUrl", it); put("TranscodingContainer", "ts") }
        putJsonArray("MediaStreams") {
            add(buildJsonObject {
                put("Codec", track.codec); put("Type", "Audio"); put("Index", 0); put("Channels", 2); put("SampleRate", 44_100); put("BitDepth", 16); put("BitRate", track.bitrate)
                put("IsDefault", true); put("IsForced", false); put("IsExternal", false); put("IsInterlaced", false); put("IsTextSubtitleStream", false)
                put("SupportsExternalStream", false); put("IsHearingImpaired", false); put("IsOriginal", true); put("Level", 0); put("VideoRange", "Unknown"); put("VideoRangeType", "Unknown")
            })
        }
    }

    companion object {
        const val LIBRARY = "ee000000000000000000000000000001"
    }
}
