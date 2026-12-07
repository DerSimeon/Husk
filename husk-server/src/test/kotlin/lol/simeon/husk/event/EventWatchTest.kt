package lol.simeon.husk.event

import lol.simeon.husk.FakePlayer
import lol.simeon.husk.api.event.PlayerJoinEvent
import lol.simeon.husk.api.event.subscribe
import lol.simeon.husk.config.EventWatchConfig
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EventWatchTest {
    private val warnings = CopyOnWriteArrayList<String>()
    private val capture = object : Handler() {
        override fun publish(record: LogRecord) {
            if (record.level == Level.WARNING) warnings += record.message
        }
        override fun flush() = Unit
        override fun close() = Unit
    }.also { Logger.getLogger("Husk").addHandler(it) }
    private val buses = mutableListOf<EventBusImpl>()

    private fun bus(watch: EventWatchConfig) = EventBusImpl(watch).also { buses += it }

    @AfterTest
    fun cleanup() {
        buses.forEach { it.close() }
        Logger.getLogger("Husk").removeHandler(capture)
    }

    @Test
    fun `a handler running past the hang limit is reported with its stack, then when it finishes`() {
        val bus = bus(EventWatchConfig(hangWarningMs = 50))
        bus.forOwner("sleepy").subscribe<PlayerJoinEvent> { Thread.sleep(300) }

        bus.publishAsync(PlayerJoinEvent(FakePlayer())).get(5, TimeUnit.SECONDS)

        val hang = warnings.single { "has been handling" in it }
        assertTrue("Root 'sleepy'" in hang && "husk-events-sleepy" in hang, hang)
        assertTrue("java.lang.Thread.sleep" in hang && "EventWatchTest" in hang, "stack missing: $hang")
        assertTrue(warnings.any { "Root 'sleepy' finished PlayerJoinEvent after" in it }, "$warnings")
    }

    @Test
    fun `a backlog past the limit is reported once per crossing`() {
        val bus = bus(EventWatchConfig(backlogWarning = 3))
        val release = CountDownLatch(1)
        bus.forOwner("slow").subscribe<PlayerJoinEvent> { release.await() }

        val all = (1..10).map { bus.publishAsync(PlayerJoinEvent(FakePlayer())) }
        release.countDown()
        all.forEach { it.get(5, TimeUnit.SECONDS) }

        val backlog = warnings.filter { "Root 'slow' has over 3 events waiting" in it }
        assertEquals(1, backlog.size, "$warnings")
    }

    @Test
    fun `publishing on a closed bus with hang warnings on does not throw`() {
        val bus = bus(EventWatchConfig(hangWarningMs = 50))
        bus.subscribe<PlayerJoinEvent> { }
        bus.close()

        bus.publish(PlayerJoinEvent(FakePlayer()))
        assertTrue(bus.publishAsync(PlayerJoinEvent(FakePlayer())).isDone)
    }

    @Test
    fun `both checks are off by default`() {
        val bus = bus(EventWatchConfig())
        val release = CountDownLatch(1)
        bus.forOwner("slow").subscribe<PlayerJoinEvent> { release.await(200, TimeUnit.MILLISECONDS) }

        val all = (1..10).map { bus.publishAsync(PlayerJoinEvent(FakePlayer())) }
        all.forEach { it.get(10, TimeUnit.SECONDS) }

        assertTrue(warnings.isEmpty(), "$warnings")
    }
}
