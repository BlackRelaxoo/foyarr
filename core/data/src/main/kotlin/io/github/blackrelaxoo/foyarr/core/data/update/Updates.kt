package io.github.blackrelaxoo.foyarr.core.data.update

import io.github.blackrelaxoo.foyarr.core.network.log.AppLog
import io.github.blackrelaxoo.foyarr.core.network.text
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** A newer version of the app, from its GitHub releases. */
data class AppUpdate(val version: String, val notes: String, val apk: HttpUrl, val checksum: HttpUrl, val bytes: Long)

/**
 * Looks for a newer Foyarr on GitHub and downloads it (IDEAS A2), through the app's one client:
 * GitHub is not a saved server, so it gets neither cookies nor tokens. The checksum only catches a
 * broken download: it lies next to the APK. What counts is the key the APK is signed with, which the
 * app compares before installing (`SameKey.kt`) and Android once more.
 */
class Updates(
    private val client: OkHttpClient,
    private val currentVersion: String,
    private val releases: HttpUrl = "https://api.github.com/repos/BlackRelaxoo/foyarr/releases?per_page=20".toHttpUrl(),
    /** Where the files may come from. */
    private val downloadHost: String = "github.com",
) {
    /** The newest release after this version; null when there is none. Throws [IOException] when GitHub does not answer. */
    suspend fun newest(preReleases: Boolean): AppUpdate? = withContext(Dispatchers.IO) {
        val current = versionCode(currentVersion) ?: return@withContext null
        val body = client.newCall(Request.Builder().url(releases).header("Accept", "application/vnd.github+json").build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub answered ${response.code}")
            response.body.text(limit = 4L * 1024 * 1024)
        }
        val found = runCatching { JSON.decodeFromString<List<Release>>(body) }.getOrElse { throw IOException("Unexpected answer from GitHub") }
        found.filter { !it.draft && (preReleases || !it.preRelease) }
            .mapNotNull { release -> release.toUpdate()?.let { update -> versionCode(update.version)?.let { it to update } } }
            .filter { it.first > current }
            .maxByOrNull { it.first }?.second
    }

    private fun Release.toUpdate(): AppUpdate? {
        val version = tag.removePrefix("v")
        val apk = assets.firstOrNull { it.name == "foyarr-$version.apk" } ?: return null
        val checksum = assets.firstOrNull { it.name == "foyarr-$version.apk.sha256" } ?: return null
        return AppUpdate(version, notes.orEmpty(), apk.address() ?: return null, checksum.address() ?: return null, apk.size)
    }

    private fun Asset.address(): HttpUrl? = url.toHttpUrlOrNull()?.takeIf { it.host == downloadHost }

    /** Downloads [update] into [folder] (emptied first) and checks it; [progress] from 0 to 1. */
    suspend fun download(update: AppUpdate, folder: File, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        folder.deleteRecursively()
        folder.mkdirs()
        val expected = client.newCall(Request.Builder().url(update.checksum).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("No checksum: ${response.code}")
            response.body.text().trim().substringBefore(' ').lowercase()
        }
        val file = File(folder, "foyarr.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        client.newCall(Request.Builder().url(update.apk).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("No download: ${response.code}")
            val total = response.body.contentLength().takeIf { it > 0 } ?: update.bytes
            var done = 0L
            file.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                val input = response.body.byteStream()
                while (true) {
                    ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    done += read
                    if (total > 0) progress((done.toFloat() / total).coerceAtMost(1f))
                }
            }
        }
        if (digest.digest().joinToString("") { "%02x".format(it) } != expected) {
            file.delete()
            AppLog.w("Updates", "The downloaded update does not match its checksum")
            throw IOException("Checksum does not match")
        }
        file
    }

    @Serializable
    private data class Release(
        @SerialName("tag_name") val tag: String,
        val draft: Boolean = false,
        @SerialName("prerelease") val preRelease: Boolean = false,
        @SerialName("body") val notes: String? = null,
        val assets: List<Asset> = emptyList(),
    )

    @Serializable
    private data class Asset(val name: String, @SerialName("browser_download_url") val url: String, val size: Long = 0)

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }
        private val VERSION = Regex("""(\d{1,3})\.(\d{1,2})\.(\d{1,2})(?:-(alpha|beta|rc)\.(\d{1,2}))?""")
        private val STAGES = mapOf("alpha" to 0, "beta" to 30, "rc" to 60)

        /** The same order as the build's versionCode (`AppVersion`); null for anything else. */
        fun versionCode(version: String): Int? {
            val (major, minor, patch, stage, number) = VERSION.matchEntire(version)?.destructured ?: return null
            val last = if (stage.isEmpty()) 99 else STAGES.getValue(stage) + number.toInt()
            return major.toInt() * 1_000_000 + minor.toInt() * 10_000 + patch.toInt() * 100 + last
        }

        /** Whether [version] is an alpha, a beta or a release candidate. */
        fun isTestVersion(version: String): Boolean = "-" in version

        private val POINT = Regex("^[-*] ")
        private val LINK = Regex("""\[([^]]+)]\([^)]*\)""")
        private val LEAD = Regex("""^[-*] \*\*(.+?)[.,:]?\*\*.*""")

        /** Paragraphs, headings and points as one line each, though the file breaks them; no tables. */
        private fun paragraphs(notes: String): List<String> = buildList {
            var open = false
            notes.lines().map { it.trim() }.forEach { line ->
                val skipped = line.isEmpty() || line.startsWith("|") || line.startsWith("```") || line.startsWith("<!--")
                when {
                    skipped -> open = false
                    open && !line.startsWith("#") && !POINT.containsMatchIn(line) -> add(removeAt(lastIndex) + " " + line)
                    else -> {
                        add(line)
                        open = !line.startsWith("#")
                    }
                }
            }
        }

        private fun bare(line: String) = line.trimStart('#', ' ').replace(POINT, "• ").replace(LINK, "$1").replace("**", "").replace("`", "")

        /** The release notes as plain lines: headings and points without Markdown's signs, no tables. */
        fun plain(notes: String, lines: Int = 12): List<String> = paragraphs(notes).map(::bare).take(lines)

        /** What is new in a few words each: the points of the notes' first section with points, only their bold beginnings where they have one. */
        fun headlines(notes: String, lines: Int = 5): List<String> {
            val all = paragraphs(notes)
            val points = all.dropWhile { !POINT.containsMatchIn(it) }.takeWhile { !it.startsWith("#") }.filter { POINT.containsMatchIn(it) }
            return points.map { point -> LEAD.matchEntire(point)?.let { bare("- " + it.groupValues[1]) } ?: bare(point) }.ifEmpty { all.map(::bare) }.take(lines)
        }
    }
}
