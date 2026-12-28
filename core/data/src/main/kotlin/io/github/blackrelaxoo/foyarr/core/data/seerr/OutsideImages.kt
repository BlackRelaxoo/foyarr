package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress

/**
 * Pictures of titles that are not in the library. They come from Seerr's own picture cache, either
 * through the plugin (a path below the Jellyfin address) or from the directly connected Seerr (a whole
 * address). The TV never asks TMDB itself: that would tell a third party what is looked at here.
 */
object OutsideImages {
    private const val PLUGIN = "/FoyarrCompanion/v1/images/"
    private const val TMDB = "imageproxy/tmdb/t/p/"

    private enum class Size(val plugin: String, val tmdb: String, val width: Int, val larger: String?) {
        POSTER("poster", "w300_and_h450_face", 300, "POSTER_LARGE"),
        POSTER_LARGE("poster-large", "w600_and_h900_bestv2", 600, null),
        BACKDROP("backdrop", "w1280", 1280, "BACKDROP_LARGE"),
        BACKDROP_LARGE("backdrop-large", "w1920_and_h800_multi_faces", 1920, null),
    }

    /** A picture the plugin names; anything but one of its own pictures is not loaded. */
    fun ofPlugin(path: String?): ImageRef? = path?.takeIf { it.startsWith(PLUGIN) && ".." !in it }?.let { ImageRef("", "", "", it) }

    /** A picture of TMDB's [file] through the Seerr at [seerr]. */
    fun ofSeerr(seerr: ServerAddress, file: String?, backdrop: Boolean): ImageRef? = file?.takeIf { it.startsWith("/") }?.let {
        val size = if (backdrop) Size.BACKDROP else Size.POSTER
        ImageRef("", "", "", seerr.baseUrl.newBuilder().addPathSegments(TMDB + size.tmdb).addPathSegments(it.trimStart('/')).build().toString())
    }

    /** The address of [path] in the smallest size that is at least [width] pixels wide, if there is one. */
    internal fun url(path: String, jellyfin: ServerAddress, width: Int): String {
        val ofPlugin = path.startsWith(PLUGIN)
        fun Size.name(): String = if (ofPlugin) plugin else tmdb
        val size = Size.entries.firstOrNull { "/${it.name()}/" in path }
        val better = size?.larger?.let(Size::valueOf)?.takeIf { width > size.width }
        val sized = if (size != null && better != null) path.replace("/${size.name()}/", "/${better.name()}/") else path
        return if (ofPlugin) jellyfin.resolve(sized).toString() else sized
    }
}
