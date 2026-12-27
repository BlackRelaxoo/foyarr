package io.github.blackrelaxoo.foyarr.core.data.settings

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {
    private val stored = mutableMapOf<String, ByteArray>()
    private val store = object : SecretStore {
        override fun get(name: String) = stored[name]
        override fun put(name: String, value: ByteArray) { stored[name] = value }
        override fun remove(name: String) { stored.remove(name) }
    }

    @Test
    fun `a colour that is no longer offered becomes champagne, and every other setting stays`() {
        listOf("WHITE", "GOLD").forEach { old ->
            stored["settings-device"] = """{"accent":"$old","reduceMotion":true,"startScreen":"ALWAYS_ASK"}""".encodeToByteArray()
            val device = SettingsRepository(store).device.value
            assertEquals(Accent.CHAMPAGNE, device.accent)
            assertTrue(device.reduceMotion)
            assertEquals(StartScreen.ALWAYS_ASK, device.startScreen)
        }
    }

    @Test
    fun `a chosen colour is kept`() {
        SettingsRepository(store).updateDevice { it.copy(accent = Accent.BLUE) }
        assertEquals(Accent.BLUE, SettingsRepository(store).device.value.accent)
    }
}
