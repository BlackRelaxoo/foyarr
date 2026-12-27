package io.github.blackrelaxoo.foyarr.core.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Gets the next episode ready while the credits of this one run (IDEAS W4): asks the server how
 * to play it, and for a file the server sends as it is, fetches its first [bytes] into [cache].
 * The next player starts from those answers and reads the start from the cache, so the next
 * episode begins almost at once. Everything goes through the one [httpClient]; transcoded
 * streams are not fetched ahead, because that would start the server's transcoder for nothing.
 */
@OptIn(UnstableApi::class)
class NextPreload(
    val itemId: String,
    private val resolver: StreamResolver,
    nextCache: NextCache?,
    private val httpClient: OkHttpClient,
    scope: CoroutineScope,
    private val bytes: Long = PRELOAD_BYTES,
) {
    private val cache: Cache? = nextCache?.cache
    private var writer: CacheWriter? = null

    private val prepared: Deferred<ResolvedStream?> = scope.async {
        try {
            resolver.resolve(itemId, 0, PlayOptions())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The episode starts the normal way then; that shows the error if there is one.
            AppLog.i(TAG, "Fetching ahead failed: ${e::class.simpleName}")
            null
        }
    }

    @Volatile private var dropped = false

    init {
        if (cache != null) {
            scope.launch {
                val stream = prepared.await()?.stream?.takeIf { !it.hls } ?: return@launch
                withContext(Dispatchers.IO) {
                    // Only one episode is kept ahead.
                    val key = FoyarrPlayer.cacheKey(stream)
                    cache.keys.filter { it != key }.forEach(cache::removeResource)
                    val source = CacheDataSource.Factory()
                        .setCache(cache)
                        .setUpstreamDataSourceFactory(OkHttpDataSource.Factory(httpClient))
                        .createDataSourceForDownloading()
                    val spec = DataSpec.Builder().setUri(stream.url.toString()).setKey(key).setPosition(0).setLength(bytes).build()
                    val cacheWriter = CacheWriter(source, spec, null, null)
                    writer = cacheWriter
                    try {
                        ensureActive()
                        cacheWriter.cache()
                        AppLog.i(TAG, "Start of the next episode fetched ahead")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLog.i(TAG, "Fetching the start ahead stopped: ${e::class.simpleName}")
                    } finally {
                        // Dropped while the writer still held the file: it can only be removed now.
                        if (dropped) runCatching { cache.removeResource(key) }
                    }
                }
            }
        }
    }

    /** The answers, if they are there already; the next player never waits for them. */
    @kotlin.OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun ready(): ResolvedStream? = if (prepared.isCompleted && !prepared.isCancelled) prepared.getCompleted() else null

    /** The next player takes over: the answers, if ready; what is cached stays, the fetching stops. */
    fun handOver(): ResolvedStream? {
        writer?.cancel()
        return ready().also { if (it == null) prepared.cancel() }
    }

    /** Not needed after all (the person left, or picked something else): stop and free the space. */
    fun cancel() {
        dropped = true
        writer?.cancel()
        prepared.cancel()
        val stream = ready()?.stream ?: return
        val store = cache ?: return
        if (!stream.hls) runCatching { store.removeResource(FoyarrPlayer.cacheKey(stream)) }
    }

    companion object {
        private const val TAG = "NextPreload"

        /** About half a minute of a typical film file; small enough for the smallest Fire TV. */
        const val PRELOAD_BYTES = 32L * 1024 * 1024

        /** Most the cache may hold, in case removing failed somewhere. */
        const val CACHE_BYTES = 96L * 1024 * 1024

    }
}

/** Where the start of the next episode is kept; one per app, in the app's cache folder. */
@OptIn(UnstableApi::class)
class NextCache(context: Context) {
    internal val cache: Cache = SimpleCache(File(context.cacheDir, "next"), LeastRecentlyUsedCacheEvictor(NextPreload.CACHE_BYTES), StandaloneDatabaseProvider(context))

    internal fun release() = cache.release()

    /** Drops every preloaded start, for example after a server was removed. */
    fun clear() = cache.keys.toList().forEach { cache.removeResource(it) }
}
