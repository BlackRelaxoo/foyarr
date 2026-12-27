package io.github.blackrelaxoo.foyarr

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.ServerConfig
import io.github.blackrelaxoo.foyarr.core.data.profiles.Profile
import io.github.blackrelaxoo.foyarr.core.data.settings.ProfileOrder
import io.github.blackrelaxoo.foyarr.core.data.settings.StartScreen
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.profiles.pickerEntries
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Milestone 3, phase B: several servers on one TV, the picker's order and what the app opens with. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class SeveralServersAppTest {
    private val store = object : SecretStore {
        val map = HashMap<String, ByteArray>()
        override fun get(name: String) = map[name]
        override fun put(name: String, value: ByteArray) { map[name] = value }
        override fun remove(name: String) { map.remove(name) }
    }

    // Port 1 on localhost and 127.0.0.1: the best-effort sign-outs fail at once instead of waiting.
    private val homeAddress = ServerAddress.parse("https://localhost:1")!!
    private val friendAddress = ServerAddress.parse("https://127.0.0.1:1")!!

    private fun container(block: AppContainer.() -> Unit = {}) =
        AppContainer(ApplicationProvider.getApplicationContext(), store).apply(block)

    private fun AppContainer.twoServers() {
        servers.save(ServerConfig(homeAddress, id = "home", name = "Home"))
        servers.save(ServerConfig(friendAddress, id = "friend", name = "Friend"))
        profiles.save(Profile("a", "home", "Anna"), "token-a")
        profiles.save(Profile("b", "friend", "Ben"), "token-b")
        profiles.save(Profile("c", "home", "Carl"), "token-c")
    }

    private fun AppContainer.profile(id: String) = profiles.profiles.value.first { it.id == id }

    // --- What the app opens with ---------------------------------------------------------------

    @Test
    fun `one profile without a PIN - the picker is skipped`() {
        val c = container {
            servers.save(ServerConfig(homeAddress, id = "home"))
            profiles.save(Profile("a", "home", "Anna"), "token-a")
        }
        assertEquals(Destination.Home("a"), AppViewModel(c).destination.value)
        assertEquals("token-a", c.session.current()?.accessToken)
    }

    @Test
    fun `one profile with a PIN, or two profiles - the picker shows`() {
        val c = container {
            servers.save(ServerConfig(homeAddress, id = "home"))
            profiles.save(Profile("a", "home", "Anna"), "token-a")
            profiles.setPin("a", "1234")
        }
        assertTrue(AppViewModel(c).destination.value is Destination.Profiles)
        c.profiles.setPin("a", null)
        c.profiles.save(Profile("b", "home", "Ben"), "token-b")
        assertTrue(AppViewModel(c).destination.value is Destination.Profiles)
    }

    @Test
    fun `skipping can be switched off`() {
        val c = container {
            servers.save(ServerConfig(homeAddress, id = "home"))
            profiles.save(Profile("a", "home", "Anna"), "token-a")
            settings.updateDevice { it.copy(startScreen = StartScreen.ALWAYS_ASK) }
        }
        assertEquals(Destination.Profiles(null), AppViewModel(c).destination.value)
        assertNull(c.session.current()?.accessToken)
    }

    @Test
    fun `start with the last profile - its PIN first if it has one`() {
        val c = container {
            twoServers()
            settings.updateDevice { it.copy(startScreen = StartScreen.LAST_PROFILE) }
            profiles.markUsed("b")
        }
        assertEquals(Destination.Home("b"), AppViewModel(c).destination.value)
        assertEquals(friendAddress, c.session.current()?.address)
        assertEquals("token-b", c.session.current()?.accessToken)

        c.profiles.setPin("b", "1234")
        assertEquals(Destination.Pin("b", PinPurpose.UNLOCK), AppViewModel(c).destination.value)
    }

    @Test
    fun `no server - the setup`() {
        assertEquals(Destination.Setup, AppViewModel(container()).destination.value)
    }

    // --- Several servers --------------------------------------------------------------------------

    @Test
    fun `choosing a profile uses its own server and token, back on the picker the token is gone`() {
        val c = container { twoServers() }
        val app = AppViewModel(c)
        app.enter(c.profile("b"))
        assertEquals("friend", c.servers.server.value?.id)
        assertEquals(friendAddress, c.session.current()?.address)
        assertEquals("token-b", c.session.current()?.accessToken)

        app.backToProfiles("b")
        assertEquals(friendAddress, c.session.current()?.address)
        assertNull(c.session.current()?.accessToken)

        app.enter(c.profile("a"))
        assertEquals(homeAddress, c.session.current()?.address)
        assertEquals("token-a", c.session.current()?.accessToken)
        // The other saved server keeps its proxy session, without any token.
        assertEquals(friendAddress, c.session.forHost("127.0.0.1")?.address)
        assertNull(c.session.forHost("127.0.0.1")?.accessToken)
    }

    @Test
    fun `a new profile with several servers asks which server first`() {
        val c = container { twoServers() }
        val app = AppViewModel(c)
        app.addProfile()
        assertEquals(Destination.ChooseServer, app.destination.value)
        val home = c.servers.servers.value.first { it.id == "home" }
        app.addProfileOn(home.key)
        assertEquals(Destination.AddProfile, app.destination.value)
        assertEquals(home.key, c.servers.server.value?.key)
        assertEquals(homeAddress, c.session.current()?.address)
    }

    @Test
    fun `a new profile with one server goes straight to the sign-in`() {
        val c = container {
            servers.save(ServerConfig(homeAddress, id = "home"))
            profiles.save(Profile("a", "home", "Anna"), "token-a")
            profiles.save(Profile("b", "home", "Ben"), "token-b")
        }
        val app = AppViewModel(c)
        app.addProfile()
        assertEquals(Destination.AddProfile, app.destination.value)
    }

    @Test
    fun `removing a server signs out only its profiles, the other server stays`() {
        val c = container { twoServers() }
        val app = AppViewModel(c)
        val friend = c.servers.servers.value.first { it.id == "friend" }
        app.removeServer(friend.key)
        assertTrue(app.destination.value is Destination.Profiles)
        assertEquals(listOf("a", "c"), c.profiles.profiles.value.map { it.id })
        waitFor { c.servers.servers.value.size == 1 }
        assertEquals("home", c.servers.server.value?.id)

        // The last server: the setup again.
        app.removeServer(c.servers.server.value!!.key)
        assertEquals(Destination.Setup, app.destination.value)
        waitFor { c.servers.servers.value.isEmpty() }
        assertTrue(c.profiles.profiles.value.isEmpty())
    }

    @Test
    fun `removing a server with a locked profile asks its PIN, profiles of other servers do not ask`() {
        val c = container {
            twoServers()
            profiles.setPin("a", "1234")
        }
        val app = AppViewModel(c)
        val friend = c.servers.servers.value.first { it.id == "friend" }
        app.removeServer(friend.key)
        assertEquals(listOf("a", "c"), c.profiles.profiles.value.map { it.id })
        val home = c.servers.servers.value.first { it.id == "home" }
        app.removeServer(home.key)
        assertEquals(Destination.Pin("a", PinPurpose.SIGN_OUT), app.destination.value)
    }

    @Test
    fun `removing a server also clears the proxy cookies, the sign-in page, images and its settings`() {
        var webCleared = 0
        val c = container {
            twoServers()
            clearWebLogins = { webCleared++ }
            settings.updateProfile("b") { it.copy(hideSpoilers = true) }
        }
        val app = AppViewModel(c)
        val friend = c.servers.servers.value.first { it.id == "friend" }
        c.servers.update(friend.key) { it.copy(wakeMac = "00:11:22:33:44:55") }
        // A proxy cookie of the friend's server, stored while it was in use.
        c.session.set(c.serverSession(friend))
        val url = "https://127.0.0.1:1/".toHttpUrl()
        c.cookieJar.saveFromResponse(url, listOf(okhttp3.Cookie.parse(url, "CF_Authorization=abc; Path=/")!!))
        assertEquals(1, c.cookieJar.loadForRequest(url).size)
        c.imageLoader.memoryCache?.set(coil3.memory.MemoryCache.Key("poster"), coil3.memory.MemoryCache.Value(coil3.ColorImage(0)))

        app.removeServer(friend.key)
        waitFor { webCleared == 1 }
        assertTrue(c.servers.servers.value.none { it.id == "friend" })
        assertNull(c.profiles.token("b"))
        assertEquals(false, c.settings.profile("b").value.hideSpoilers)
        assertEquals(0, c.imageLoader.memoryCache?.size ?: 0L)
        // The cookie is gone even when the same address is added again.
        c.servers.save(ServerConfig(friendAddress, id = "friend", name = "Friend"))
        val again = c.servers.servers.value.first { it.id == "friend" }
        assertNull(again.wakeMac)
        c.session.set(c.serverSession(again))
        assertTrue(c.cookieJar.loadForRequest(url).isEmpty())
    }

    @Test
    fun `reset app asks every PIN, signs out, then deletes everything`() {
        var wiped = 0
        var webCleared = 0
        val c = container {
            twoServers()
            profiles.setPin("b", "1234")
            clearWebLogins = { webCleared++ }
            wipeAppData = { wiped++ }
        }
        val app = AppViewModel(c)
        app.requestReset()
        assertEquals(Destination.Pin("b", PinPurpose.RESET), app.destination.value)
        assertEquals(0, wiped)
        app.unlocked(c.profile("b"), PinPurpose.RESET)
        assertTrue(app.resetting.value)
        waitFor { wiped == 1 }
        assertEquals(1, webCleared)
    }

    @Test
    fun `rename and move servers`() {
        val c = container { twoServers() }
        val app = AppViewModel(c)
        val friend = c.servers.servers.value.first { it.id == "friend" }
        app.renameServer(friend.key, "  Grandma  ")
        assertEquals("Grandma", c.servers.servers.value.first { it.id == "friend" }.displayName)
        assertEquals(Destination.Servers, app.destination.value)
        app.renameServer(friend.key, "")
        assertEquals("Friend", c.servers.servers.value.first { it.id == "friend" }.displayName)
        app.moveServer(friend.key, -1)
        assertEquals(listOf("friend", "home"), c.servers.servers.value.map { it.id })
    }

    // --- The picker's order -----------------------------------------------------------------------

    @Test
    fun `the picker groups by server only with several servers, in each as chosen`() {
        val c = container { twoServers() }
        c.profiles.markUsed("c")
        fun entries(order: ProfileOrder) = pickerEntries(c.profiles.profiles.value, c.servers.servers.value, order, c::serverOf)
            .map { it.profile.name to it.group }

        assertEquals(listOf("Anna" to "Home", "Carl" to null, "Ben" to "Friend"), entries(ProfileOrder.ADDED))
        assertEquals(listOf("Carl" to "Home", "Anna" to null, "Ben" to "Friend"), entries(ProfileOrder.LAST_USED))

        val friend = c.servers.servers.value.first { it.id == "friend" }
        c.servers.move(friend.key, -1)
        assertEquals(listOf("Ben" to "Friend", "Anna" to "Home", "Carl" to null), entries(ProfileOrder.NAME))

        // One server: no names over the tiles.
        c.servers.remove(friend.key)
        assertEquals(listOf("Anna" to null, "Ben" to null, "Carl" to null), entries(ProfileOrder.NAME).sortedBy { it.first })
    }

    // --- Server status ------------------------------------------------------------------------------

    @Test
    fun `last online survives a restart, and when the server answers again the screens are told`() {
        val c = container {
            servers.save(ServerConfig(homeAddress, id = "home"))
            profiles.save(Profile("a", "home", "Anna"), "token-a")
        }
        AppViewModel(c)
        c.reachability.success("localhost")
        val online = c.reachability.lastOnlineAt("localhost")
        c.saveLastOnline()
        assertEquals(online, c.servers.server.value?.lastOnlineAt)
        // As if that answer was a minute ago (within 10 s one failure does not count yet).
        val old = online - 60_000
        c.servers.update(c.servers.server.value!!.key) { it.copy(lastOnlineAt = old) }

        // The next start: the server does not answer, the stored time is shown.
        val next = container {}
        AppViewModel(next)
        next.reachability.failure("localhost")
        assertEquals(false, next.reachability.status.value.reachable)
        assertEquals(old, next.reachability.status.value.lastOnlineAt)

        val before = next.serverBack.value
        next.reachability.success("localhost")
        waitFor { next.serverBack.value == before + 1 }
    }

    private fun waitFor(condition: () -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (!condition()) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            check(System.currentTimeMillis() < until) { "timed out" }
            Thread.sleep(20)
        }
    }
}
