package io.github.blackrelaxoo.foyarr.core.data.profiles

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun `pbkdf2 matches the published HMAC-SHA256 test vectors`() {
        // RFC 7914 section 11 (PBKDF2-HMAC-SHA256 vectors).
        assertArrayEquals(
            hex("55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783"),
            PinHasher.pbkdf2("passwd".toByteArray(), "salt".toByteArray(), 1, 64),
        )
        assertArrayEquals(
            hex("4ddcd8f60b98be21830cee5ef22701f9641a4418d04c0414aeff08876b34ab56a1d425a1225833549adb841b51c9b3176a272bdebba1d078478f62b397f33c8d"),
            PinHasher.pbkdf2("Password".toByteArray(), "NaCl".toByteArray(), 80_000, 64),
        )
    }

    @Test
    fun `a pin is stored salted and only as a hash`() {
        val a = PinHasher.hash("1234")
        val b = PinHasher.hash("1234")
        assertNotEquals(a.salt, b.salt)
        assertNotEquals(a.hash, b.hash)
        assertFalse(a.toString().contains("1234"))
        assertTrue(PinHasher.matches("1234", a))
        assertFalse(PinHasher.matches("1235", a))
        assertFalse(PinHasher.matches("12345", a))
        assertEquals(PinHasher.ITERATIONS, a.iterations)
    }

    @Test
    fun `five wrong tries lock for 30 seconds, then longer`() {
        var lock = PinLock()
        repeat(4) { lock = lock.afterFailure(Moment(0)) }
        assertEquals(0, lock.remainingMs(Moment(0)))
        assertEquals(1, lock.triesBeforeLock())
        lock = lock.afterFailure(Moment(0))
        assertEquals(30_000, lock.remainingMs(Moment(0)))
        lock = lock.afterFailure(Moment(30_000))
        assertEquals(60_000, lock.remainingMs(Moment(30_000)))
        lock = lock.afterFailure(Moment(90_000))
        assertEquals(120_000, lock.remainingMs(Moment(90_000)))
        repeat(20) { lock = lock.afterFailure(Moment(0)) }
        assertEquals(PinLock.MAX_LOCK_MS, lock.remainingMs(Moment(0)))
    }

    @Test
    fun `a clock set backwards cannot lock longer than the maximum`() {
        val lock = PinLock(failures = 5, lockedUntil = 10_000_000)
        assertEquals(PinLock.MAX_LOCK_MS, lock.remainingMs(Moment(-50_000_000)))
    }

    @Test
    fun `changing the TV's clock neither ends the wait nor makes it longer`() {
        var lock = PinLock()
        repeat(5) { lock = lock.afterFailure(Moment(clock = 1_000_000, sinceBoot = 5_000, boot = 7)) }
        val aDay = 86_400_000L
        listOf(1_000_000, 1_000_000 + aDay, 1_000_000 - aDay).forEach { clock ->
            assertEquals(30_000, lock.remainingMs(Moment(clock, sinceBoot = 5_000, boot = 7)))
            assertEquals(1_000, lock.remainingMs(Moment(clock, sinceBoot = 34_000, boot = 7)))
            assertEquals(0, lock.remainingMs(Moment(clock, sinceBoot = 35_000, boot = 7)))
        }
    }

    @Test
    fun `after the TV was started again its clock counts`() {
        var lock = PinLock()
        repeat(5) { lock = lock.afterFailure(Moment(clock = 1_000_000, sinceBoot = 900_000, boot = 7)) }
        assertEquals(20_000, lock.remainingMs(Moment(clock = 1_010_000, sinceBoot = 4_000, boot = 8)))
        assertEquals(0, lock.remainingMs(Moment(clock = 1_030_000, sinceBoot = 24_000, boot = 8)))
        // Android does not count its starts: as before.
        assertEquals(20_000, lock.remainingMs(Moment(clock = 1_010_000, sinceBoot = 4_000, boot = null)))
    }
}
