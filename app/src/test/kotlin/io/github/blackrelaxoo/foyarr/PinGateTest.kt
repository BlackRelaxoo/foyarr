package io.github.blackrelaxoo.foyarr

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.library.PendingPosition
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Phase A: removing or signing out a PIN-protected profile asks for its PIN first. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class PinGateTest {
    private val store = object : SecretStore {
        val map = HashMap<String, ByteArray>()
        override fun get(name: String) = map[name]
        override fun put(name: String, value: ByteArray) { map[name] = value }
        override fun remove(name: String) { map.remove(name) }
    }
    private val container = AppContainer(ApplicationProvider.getApplicationContext(), store).apply {
        // Port 1 on localhost: the best-effort sign-outs fail at once instead of waiting.
        servers.save(ServerConfig(ServerAddress.parse("https://localhost:1")!!))
        profiles.save(Profile("a", "s", "Anna"), "token-a")
        profiles.save(Profile("b", "s", "Ben"), "token-b")
        profiles.save(Profile("c", "s", "Kids"), "token-c")
        profiles.setPin("a", "1234")
        profiles.setPin("b", "5678")
    }
    private val app = AppViewModel(container)
    private fun profile(id: String) = container.profiles.profiles.value.first { it.id == id }

    @Test
    fun `removing a locked profile asks for its PIN, an unlocked one goes at once`() {
        app.requestRemove(profile("a"))
        assertEquals(Destination.Pin("a", PinPurpose.REMOVE), app.destination.value)
        assertEquals(3, container.profiles.profiles.value.size)
        app.unlocked(profile("a"), PinPurpose.REMOVE)
        assertEquals(listOf("b", "c"), container.profiles.profiles.value.map { it.id })

        app.requestRemove(profile("c"))
        assertEquals(listOf("b"), container.profiles.profiles.value.map { it.id })
    }

    @Test
    fun `the PIN typed for the options covers removing in the same menu, but not after entering the profile`() {
        app.options(profile("a"))
        assertEquals(Destination.Pin("a", PinPurpose.OPTIONS), app.destination.value)
        app.unlocked(profile("a"), PinPurpose.OPTIONS)
        assertEquals(Destination.ProfileMenu("a"), app.destination.value)
        app.backToProfiles("a")

        // Back on the picker the PIN counts no more.
        app.requestRemove(profile("a"))
        assertEquals(Destination.Pin("a", PinPurpose.REMOVE), app.destination.value)

        app.options(profile("b"))
        app.unlocked(profile("b"), PinPurpose.OPTIONS)
        app.requestRemove(profile("b"))
        assertTrue(container.profiles.profiles.value.none { it.id == "b" })

        // Signing out from inside a profile asks again, even though the PIN opened it.
        app.unlocked(profile("a"), PinPurpose.UNLOCK)
        app.requestRemove(profile("a"))
        assertEquals(Destination.Pin("a", PinPurpose.REMOVE), app.destination.value)
    }

    @Test
    fun `signing out of the server asks every locked profile's PIN in turn`() {
        container.pendingPositions.keep("a", PendingPosition("i", 1, 2, 3))
        app.requestServerSignOut()
        assertEquals(Destination.Pin("a", PinPurpose.SIGN_OUT), app.destination.value)
        app.unlocked(profile("a"), PinPurpose.SIGN_OUT)
        assertEquals(Destination.Pin("b", PinPurpose.SIGN_OUT), app.destination.value)
        assertEquals(3, container.profiles.profiles.value.size)
        app.unlocked(profile("b"), PinPurpose.SIGN_OUT)
        assertEquals(Destination.Setup, app.destination.value)
        assertTrue(container.profiles.profiles.value.isEmpty())
        assertTrue(container.pendingPositions.all("a").isEmpty())
    }

    @Test
    fun `Back from a PIN in the sign-out chain forgets the PINs typed so far`() {
        app.requestServerSignOut()
        app.unlocked(profile("a"), PinPurpose.SIGN_OUT)
        app.backToProfiles("b")
        app.requestServerSignOut()
        assertEquals(Destination.Pin("a", PinPurpose.SIGN_OUT), app.destination.value)
    }

    @Test
    fun `after Forgot PIN the flow continues without the PIN`() {
        container.profiles.setPin("a", null) // what resetPin does once the password is right
        app.pinReset(profile("a"), PinPurpose.REMOVE)
        assertTrue(container.profiles.profiles.value.none { it.id == "a" })
    }
}
