package io.github.blackrelaxoo.foyarr.core.data

import io.github.blackrelaxoo.foyarr.core.data.update.Updates
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeReleases
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeReleases.Release
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A2 against a stand-in for GitHub's releases. */
class UpdatesTest {
    @get:Rule val folder = TemporaryFolder()
    private val github = FakeReleases()

    @After fun close() = github.close()

    private fun updates(version: String) = Updates(OkHttpClient(), version, github.list, github.host)

    @Test
    fun `the newest release after this one, test versions only when wanted`() = runBlocking<Unit> {
        github.releases += listOf(Release("0.4.0"), Release("0.3.0"), Release("0.5.0-alpha.2"), Release("0.5.0-alpha.10"), Release("9.0.0", draft = true))
        assertEquals("0.4.0", updates("0.3.0").newest(preReleases = false)?.version)
        assertEquals("0.5.0-alpha.10", updates("0.3.0").newest(preReleases = true)?.version)
        assertNull(updates("0.4.0").newest(preReleases = false))
        assertEquals("the final release after its test versions", "0.4.0", updates("0.4.0-rc.3").newest(preReleases = false)?.version)
    }

    @Test
    fun `an address elsewhere, a missing file or a strange answer is no update`() = runBlocking<Unit> {
        github.releases += Release("1.0.0", base = "https://example.com/")
        assertNull(updates("0.4.0").newest(false))
        github.releases[0] = Release("1.0.0", files = false)
        github.releases += Release("nightly")
        assertNull(updates("0.4.0").newest(false))
        github.strange = "<html>"
        assertThrows(IOException::class.java) { runBlocking { updates("0.4.0").newest(false) } }
        github.private = true
        assertThrows(IOException::class.java) { runBlocking { updates("0.4.0").newest(false) } }
    }

    @Test
    fun `the download is checked`() = runBlocking<Unit> {
        github.releases += Release("1.0.0")
        val updates = updates("0.4.0")
        val update = updates.newest(false)!!
        var last = 0f
        val target = folder.newFolder("update")
        assertArrayEquals(github.apk, updates.download(update, target) { last = it }.readBytes())
        assertEquals(1f, last)
        github.checksum = "0".repeat(64)
        assertThrows(IOException::class.java) { runBlocking { updates.download(update, target) {} } }
        assertTrue("nothing broken stays", target.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `versions sort like the build's version codes, notes read without Markdown`() {
        val sorted = listOf("0.3.0-alpha.3", "0.4.0-alpha.1", "0.4.0-beta.1", "0.4.0-rc.1", "0.4.0", "0.4.1", "1.0.0")
        assertEquals(sorted, sorted.shuffled().sortedBy { Updates.versionCode(it) })
        assertNull(Updates.versionCode("latest"))
        val lines = Updates.plain("# Foyarr 1\n\n- **New** rail, see [docs](x.md)\n| a | b |\n`code`")
        assertEquals(listOf("Foyarr 1", "• New rail, see docs", "code"), lines)
        assertFalse(lines.any { "|" in it })
    }

    @Test
    fun `what is new in a few words - the first points, not the text around them`() {
        val notes = """
            Every season can be reached. **This has not run
            on a TV yet.**

            ## What's new

            - **Top 10 from real trends.** With Jellyseerr set up the row shows what the world
              watches.
            - A guide that
              is longer than one line
            - **Colours**

            ## Fixed

            - Something small
        """.trimIndent()
        assertEquals(listOf("• Top 10 from real trends", "• A guide that is longer than one line", "• Colours"), Updates.headlines(notes))
        assertEquals("without points, the text", listOf("Small fixes over two lines."), Updates.headlines("Small fixes\nover two lines."))
        assertEquals(emptyList<String>(), Updates.headlines(""))
        assertEquals("Every season can be reached. This has not run on a TV yet.", Updates.plain(notes).first())
    }

    @Test
    fun `every release's own notes give the notice something to say`() {
        val notes = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.map { java.io.File(it, "docs/releases") }.first { it.isDirectory }.listFiles()!!
        assertTrue(notes.isNotEmpty())
        notes.forEach { file ->
            val lines = Updates.headlines(file.readText())
            assertTrue("${file.name}: $lines", lines.size in 1..5 && lines.none { "**" in it || it.isBlank() })
        }
    }
}
