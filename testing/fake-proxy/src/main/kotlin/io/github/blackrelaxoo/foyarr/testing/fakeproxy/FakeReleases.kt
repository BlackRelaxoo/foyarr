package io.github.blackrelaxoo.foyarr.testing.fakeproxy

import java.net.InetAddress
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl
import okio.Buffer

/**
 * GitHub's releases of the app: the list from the API, and files that are answered with a redirect
 * to another host first, as github.com does.
 */
class FakeReleases : AutoCloseable {
    /** [base]: where the files are said to be; null: here. [files]: whether the release has any. */
    data class Release(val version: String, val notes: String = "Notes $version", val pre: Boolean = "-" in version, val draft: Boolean = false, val base: String? = null, val files: Boolean = true)

    val releases = CopyOnWriteArrayList<Release>()

    /** What every release's APK contains. */
    val apk = ByteArray(200_000) { (it % 251).toByte() }

    /** The checksum published with it; change it for a download that broke on the way. */
    @Volatile var checksum = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }

    /** Nobody but the owner sees the releases: GitHub says 404. */
    @Volatile var private = false

    /** Answers this instead of the list. */
    @Volatile var strange: String? = null
    val received = CopyOnWriteArrayList<RecordedRequest>()

    private val web = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = handle(request)
        }
        start(InetAddress.getByName("0.0.0.0"), 0)
    }

    /** The list's address, and the host the files have to come from. */
    val list: HttpUrl = address(HOST, "/repos/example/foyarr/releases")
    val host: String = HOST

    private fun address(host: String, path: String): HttpUrl = HttpUrl.Builder().scheme("http").host(host).port(web.port).encodedPath(path).build()

    private fun handle(request: RecordedRequest): MockResponse {
        received += request
        val path = request.url.encodedPath
        return when {
            private -> MockResponse(code = 404, body = """{"message":"Not Found"}""")
            path == list.encodedPath -> MockResponse(body = strange ?: json())
            path.startsWith("/download/") -> MockResponse.Builder().code(302).addHeader("Location", address(STORAGE, path.replace("/download/", "/storage/"))).build()
            path.endsWith(".sha256") -> MockResponse(body = "$checksum  ${path.substringAfterLast('/').removeSuffix(".sha256")}\n")
            path.endsWith(".apk") -> MockResponse.Builder().body(Buffer().write(apk)).build()
            else -> MockResponse(code = 404)
        }
    }

    private fun json(): String = buildJsonArray {
        releases.forEach { release ->
            addJsonObject {
                put("tag_name", "v${release.version}")
                put("prerelease", release.pre)
                put("draft", release.draft)
                put("body", release.notes)
                putJsonArray("assets") {
                    if (release.files) {
                        listOf("foyarr-${release.version}.apk", "foyarr-${release.version}.apk.sha256").forEach { name ->
                            addJsonObject {
                                put("name", name)
                                put("browser_download_url", (release.base ?: address(HOST, "/download/").toString()) + name)
                                put("size", if (name.endsWith(".apk")) apk.size else 80)
                            }
                        }
                    }
                }
            }
        }
    }.toString()

    override fun close() = web.close()

    private companion object {
        /** Two names of this machine, and neither is the fake Jellyfin's: the app watches its server's redirects. */
        const val HOST = "127.0.0.2"
        const val STORAGE = "127.0.0.3"
    }
}
