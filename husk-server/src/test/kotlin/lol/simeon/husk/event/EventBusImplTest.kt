package lol.simeon.husk.event

import lol.simeon.husk.FakePlayer
import lol.simeon.husk.api.event.Event
import lol.simeon.husk.api.event.PlayerJoinEvent
import lol.simeon.husk.api.event.PlayerLoginEvent
import lol.simeon.husk.api.event.PlayerQuitEvent
import lol.simeon.husk.api.event.subscribe
import lol.simeon.mycelium.Version
import net.kyori.adventure.text.Component
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        assertEquals("husk-events", thread)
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
