package lol.simeon.husk.event

import lol.simeon.husk.FakePlayer
import lol.simeon.husk.api.event.Event
import lol.simeon.husk.api.event.PlayerJoinEvent
import lol.simeon.husk.api.event.PlayerLoginEvent
import lol.simeon.husk.api.event.PlayerQuitEvent
import lol.simeon.husk.api.event.PluginMessageEvent
import lol.simeon.husk.api.event.subscribe
import lol.simeon.mycelium.Version
import net.kyori.adventure.text.Component
import java.net.InetSocketAddress
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class EventBusImplTest {
    private val bus = EventBusImpl()

    @AfterTest
    fun close() = bus.close()

    private fun login() = PlayerLoginEvent(
        UUID.randomUUID(),
        "Tester",
        Version.MINECRAFT_1_21,
        InetSocketAddress.createUnresolved("127.0.0.1", 1),
    )

    @Test
    fun `handlers get events of their type and subtypes, in subscription order`() {
        val seen = mutableListOf<String>()
        bus.subscribe<PlayerJoinEvent> { seen += "join" }
        bus.subscribe<Event> { seen += "any" }
        bus.subscribe<PlayerQuitEvent> { seen += "quit" }

        bus.publish(PlayerJoinEvent(FakePlayer()))

        assertEquals(listOf("join", "any"), seen)
    }

    @Test
    fun `a throwing handler does not stop the others`() {
        val seen = mutableListOf<String>()
        bus.forOwner("broken").subscribe<PlayerJoinEvent> { error("boom") }
        bus.forOwner("fine").subscribe<PlayerJoinEvent> { seen += "fine" }

        bus.publish(PlayerJoinEvent(FakePlayer()))

        assertEquals(listOf("fine"), seen)
    }

    @Test
    fun `an Error from a handler is logged like an exception and the login still completes`() {
        val seen = mutableListOf<String>()
        bus.forOwner("todo").subscribe<PlayerLoginEvent> {
            seen += "todo"
            TODO("not written yet")
        }
        bus.forOwner("todo").subscribe<PlayerLoginEvent> { seen += "after" }
        bus.forOwner("gate").subscribe<PlayerLoginEvent> { it.deny(Component.text("no")) }

        val result = bus.publishAsync(login()).get(5, TimeUnit.SECONDS)

        assertTrue(result.isDenied)
        assertEquals(listOf("todo", "after"), seen)
        bus.publish(PlayerJoinEvent(FakePlayer())) // the sync path survives it too
    }

    @Test
    fun `unsubscribeAll waits for the root's running handler before returning`() {
        val started = CountDownLatch(1)
        var finished = false
        bus.forOwner("busy").subscribe<PlayerJoinEvent> {
            started.countDown()
            Thread.sleep(200)
            finished = true
        }
        bus.publishAsync(PlayerJoinEvent(FakePlayer()))
        assertTrue(started.await(5, TimeUnit.SECONDS))

        bus.unsubscribeAll("busy")

        assertTrue(finished, "unsubscribeAll returned while the handler still ran")
    }

    @Test
    fun `publishing after unsubscribeAll does not bring the root's thread back`() {
        val made = mutableListOf<String>()
        val counting = EventBusImpl { owner -> made += owner; Executor(Runnable::run) }
        counting.forOwner("gone").subscribe<PlayerJoinEvent> { error("must not run") }

        counting.unsubscribeAll("gone")
        counting.publishAsync(PlayerJoinEvent(FakePlayer())).get(5, TimeUnit.SECONDS)

        assertEquals(listOf("gone"), made)
    }

    @Test
    fun `a disabled root can't subscribe again`() {
        val made = mutableListOf<String>()
        val counting = EventBusImpl { owner -> made += owner; Executor(Runnable::run) }
        val late = counting.forOwner("gone")
        late.subscribe<PlayerJoinEvent> { }

        counting.unsubscribeAll("gone")

        assertFailsWith<IllegalStateException> { late.subscribe<PlayerJoinEvent> { error("must not run") } }
        counting.publishAsync(PlayerJoinEvent(FakePlayer())).get(5, TimeUnit.SECONDS)
        assertEquals(listOf("gone"), made)
    }

    @Test
    fun `unsubscribeAll drops only that owner's handlers`() {
        val seen = mutableListOf<String>()
        bus.forOwner("a").subscribe<PlayerJoinEvent> { seen += "a" }
        bus.forOwner("b").subscribe<PlayerJoinEvent> { seen += "b" }

        bus.unsubscribeAll("a")
        bus.publish(PlayerJoinEvent(FakePlayer()))

        assertEquals(listOf("b"), seen)
    }

    @Test
    fun `publishAsync runs handlers on the event thread and hands back the denied login`() {
        var thread = ""
        bus.subscribe<PlayerLoginEvent> {
            thread = Thread.currentThread().name
            it.deny(Component.text("full"))
        }

        val event = login()
        val result = bus.publishAsync(event).get(5, TimeUnit.SECONDS)

        assertSame(event, result)
        assertTrue(result.isDenied)
        assertEquals(Component.text("full"), result.denyReason)
        assertEquals("husk-events-server", thread)
    }

    @Test
    fun `a blocked root does not delay another root's events`() {
        val release = CountDownLatch(1)
        val fastRan = CountDownLatch(1)
        bus.forOwner("slow").subscribe<PlayerJoinEvent> { release.await() }
        bus.forOwner("fast").subscribe<PlayerJoinEvent> { fastRan.countDown() }

        val all = bus.publishAsync(PlayerJoinEvent(FakePlayer()))

        assertTrue(fastRan.await(5, TimeUnit.SECONDS), "fast root waited for the slow one")
        assertFalse(all.isDone)
        release.countDown()
        all.get(5, TimeUnit.SECONDS)
    }

    @Test
    fun `each root sees its events in publish order`() {
        val seen = CopyOnWriteArrayList<String>()
        bus.forOwner("a").subscribe<Event> { Thread.sleep(5); seen += it.javaClass.simpleName }
        val player = FakePlayer()

        bus.publishAsync(PlayerJoinEvent(player))
        bus.publishAsync(PlayerQuitEvent(player)).get(5, TimeUnit.SECONDS)

        assertEquals(listOf("PlayerJoinEvent", "PlayerQuitEvent"), seen)
    }

    @Test
    fun `with a timeout, a stuck root fails the publish instead of being skipped`() {
        val release = CountDownLatch(1)
        bus.forOwner("stuck").subscribe<PlayerLoginEvent> { release.await() }
        bus.forOwner("fine").subscribe<PlayerLoginEvent> { }

        val result = bus.publishAsync(login(), Duration.ofMillis(100))

        val error = assertFailsWith<ExecutionException> { result.get(5, TimeUnit.SECONDS) }
        assertIs<TimeoutException>(error.cause)
        release.countDown()
    }

    @Test
    fun `a root stuck on an earlier event times the login out too`() {
        val release = CountDownLatch(1)
        bus.forOwner("stuck").subscribe<PlayerJoinEvent> { release.await() }
        bus.forOwner("stuck").subscribe<PlayerLoginEvent> { }

        bus.publishAsync(PlayerJoinEvent(FakePlayer()))
        val result = bus.publishAsync(login(), Duration.ofMillis(100))

        val error = assertFailsWith<ExecutionException> { result.get(5, TimeUnit.SECONDS) }
        assertIs<TimeoutException>(error.cause)
        release.countDown()
    }


    @Test
    fun `droppable events stop queuing for a root that is far behind, others still queue`() {
        val parked = mutableListOf<Runnable>() // a root that never gets to run
        val stalled = EventBusImpl { Executor { parked += it } }
        stalled.forOwner("stalled").subscribe<Event> { }
        val message = PluginMessageEvent(FakePlayer(), "spam:spam", ByteArray(0))

        repeat(1100) { stalled.publishAsync(message, droppable = true) }
        assertEquals(1024, parked.size)
        stalled.publishAsync(PlayerJoinEvent(FakePlayer()))
        assertEquals(1025, parked.size, "a join was dropped")

        parked.take(2).forEach { it.run() } // the root catches up a little: messages queue again
        stalled.publishAsync(message, droppable = true)
        assertEquals(1026, parked.size)
    }

    @Test
    fun `a later handler can allow a denied login`() {
        bus.subscribe<PlayerLoginEvent> { it.deny(Component.text("no")) }
        bus.subscribe<PlayerLoginEvent> { it.allow() }

        assertFalse(bus.publishAsync(login()).get(5, TimeUnit.SECONDS).isDenied)
    }

    @Test
    fun `publishAsync completes at once with no listeners and after close`() {
        assertTrue(bus.publishAsync(login()).isDone)

        bus.subscribe<PlayerLoginEvent> { it.deny(Component.text("x")) }
        bus.close()

        val result = bus.publishAsync(login())
        assertTrue(result.isDone)
        assertFalse(result.get().isDenied)
    }
}
