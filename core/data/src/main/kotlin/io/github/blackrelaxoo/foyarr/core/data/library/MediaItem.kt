package io.github.blackrelaxoo.foyarr.core.data.library

import io.github.blackrelaxoo.foyarr.core.data.seerr.Outside
import io.github.blackrelaxoo.foyarr.core.data.seerr.OutsideImages
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.Serializable
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType

/** What an item is, as far as the TV cares. */
enum class ItemKind { MOVIE, SERIES, SEASON, EPISODE, BOX_SET, PLAYLIST, PERSON, VIDEO, FOLDER, CHANNEL, ALBUM, ARTIST, MUSIC_GENRE, PHOTO, OTHER }

/**
 * One image of an item on the server. The address is built only when the size is known. Titles from
 * Seerr are not on the server: their images have a [path], see [OutsideImages].
 */
@Serializable
data class ImageRef(val itemId: String, val type: String, val tag: String, val path: String? = null)

/** A person in the credits of an item. */
@Serializable
data class Credit(val id: String, val name: String, val role: String? = null, val type: String, val image: ImageRef? = null)

/**
 * An item of the library with this profile's data (position, played, favourite). Small on purpose:
 * rows of the home screen are kept in a local cache. Times are epoch milliseconds.
 */
@Serializable
data class MediaItem(
    val id: String,
    val name: String,
    val kind: ItemKind,
    val year: Int? = null,
    val endYear: Int? = null,
    val runTimeTicks: Long = 0,
    val positionTicks: Long = 0,
    val played: Boolean = false,
    val favorite: Boolean = false,
    /** Thumbs up (true) or down (false), Jellyfin's "likes"; null when not rated. */
    val likes: Boolean? = null,
    val lastPlayedMs: Long? = null,
    val playCount: Int = 0,
    val unplayedCount: Int? = null,
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val communityRating: Float? = null,
    val criticRating: Float? = null,
    val officialRating: String? = null,
    val overview: String? = null,
    val seriesId: String? = null,
    val seriesName: String? = null,
    val seasonId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val childCount: Int? = null,
    /** Series: how many episodes it has. */
    val episodeCount: Int? = null,
    /** Extras: "Trailer", "BehindTheScenes", "DeletedScene", … */
    val extraType: String? = null,
    /** Release date (people: birth date), epoch milliseconds. */
    val premiereMs: Long? = null,
    /** An episode the server knows of but has no file for. */
    val missing: Boolean = false,
    val width: Int? = null,
    val height: Int? = null,
    val dateCreatedMs: Long? = null,
    /** Series and collections: when the newest episode or title was added. */
    val lastAddedMs: Long? = null,
    /** Production countries, only when asked for. */
    val countries: List<String> = emptyList(),
    val seriesStatus: String? = null,
    val collectionType: String? = null,
    /** Portrait poster (episodes: the series poster). */
    val poster: ImageRef? = null,
    /** Wide background (episodes: the series background). */
    val backdrop: ImageRef? = null,
    /** Transparent title image (episodes: the series logo). */
    val logo: ImageRef? = null,
    /** Wide image for wide tiles: episode still, thumb, else background. */
    val wide: ImageRef? = null,
    /** A wide banner, for grids that show banners. */
    val banner: ImageRef? = null,
    /** This profile may delete the item from the server (only known on the details page). */
    val canDelete: Boolean = false,
    val people: List<Credit> = emptyList(),
    /** Albums: who made it. */
    val artist: String? = null,
    /** A song, or a playlist of songs and not of films. */
    val audio: Boolean = false,
    /** A title from Seerr (IDEAS S1 to S5), which need not be on the server; null for everything of the library. */
    val outside: Outside? = null,
) {
    val progress: Float get() = if (runTimeTicks > 0) (positionTicks.toFloat() / runTimeTicks).coerceIn(0f, 1f) else 0f
    val remainingTicks: Long get() = (runTimeTicks - positionTicks).coerceAtLeast(0)
    val resumable: Boolean get() = positionTicks > 0 && !played
    val playable: Boolean get() = outside == null && (kind == ItemKind.MOVIE || kind == ItemKind.EPISODE || kind == ItemKind.VIDEO)
    val is4k: Boolean get() = (width ?: 0) >= 3200 || (height ?: 0) >= 2000
}

/**
 * Builds image addresses in the size they are shown, so the server sends no more than needed;
 * two thirds of it when [small] says so, for a TV that does not keep up.
 */
class ImageUrls(private val address: ServerAddress, private val small: () -> Boolean = { false }) {
    fun url(ref: ImageRef, width: Int, height: Int? = null): String =
        if (small()) build(ref, width * 2 / 3, height?.let { it * 2 / 3 }) else build(ref, width, height)

    private fun build(ref: ImageRef, width: Int, height: Int?): String =
        ref.path?.let { OutsideImages.url(it, address, width) } ?: address.resolve("Items/${ref.itemId}/Images/${ref.type}").newBuilder()
            .addQueryParameter("tag", ref.tag)
            .apply {
                if (height != null) {
                    addQueryParameter("fillWidth", width.toString())
                    addQueryParameter("fillHeight", height.toString())
                } else {
                    addQueryParameter("maxWidth", width.toString())
                }
            }
            .addQueryParameter("quality", "90")
            .build()
            .toString()
}

private val zone: ZoneId get() = ZoneId.systemDefault()

internal fun LocalDateTime.epochMs(): Long = atZone(zone).toInstant().toEpochMilli()

internal fun java.util.UUID.hex(): String = toString().replace("-", "")

