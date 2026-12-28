package io.github.blackrelaxoo.foyarr.core.player.together

import io.github.blackrelaxoo.foyarr.core.data.jellyfin.JellyfinApiFactory
import io.github.blackrelaxoo.foyarr.core.data.remote.ServerConnection
import io.github.blackrelaxoo.foyarr.core.data.together.GroupMessage
import io.github.blackrelaxoo.foyarr.core.data.together.GroupState
import io.github.blackrelaxoo.foyarr.core.data.together.SdkSyncPlay
import io.github.blackrelaxoo.foyarr.core.data.together.TogetherAccess
import io.github.blackrelaxoo.foyarr.core.network.ClientIdentity
import io.github.blackrelaxoo.foyarr.core.network.FoyarrHttpClient
import io.github.blackrelaxoo.foyarr.core.network.HostBoundCookieJar
import io.github.blackrelaxoo.foyarr.core.network.InMemoryCookieStorage
import io.github.blackrelaxoo.foyarr.core.network.ProxySessionMonitor
import io.github.blackrelaxoo.foyarr.core.network.ServerAddress
import io.github.blackrelaxoo.foyarr.core.network.ServerSession
import io.github.blackrelaxoo.foyarr.core.network.ServerSocket
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeJellyfin
import io.github.blackrelaxoo.foyarr.testing.fakeproxy.FakeSyncPlay
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import mockwebserver3.Dispatcher
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Two TVs, and somebody with one of Jellyfin's own apps, in one group over real requests and WebSockets. */
class WatchTogetherTest {
    private val jellyfin = FakeJellyfin()
    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = jellyfin.handle(request)
        }
    }
    private val syncPlay get() = jellyfin.syncPlay
    private val perihel = jellyfin.item("Perihel").id
    private val nordlicht = jellyfin.item("Nordlicht").id
    private val tvs = mutableListOf<Tv>()

    /** One TV with a player that needs [loadMs] to load; its clock starts anywhere. */
    private inner class Tv(val user: String, startsAt: Long, var loadMs: Long = 50) {
        val thread = Executors.newSingleThreadScheduledExecutor { Thread(it, "tv-$user").apply { isDaemon = true } }
        val scope = CoroutineScope(SupervisorJob() + thread.asCoroutineDispatcher())
        val clock = { System.nanoTime() / 1_000_000 + startsAt }
        val together = WatchTogether(scope, scope, clock)
        val events = CopyOnWriteArrayList<WatchTogether.Event>()
        private val identity = ClientIdentity("Foyarr", "0.5.0-test", "TV of $user", "device-$user")
        private val address = ServerAddress.of(server.url("/"))
        private val token = jellyfin.issueToken(user)
        private val session = ServerSession(address, token)
        private val client = FoyarrHttpClient.create({ session }, HostBoundCookieJar({ session }, InMemoryCookieStorage()), identity, ProxySessionMonitor(), "Foyarr/test")
        val api = SdkSyncPlay(JellyfinApiFactory(client, identity), address, token)
        val back = MutableStateFlow(0)
        private val connection = ServerConnection(ServerSocket(client, identity), back, firstWaitMs = 100)
        @Volatile var player: Player? = null

        init {
            tvs += this
            scope.launch { together.events.collect { events += it } }
            scope.launch { together.opening.collect { opening -> if (opening != null) show(opening.item.itemId, opening.startMs) } }
            together.begin(api)
            scope.launch {
                connection.keep(session, register = { together.connected() }) { message -> GroupMessage.of(message)?.let { together.handle(it) } }
            }
            until("$user is connected") { jellyfin.remote.open(jellyfin.user(user).id) != null }
            Thread.sleep(50)
        }

        /** Opens a title, as the player's screen does. */
        fun show(itemId: String, startMs: Long = 0, queue: List<String> = emptyList(), more: List<String> = emptyList()) {
            player?.let(together::detach)
            player = Player(itemId, startMs, clock, loadMs).also { together.attach(it, itemId, startMs, queue) { more } }
        }

        fun <T> on(block: suspend () -> T): T = runBlocking { withContext(thread.asCoroutineDispatcher()) { block() } }
        val group get() = together.group.value
    }

    private class Player(val itemId: String, startMs: Long, private val clock: () -> Long, private val loadMs: Long) : SteppedPlayer {
        private var from = startMs
        private var since: Long? = null
        private var rate = 1f
        @Volatile private var readyAt = clock() + loadMs
        val seeks = CopyOnWriteArrayList<Long>()
        override val loaded = true
        override val ready get() = clock() >= readyAt
        override val ended = false
        override val aside = false
        override val durationMs = 3_600_000L
        override val playing get() = since != null
        override val positionMs: Long get() = from + (since?.let { ((clock() - maxOf(it, readyAt)).coerceAtLeast(0) * rate).toLong() } ?: 0)
        override fun play() { if (since == null) since = clock() }
        override fun pause() { from = positionMs; since = null }
        override fun seekTo(positionMs: Long) {
            seeks += positionMs
            val was = playing
            since = null
            from = positionMs
            readyAt = clock() + loadMs
            if (was) since = clock()
        }
        override fun setSpeed(speed: Float) {
            val was = playing
            if (was) { pause(); rate = speed; play() } else rate = speed
        }
    }

    @Before
    fun setUp() {
        syncPlay.clock = { Instant.now().plus(Duration.ofHours(1)) }
        server.start()
    }

    @After
    fun tearDown() {
        tvs.forEach { it.scope.cancel(); it.thread.shutdownNow() }
        server.close()
    }

    private fun until(what: String, withinMs: Long = 10_000, check: () -> Boolean) {
        val end = System.currentTimeMillis() + withinMs
        while (!check()) {
            assertTrue("$what; group: ${syncPlay.state} ${syncPlay.members}, requests: ${syncPlay.requests.takeLast(12)}", System.currentTimeMillis() < end)
            Thread.sleep(5)
        }
    }

    /** The TV plays and is where the server says the group is. */
    private fun inStep(tv: Tv) {
        until("${tv.user} plays") { tv.player?.playing == true && syncPlay.state == FakeSyncPlay.State.Playing }
        until("${tv.user} is in step") { abs(tv.on { tv.player!!.positionMs } - syncPlay.positionMs) < 100 }
    }

    @Test
    fun `one makes a group and starts a film, the other joins in the middle, and both see the same`() {
        val sam = Tv("demo", startsAt = 5_000)
        assertEquals(TogetherAccess.CREATE, sam.on { sam.api.access() })
        assertEquals(WatchTogether.Outcome.JOINED, sam.on { sam.together.create("Sam's group") })
        assertEquals(listOf("demo"), sam.group?.members)
        sam.on { sam.show(perihel, startMs = 60_000) }
        inStep(sam)
        assertTrue("from where it was started", syncPlay.positionMs in 60_000..63_000)

        val alex = Tv("alex", startsAt = 9_000_000)
        val found = alex.on { alex.together.groups() }!!.single()
        assertEquals("Sam's group", found.name)
        assertEquals(WatchTogether.Outcome.JOINED, alex.on { alex.together.join(found.id) })
        until("the film opens on the second TV") { alex.player?.itemId == perihel }
        inStep(alex)
        inStep(sam)
        until("both know who is there") { sam.group?.members == listOf("demo", "alex") && alex.group?.members == listOf("demo", "alex") }
        assertEquals(listOf(WatchTogether.Event.MemberJoined("alex")), sam.events.toList())
        assertEquals("started once", 1, syncPlay.count("SetNewQueue"))
        val apart = abs(sam.on { sam.player!!.positionMs } - alex.on { alex.player!!.positionMs })
        assertTrue("$apart ms apart", apart < 200)
    }

    @Test
    fun `whoever pauses, seeks or plays on does it for everybody, a guest with another app too`() {
        val sam = Tv("demo", 0)
        val guest = syncPlay.Guest("Robin")
        sam.on { sam.together.create("Sam's group") }
        guest.join()
        sam.on { sam.show(perihel) }
        inStep(sam)

        sam.on { sam.together.steering.togglePause() }
        until("paused") { syncPlay.state == FakeSyncPlay.State.Paused && sam.player?.playing == false && "Pause" in guest.received }
        until("at the same place") { abs(sam.on { sam.player!!.positionMs } - syncPlay.positionMs) <= InStep.EXACT_MS }
        assertEquals(GroupState.PAUSED, sam.group?.state)

        guest.seek(1_200_000)
        until("follows the guest") { sam.player!!.positionMs == 1_200_000L }
        until("still paused") { syncPlay.state == FakeSyncPlay.State.Paused }
        guest.resume()
        inStep(sam)

        sam.on { sam.together.steering.seekTo(1_800_000) }
        until("the guest was told") { guest.received.count { it == "Seek" } == 2 }
        inStep(sam)
        assertTrue(syncPlay.positionMs in 1_800_000..1_805_000)
        guest.pause()
        until("paused by the guest") { sam.player?.playing == false }
    }

    @Test
    fun `while one loads the others wait, and OK starts without them`() {
        val sam = Tv("demo", 0)
        val guest = syncPlay.Guest("Robin")
        sam.on { sam.together.create("Sam's group") }
        guest.join()
        guest.ready = false
        sam.on { sam.show(perihel) }
        until("waits for the guest") { sam.on { sam.together.waitsForOthers } }
        assertEquals(false, sam.player?.playing)
        guest.sayReady()
        inStep(sam)
        assertEquals(false, sam.on { sam.together.waitsForOthers })

        guest.saysItLoads()
        until("waits again") { sam.on { sam.together.waitsForOthers } && sam.player?.playing == false }
        sam.on { sam.together.steering.togglePause() }
        inStep(sam)
    }

    @Test
    fun `the queue goes on for everybody, once`() {
        jellyfin.addSeries("Nebenan", seasons = 1, episodes = 4)
        val ids = jellyfin.episodes("Nebenan").map { it.id }
        val sam = Tv("demo", 0)
        val alex = Tv("alex", 77_000)
        sam.on { sam.together.create("Sam's group") }
        alex.on { alex.together.join(alex.together.groups()!!.single().id) }
        sam.on { sam.show(ids[0], more = ids.drop(1)) }
        inStep(alex)
        until("what follows is known everywhere") { alex.group?.next?.itemId == ids[1] && sam.group?.items?.size == 4 }
        assertEquals("adding to the queue interrupts nobody", 0, sam.player!!.seeks.size)

        // Both reach the end at the same moment and ask for the next one.
        assertTrue(sam.on { sam.together.next() })
        assertTrue(alex.on { alex.together.next() })
        until("the second episode everywhere") { sam.player?.itemId == ids[1] && alex.player?.itemId == ids[1] }
        inStep(sam)
        inStep(alex)
        assertEquals(ids[1], syncPlay.playing)
        assertTrue(sam.on { sam.together.previous() })
        until("back to the first") { alex.player?.itemId == ids[0] }
    }

    @Test
    fun `a film ended for everybody ends everywhere, and the group stays`() {
        val sam = Tv("demo", 0)
        val alex = Tv("alex", 0)
        sam.on { sam.together.create("Sam's group") }
        alex.on { alex.together.join(alex.together.groups()!!.single().id) }
        sam.on { sam.show(perihel) }
        inStep(alex)
        alex.on { alex.together.stopForAll() }
        until("told") { WatchTogether.Event.Stopped in sam.events && WatchTogether.Event.Stopped in alex.events }
        assertEquals(GroupState.IDLE, sam.group?.state)
        // The same film once more is started, not looked for in what is over.
        sam.on { sam.show(perihel, startMs = 5_000) }
        inStep(alex)
        assertEquals(2, syncPlay.count("SetNewQueue"))
    }

    @Test
    fun `leaving leaves the others watching`() {
        val sam = Tv("demo", 0)
        val alex = Tv("alex", 0)
        sam.on { sam.together.create("Sam's group") }
        alex.on { alex.together.join(alex.together.groups()!!.single().id) }
        sam.on { sam.show(perihel) }
        inStep(alex)
        sam.on { sam.together.leave() }
        assertNull(sam.group)
        until("the other knows") { WatchTogether.Event.MemberLeft("demo") in alex.events && alex.group?.members == listOf("alex") }
        inStep(alex)
        assertTrue("one's own goodbye is no news", sam.events.none { it == WatchTogether.Event.Ended })
        alex.on { alex.together.end() }
        until("no group without members") { syncPlay.groupNames.isEmpty() }
    }

    @Test
    fun `a group made while watching goes on with that film`() {
        val sam = Tv("demo", 0)
        sam.on {
            sam.show(nordlicht, startMs = 300_000)
            sam.player!!.play()
        }
        Thread.sleep(200)
        sam.on { sam.together.create("Sam's group") }
        inStep(sam)
        assertEquals(nordlicht, syncPlay.playing)
        assertTrue("from where it is", syncPlay.positionMs in 300_000..304_000)
        assertTrue("without a jump: ${sam.player!!.seeks}", sam.player!!.seeks.isEmpty())
    }

    @Test
    fun `joining a group that watches nothing brings one's own film, joining one that does takes theirs`() {
        val guest = syncPlay.Guest("Robin")
        guest.create("Robin's group")
        val sam = Tv("demo", 0)
        sam.on {
            sam.show(nordlicht)
            sam.together.join(sam.together.groups()!!.single().id)
        }
        inStep(sam)
        assertEquals(nordlicht, syncPlay.playing)
        assertTrue("PlayQueue" in guest.received)

        val alex = Tv("alex", 0)
        alex.on {
            alex.show(perihel)
            alex.together.join(alex.together.groups()!!.single().id)
        }
        until("the group's film") { alex.player?.itemId == nordlicht }
        inStep(alex)
        assertEquals(nordlicht, syncPlay.playing)
    }

    @Test
    fun `after a break it is back in the group by itself`() {
        val sam = Tv("demo", 0)
        val guest = syncPlay.Guest("Robin")
        sam.on { sam.together.create("Sam's group") }
        guest.join()
        sam.on { sam.show(perihel) }
        inStep(sam)
        jellyfin.remote.open(jellyfin.user("demo").id)!!.breakOff()
        until("the server let it go") { syncPlay.members == listOf("Robin") || syncPlay.count("Join") == 1 }
        until("and it came back") { syncPlay.members == listOf("Robin", "demo") }
        inStep(sam)
        assertEquals("the same player, nothing opened again", 1, syncPlay.count("SetNewQueue"))
        assertTrue(sam.events.none { it == WatchTogether.Event.Ended })
    }

    @Test
    fun `when nobody else held the group, a break ends it and the film plays on here`() {
        val sam = Tv("demo", 0)
        sam.on { sam.together.create("Sam's group") }
        sam.on { sam.show(perihel) }
        inStep(sam)
        // The server needs a moment to know the new connection: the answer must not get lost, or it takes 12 s.
        jellyfin.remote.slowToKnowMs = 500
        jellyfin.remote.open(jellyfin.user("demo").id)!!.breakOff()
        until("it says so", withinMs = 6_000) { WatchTogether.Event.Ended in sam.events }
        assertNull(sam.group)
        assertTrue(sam.player!!.playing)
    }

    @Test
    fun `what one member may not see is not started, and says so`() {
        jellyfin.items += jellyfin.item("Perihel").copy(id = "a1000000000000000000000000000077", name = "Late Hour", officialRating = "FSK-18")
        jellyfin.users.replaceAll { if (it.name == "alex") it.copy(maxAge = 12) else it }
        val sam = Tv("demo", 0)
        val alex = Tv("alex", 0)
        sam.on { sam.together.create("Sam's group") }
        alex.on { alex.together.join(alex.together.groups()!!.single().id) }
        sam.on { sam.show("a1000000000000000000000000000077") }
        until("it says so", withinMs = 15_000) { WatchTogether.Event.NotForEverybody in sam.events }
        assertEquals(false, sam.player?.playing)
        assertNull(alex.player)
    }

    @Test
    fun `without permission there is nothing to join, and joining only is not creating`() {
        val id = jellyfin.user("demo").id
        syncPlay.access[id] = "None"
        val sam = Tv("demo", 0)
        assertEquals(TogetherAccess.NONE, sam.on { sam.api.access() })
        assertNull(sam.on { sam.together.groups() })
        syncPlay.access[id] = "JoinGroups"
        assertEquals(TogetherAccess.JOIN, sam.on { sam.api.access() })
        assertEquals(WatchTogether.Outcome.NO_ANSWER, sam.on { sam.together.create("Sam's group") })
        assertNull(sam.group)
        assertEquals(WatchTogether.Outcome.GONE, sam.on { sam.together.join("0c000000000000000000000000000001") })
    }

    @Test
    fun `nobody waits for a TV that cannot show the title, until the next one`() {
        val sam = Tv("demo", 0)
        val guest = syncPlay.Guest("Robin")
        sam.on { sam.together.create("Sam's group") }
        guest.join()
        guest.play(perihel)
        until("opened") { sam.player?.itemId == perihel }
        sam.on { sam.player!!.let(sam.together::detach); sam.together.standAside() }
        until("the guest watches") { syncPlay.state == FakeSyncPlay.State.Playing }
        guest.play(nordlicht)
        until("with it again") { sam.player?.itemId == nordlicht }
        inStep(sam)
        assertEquals(2, syncPlay.count("SetIgnoreWait"))
    }

    @Test
    fun `a request that fails says so and changes nothing`() {
        val sam = Tv("demo", 0)
        sam.on { sam.together.create("Sam's group") }
        sam.on { sam.show(perihel) }
        inStep(sam)
        syncPlay.failing = setOf("Pause")
        sam.on { sam.together.steering.pause() }
        until("it says so") { WatchTogether.Event.NoAnswer in sam.events }
        inStep(sam)
        assertNotNull(sam.group)
    }
}
