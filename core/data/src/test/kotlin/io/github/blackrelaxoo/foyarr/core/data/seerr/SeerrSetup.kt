package io.github.blackrelaxoo.foyarr.core.data.seerr

import io.github.blackrelaxoo.foyarr.core.auth.storage.SecretStore
import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.library.LibraryRepository
import io.github.blackrelaxoo.foyarr.core.data.library.SdkLibraryRepository
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.JellyfinAuthorization
import io.github.blackrelaxoo.foyarr.core.network.MutableServerSession
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeCompanion
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeProxy
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSeerr
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.TestTls
import java.net.InetAddress
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap
import mockwebserver3.Dispatcher
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl

/**
 * A Jellyfin behind its proxy, and a Seerr on a host of its own (`127.0.0.1` in the open, or behind
 * a second proxy), reached through the app's one client as in the app.
 */
internal class SeerrSetup : AutoCloseable {
    val jellyfinHost = FakeProxy()
    val jellyfin: FakeJellyfin get() = jellyfinHost.jellyfin
    val seerr = FakeSeerr()
    val companion = FakeCompanion(jellyfin)
    private val open = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = seerr.handle(request)
        }
        start(InetAddress.getByName("127.0.0.1"), 0)
    }
    val address = ServerAddress.of(jellyfinHost.appUrl)
    val identity = ClientIdentity("Foyarr", "test", "TV", "dev1")
    val sam = jellyfin.user("alex").id
    val token = jellyfin.issueToken("alex")
    val session = MutableServerSession(ServerSession(address, token))
    val monitor = ProxySessionMonitor()
    val cookies = HostBoundCookieJar(session, InMemoryCookieStorage())
    val client = FoyarrHttpClient.create(session, cookies, identity, monitor, "Foyarr/test")
        .newBuilder().sslSocketFactory(TestTls.client.sslSocketFactory(), TestTls.client.trustManager).proxy(Proxy.NO_PROXY).build()
    val library: LibraryRepository = SdkLibraryRepository(JellyfinApiFactory(client, identity), address, sam, token)
    val config = SeerrConfig(ServerAddress.parse("http://127.0.0.1:${open.port}")!!, seerr.apiKey)

    init {
        seerr.users[sam] = SAM
        companion.people[sam] = FakeCompanion.Person()
        session.setSaved(listOf(ServerSession(config.address)))
    }

    fun direct(config: SeerrConfig = this.config, user: String? = sam, region: String? = "DE", library: LibraryRepository? = this.library, signIn: suspend (HttpUrl) -> Boolean = { false }, clock: () -> Long = System::currentTimeMillis) =
        DirectSeerr(client, config, user, "de", region, library, signIn, clock)

    fun plugin(token: String? = this.token, can: Set<SeerrAbility> = SeerrAbility.entries.toSet(), onTrouble: () -> Unit = {}) =
        CompanionSeerr(client, address, JellyfinAuthorization.headerValue(identity, token), can, "de-DE", "DE", onTrouble)

    suspend fun find(token: String? = this.token) = CompanionSeerr.find(client, address, JellyfinAuthorization.headerValue(identity, token))

    fun film(name: String, tmdb: Int) = add(name, "Movie", FakeJellyfin.FILMS_LIBRARY, tmdb)

    fun series(name: String, tmdb: Int, seasons: Int, episodes: Int): String {
        jellyfin.addSeries(name, seasons = seasons, episodes = episodes)
        jellyfin.items.replaceAll { if (it.name == name && it.type == "Series") it.copy(tmdb = tmdb) else it }
        return jellyfin.items.first { it.name == name && it.type == "Series" }.id
    }

    private fun add(name: String, type: String, library: String, tmdb: Int): String {
        val id = "b" + (jellyfin.items.size + 1).toString().padStart(31, '0')
        jellyfin.items += FakeJellyfin.Item(id = id, name = name, type = type, libraryId = library, tmdb = tmdb, year = 2024, communityRating = 7f)
        return id
    }

    override fun close() {
        jellyfinHost.close()
        open.close()
    }

    companion object {
        const val SAM = 7
        const val DAY = 24 * 60 * 60 * 1000L
    }
}

internal class MapStore : SecretStore {
    val map = ConcurrentHashMap<String, ByteArray>()
    override fun get(name: String) = map[name]
    override fun put(name: String, value: ByteArray) { map[name] = value }
    override fun remove(name: String) { map.remove(name) }
}

internal val <T> SeerrAnswer<T>.value: T get() = (this as? SeerrAnswer.Yes)?.value ?: throw AssertionError("No answer: $this")
internal val SeerrAnswer<*>.problem: SeerrProblem? get() = (this as? SeerrAnswer.No)?.problem
