package io.github.blackrelaxoo.foyarr.search

import android.app.SearchManager
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import io.github.blackrelaxoo.foyarr.AppContainer
import io.github.blackrelaxoo.foyarr.FoyarrApplication
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.data.library.ImageRef
import io.github.blackrelaxoo.foyarr.core.data.library.ImageUrls
import io.github.blackrelaxoo.foyarr.core.data.library.ItemKind
import io.github.blackrelaxoo.foyarr.core.data.library.MediaItem
import io.github.blackrelaxoo.foyarr.core.data.library.ProxyExpiredException
import io.github.blackrelaxoo.foyarr.core.data.library.SearchResults
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request

/**
 * The TV's own search (PARITY "System-wide search"). Classic Android TV asks this provider while
 * the person types; Google TV and Fire TV only search partner catalogues and never ask.
 *
 * Only the launcher and the system's search may read it (GLOBAL_SEARCH, see the manifest). It
 * answers for the last profile used, and only when that profile has no PIN and the setting is on.
 * Pictures go through this provider too, so the proxy's sign-in also covers them.
 */
class SystemSearchProvider : ContentProvider() {
    // The provider starts before the Application; the container exists by the first query.
    private val container: AppContainer get() = (context!!.applicationContext as FoyarrApplication).container

    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val cursor = MatrixCursor(SystemSearch.COLUMNS)
        val term = (selectionArgs?.firstOrNull() ?: uri.lastPathSegment?.takeUnless { it == SearchManager.SUGGEST_URI_PATH_QUERY }).orEmpty().trim()
        if (term.length < 2) return cursor
        val profile = SystemSearch.profile(container) ?: return cursor
        val library = container.library(profile) ?: return cursor
        val results = runBlocking {
            withTimeoutOrNull(SystemSearch.TIMEOUT_MS) {
                try {
                    library.search(term)
                } catch (_: ProxyExpiredException) {
                    null
                }
            }
        } ?: return cursor
        SystemSearch.rows(results) { ref -> imageUri(ref) }.forEach(cursor::addRow)
        AppLog.i(TAG, "TV search: ${cursor.count} results")
        return cursor
    }

    private fun imageUri(ref: ImageRef): String = Uri.Builder().scheme("content").authority(authority())
        .appendPath("image").appendQueryParameter("item", ref.itemId).appendQueryParameter("type", ref.type).appendQueryParameter("tag", ref.tag)
        .build().toString()

    private fun authority() = context!!.getString(io.github.blackrelaxoo.foyarr.R.string.search_authority)

    /** A result's picture, loaded with the app's one client (proxy cookies and headers included). */
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val profile = SystemSearch.profile(container) ?: return null
        val ref = SystemSearch.imageRef(uri.getQueryParameter("item"), uri.getQueryParameter("type"), uri.getQueryParameter("tag")) ?: return null
        val address = container.serverOf(profile)?.address ?: return null
        val url = ImageUrls(address).url(ref, SystemSearch.CARD_WIDTH)
        val (read, write) = ParcelFileDescriptor.createPipe()
        container.backgroundScope.launch {
            ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                runCatching {
                    container.httpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        if (response.isSuccessful) response.body.byteStream().copyTo(out)
                    }
                }
            }
        }
        return read
    }

    override fun getType(uri: Uri): String = if (uri.pathSegments.firstOrNull() == "image") "image/*" else SearchManager.SUGGEST_MIME_TYPE

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    private companion object {
        const val TAG = "Search"
    }
}

/** What the TV's search gets, kept apart from Android so it can be tested on the JVM. */
object SystemSearch {
    const val TIMEOUT_MS = 4_000L
    const val CARD_WIDTH = 320
    private const val TICKS_PER_MS = 10_000L
    private val ID = Regex("[0-9a-f]{32}")
    private val TYPES = setOf("Primary", "Thumb", "Backdrop/0")

    val COLUMNS = arrayOf(
        "_id",
        SearchManager.SUGGEST_COLUMN_TEXT_1,
        SearchManager.SUGGEST_COLUMN_TEXT_2,
        "suggest_result_card_image",
        "suggest_production_year",
        "suggest_duration",
        SearchManager.SUGGEST_COLUMN_INTENT_DATA_ID,
    )

    /** The profile the TV's search speaks for: the last one used, never one with a PIN. */
    fun profile(container: AppContainer): Profile? =
        if (!container.settings.device.value.systemSearch) null else profileFor(container.profiles.lastUsed())

    fun profileFor(last: Profile?): Profile? = last?.takeUnless { it.locked }

    /** Films, series, episodes and other titles; people are left out, they have no page to play. */
    fun rows(results: SearchResults, image: (ImageRef) -> String): List<Array<Any?>> =
        (results.films + results.series + results.episodes + results.other).distinctBy { it.id }.mapIndexed { index, item ->
            arrayOf(
                index.toLong(),
                item.name,
                subtitle(item),
                (item.poster ?: item.wide)?.let(image),
                item.year,
                item.runTimeTicks?.takeIf { it > 0 }?.let { it / TICKS_PER_MS },
                item.id,
            )
        }

    private fun subtitle(item: MediaItem): String? = when (item.kind) {
        ItemKind.EPISODE -> listOfNotNull(
            item.seriesName,
            if (item.seasonNumber != null && item.episodeNumber != null) "S${item.seasonNumber} E${item.episodeNumber}" else null,
        ).joinToString(" · ").ifEmpty { null }
        else -> item.year?.toString()
    }

    /** A picture asked for by the TV; only Jellyfin item ids and the types the results name. */
    fun imageRef(itemId: String?, type: String?, tag: String?): ImageRef? {
        if (itemId == null || type == null || tag == null || !ID.matches(itemId) || type !in TYPES || tag.isBlank()) return null
        return ImageRef(itemId, type, tag)
    }
}

/** What the TV's search asked the app to show. */
sealed interface SystemRequest {
    data class Item(val itemId: String) : SystemRequest

    data class Search(val term: String) : SystemRequest

    companion object {
        private val ID = Regex("[0-9a-f]{32}")

        fun from(action: String?, data: Uri?, query: String?): SystemRequest? = when (action) {
            android.content.Intent.ACTION_VIEW ->
                data?.takeIf { it.scheme == "foyarr" && it.host == "item" }?.lastPathSegment?.takeIf(ID::matches)?.let(::Item)
            android.content.Intent.ACTION_SEARCH -> query?.trim()?.takeIf(String::isNotEmpty)?.let(::Search)
            else -> null
        }
    }
}
