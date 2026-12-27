package io.github.blackrelaxoo.foyarr.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerAddressTest {
    private fun normalised(input: String) = ServerAddress.parse(input)?.toString()

    @Test
    fun `adds https when no scheme is given`() {
        assertEquals("https://example.com/", normalised("example.com"))
        assertEquals("https://jellyfin.example.com/", normalised("  jellyfin.example.com/  "))
    }

    @Test
    fun `keeps scheme, port and path without trailing slash`() {
        assertEquals("http://192.0.2.10:8096/", normalised("http://192.0.2.10:8096"))
        assertEquals("https://example.com/jellyfin", normalised("https://example.com/jellyfin/"))
        assertEquals("https://example.com/a/b", normalised("https://example.com/a//b/"))
    }

    @Test
    fun `drops query, fragment and credentials`() {
        assertEquals("https://example.com/jf", normalised("https://user:secret@example.com/jf/?x=1#web"))
    }

    @Test
    fun `resolves server paths`() {
        val address = ServerAddress.parse("https://example.com/jf")!!
        assertEquals("https://example.com/jf/System/Info/Public", address.resolve("System/Info/Public").toString())
        assertEquals("https://example.com/jf/System/Info/Public", address.resolve("/System/Info/Public").toString())
    }

    @Test
    fun `rejects invalid input`() {
        assertNull(normalised(""))
        assertNull(normalised("   "))
        assertNull(normalised("exa mple.com"))
        assertNull(normalised("ftp://example.com"))
        assertNull(normalised("https://"))
    }
}