internal fun BaseItemDto.toMediaItem(peopleLimit: Int = PEOPLE_LIMIT): MediaItem {
    val id = id.hex()
    val kind = when (type) {
        BaseItemKind.MOVIE -> ItemKind.MOVIE
        BaseItemKind.SERIES -> ItemKind.SERIES
        BaseItemKind.SEASON -> ItemKind.SEASON
        BaseItemKind.EPISODE -> ItemKind.EPISODE
        BaseItemKind.BOX_SET -> ItemKind.BOX_SET
        BaseItemKind.PLAYLIST -> ItemKind.PLAYLIST
        BaseItemKind.PERSON -> ItemKind.PERSON
        BaseItemKind.VIDEO, BaseItemKind.MUSIC_VIDEO, BaseItemKind.TRAILER -> ItemKind.VIDEO
        BaseItemKind.MUSIC_ALBUM -> ItemKind.ALBUM
        BaseItemKind.MUSIC_ARTIST -> ItemKind.ARTIST
        BaseItemKind.MUSIC_GENRE -> ItemKind.MUSIC_GENRE
        BaseItemKind.PHOTO -> ItemKind.PHOTO
        BaseItemKind.TV_CHANNEL, BaseItemKind.LIVE_TV_CHANNEL -> ItemKind.CHANNEL
        BaseItemKind.FOLDER, BaseItemKind.COLLECTION_FOLDER, BaseItemKind.USER_VIEW, BaseItemKind.PHOTO_ALBUM,
        BaseItemKind.MANUAL_PLAYLISTS_FOLDER, BaseItemKind.PLAYLISTS_FOLDER,
        -> ItemKind.FOLDER
        else -> ItemKind.OTHER
    }
    val primary = imageTags?.get(ImageType.PRIMARY)?.let { ImageRef(id, "Primary", it) }
    val ownBackdrop = backdropImageTags?.firstOrNull()?.let { ImageRef(id, "Backdrop/0", it) }
    val parentBackdrop = parentBackdropItemId?.let { parent -> parentBackdropImageTags?.firstOrNull()?.let { ImageRef(parent.hex(), "Backdrop/0", it) } }
    val ownThumb = imageTags?.get(ImageType.THUMB)?.let { ImageRef(id, "Thumb", it) }
    val parentThumb = parentThumbItemId?.let { parent -> parentThumbImageTag?.let { ImageRef(parent.hex(), "Thumb", it) } }
    val ownLogo = imageTags?.get(ImageType.LOGO)?.let { ImageRef(id, "Logo", it) }
    val parentLogo = parentLogoItemId?.let { parent -> parentLogoImageTag?.let { ImageRef(parent.hex(), "Logo", it) } }
    val seriesPoster = seriesId?.let { series -> seriesPrimaryImageTag?.let { ImageRef(series.hex(), "Primary", it) } }
    val episode = kind == ItemKind.EPISODE
    val backdrop = ownBackdrop ?: parentBackdrop
    return MediaItem(
        id = id,
        name = name.orEmpty(),
        kind = kind,
        year = productionYear,
        endYear = endDate?.year,
        runTimeTicks = runTimeTicks ?: 0,
        positionTicks = userData?.playbackPositionTicks ?: 0,
        played = userData?.played ?: false,
        favorite = userData?.isFavorite ?: false,
        likes = userData?.likes,
        lastPlayedMs = userData?.lastPlayedDate?.epochMs(),
        playCount = userData?.playCount ?: 0,
        unplayedCount = userData?.unplayedItemCount,
        genres = genres.orEmpty(),
        tags = tags.orEmpty(),
        communityRating = communityRating,
        criticRating = criticRating,
        officialRating = officialRating,
        overview = overview?.take(OVERVIEW_LIMIT),
        seriesId = seriesId?.hex(),
        seriesName = seriesName,
        seasonId = seasonId?.hex(),
        seasonNumber = if (episode) parentIndexNumber else if (kind == ItemKind.SEASON) indexNumber else null,
        episodeNumber = if (episode) indexNumber else null,
        childCount = childCount,
        episodeCount = recursiveItemCount,
        extraType = extraType?.serialName,
        premiereMs = premiereDate?.epochMs(),
        missing = locationType == org.jellyfin.sdk.model.api.LocationType.VIRTUAL,
        width = width,
        height = height,
        dateCreatedMs = dateCreated?.epochMs(),
        lastAddedMs = dateLastMediaAdded?.epochMs(),
        countries = productionLocations.orEmpty(),
        seriesStatus = status,
        collectionType = collectionType?.serialName,
        poster = if (episode) seriesPoster ?: primary else primary ?: seriesPoster,
        backdrop = backdrop,
        logo = ownLogo ?: parentLogo,
        wide = when {
            episode -> primary ?: parentThumb ?: backdrop
            type == BaseItemKind.PHOTO || type == BaseItemKind.PHOTO_ALBUM -> primary ?: ownThumb
            else -> ownThumb ?: backdrop ?: parentThumb
        },
        banner = imageTags?.get(ImageType.BANNER)?.let { ImageRef(id, "Banner", it) },
        canDelete = canDelete ?: false,
        people = people.orEmpty().filter { it.name != null }.take(peopleLimit).map { person ->
            Credit(
                id = person.id.hex(),
                name = person.name.orEmpty(),
                role = person.role,
                type = person.type.serialName,
                image = person.primaryImageTag?.let { ImageRef(person.id.hex(), "Primary", it) },
            )
        },
        artist = albumArtist?.takeIf { it.isNotBlank() } ?: artists?.firstOrNull { it.isNotBlank() },
        audio = type == BaseItemKind.AUDIO || (kind == ItemKind.PLAYLIST && mediaType == org.jellyfin.sdk.model.api.MediaType.AUDIO),
    )
}

private const val OVERVIEW_LIMIT = 600
private const val PEOPLE_LIMIT = 40
