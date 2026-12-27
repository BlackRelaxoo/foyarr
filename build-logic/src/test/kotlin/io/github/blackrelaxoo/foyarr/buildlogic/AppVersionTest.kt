package io.github.blackrelaxoo.foyarr.buildlogic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {

    private fun code(version: String) = AppVersion.parse(version).versionCode

    @Test
    fun `computes version codes from the formula`() {
        assertEquals(10_001, code("0.1.0-alpha.1"))
        assertEquals(10_029, code("0.1.0-alpha.29"))
        assertEquals(10_031, code("0.1.0-beta.1"))
        assertEquals(10_059, code("0.1.0-beta.29"))
        assertEquals(10_061, code("0.1.0-rc.1"))
        assertEquals(10_089, code("0.1.0-rc.29"))
        assertEquals(10_099, code("0.1.0"))
        assertEquals(10_101, code("0.1.1-alpha.1"))
        assertEquals(20_099, code("0.2.0"))
        assertEquals(1_000_099, code("1.0.0"))
        assertEquals(12_345_699, code("12.34.56"))
        assertEquals(1_999_999_999, code("1999.99.99"))
    }

    @Test
    fun `pre-releases sort before their final release and after the previous one`() {
        val ordered = listOf(
            "0.1.0-alpha.1",
            "0.1.0-alpha.2",
            "0.1.0-alpha.29",
            "0.1.0-beta.1",
            "0.1.0-beta.29",
            "0.1.0-rc.1",
            "0.1.0-rc.29",
            "0.1.0",
            "0.1.1-alpha.1",
            "0.1.1",
            "0.1.99",
            "0.2.0-alpha.1",
            "0.99.99",
            "1.0.0-alpha.1",
            "1.0.0",
        ).map(AppVersion::parse)

        ordered.zipWithNext().forEach { (lower, higher) ->
            assertTrue("$lower must have a lower code than $higher", lower.versionCode < higher.versionCode)
        }
    }

    @Test
    fun `alpha 2 is lower than final is lower than next patch alpha`() {
        assertTrue(code("0.1.0-alpha.2") < code("0.1.0"))
        assertTrue(code("0.1.0") < code("0.1.1-alpha.1"))
    }

    @Test
    fun `name round-trips`() {
        listOf("0.1.0-alpha.1", "0.1.0-beta.3", "0.1.0-rc.12", "0.1.0", "1.2.3").forEach {
            assertEquals(it, AppVersion.parse(it).name)
        }
    }

    @Test
    fun `marks pre-releases`() {
        assertTrue(AppVersion.parse("0.1.0-alpha.1").isPreRelease)
        assertTrue(AppVersion.parse("0.1.0-rc.1").isPreRelease)
        assertFalse(AppVersion.parse("0.1.0").isPreRelease)
    }

    @Test
    fun `rejects invalid versions`() {
        listOf(
            "",
            "v0.1.0",
            "0.1",
            "0.1.0.0",
            "0.100.0",
            "0.1.100",
            "01.1.0",
            "0.1.0-alpha",
            "0.1.0-alpha.0",
            "0.1.0-alpha.30",
            "0.1.0-beta.30",
            "0.1.0-rc.30",
            "0.1.0-gamma.1",
            "0.1.0-ALPHA.1",
            "0.1.0+build",
            "2000.0.0",
        ).forEach { invalid ->
            assertThrows("'$invalid' must be rejected", IllegalArgumentException::class.java) {
                AppVersion.parse(invalid)
            }
        }
    }

    @Test
    fun `reads version properties`() {
        val version = AppVersion.fromProperties("# comment\nversion=0.1.0-alpha.1\n")
        assertEquals("0.1.0-alpha.1", version.name)
        assertThrows(IllegalArgumentException::class.java) { AppVersion.fromProperties("other=1\n") }
    }
}
