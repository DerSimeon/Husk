package lol.simeon.husk.event

import lol.simeon.husk.api.event.Event
import lol.simeon.husk.api.event.EventBus
import lol.simeon.husk.logging.Log
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Typed bus: a handler gets events that are instances of its type, in subscription order. Each
 * subscription has an owner (a root's name) so errors name the culprit and a disabled root's
 * handlers can be dropped. [publishAsync] runs handlers on [executor], off the network threads.
 *
 * ponytail: one event thread for every root. A handler that blocks for long delays everyone's
 * events (and logins); give roots their own executors if that ever bites.
 */
class EventBusImpl(private val executor: Executor = newEventThread()) : EventBus, AutoCloseable {
    private class Subscription(val owner: String, val type: Class<*>, val handler: (Any) -> Unit)

    private val subscriptions = CopyOnWriteArrayList<Subscription>()

    override fun <T : Event> subscribe(type: Class<T>, handler: (T) -> Unit) = subscribe(SERVER, type, handler)

    @Suppress("UNCHECKED_CAST")
    fun <T : Event> subscribe(owner: String, type: Class<T>, handler: (T) -> Unit) {
        subscriptions += Subscription(owner, type, handler as (Any) -> Unit)
    }

    fun unsubscribeAll(owner: String) {
        subscriptions.removeIf { it.owner == owner }
    }

    /** The bus as one root sees it: its subscriptions are tagged with [owner]. */
    fun forOwner(owner: String): EventBus = object : EventBus {
        override fun <T : Event> subscribe(type: Class<T>, handler: (T) -> Unit) =
            this@EventBusImpl.subscribe(owner, type, handler)

        override fun publish(event: Event) = this@EventBusImpl.publish(event)
    }

    @Suppress("TooGenericExceptionCaught") // isolating roots from each other is the point
    override fun publish(event: Event) {
        for (sub in subscriptions) {
            if (!sub.type.isInstance(event)) continue
            try {
                sub.handler(event)
            } catch (e: Exception) {
                Log.error("Root '${sub.owner}' failed handling ${event.javaClass.simpleName}", e)
            }
        }
    }

    /**
     * Publishes on the event thread; the future completes with [event] once every handler ran.
     * Completes at once when nobody listens or the bus is shut down. Never completes exceptionally.
     */
    fun <T : Event> publishAsync(event: T): CompletableFuture<T> {
        if (subscriptions.none { it.type.isInstance(event) }) return CompletableFuture.completedFuture(event)
        return try {
            CompletableFuture.supplyAsync({ publish(event); event }, executor)
        } catch (_: RejectedExecutionException) {
            CompletableFuture.completedFuture(event)
        }
    }

    override fun close() {
        (executor as? ExecutorService)?.shutdown()
    }

    private companion object {
        const val SERVER = "server"

        fun newEventThread(): ExecutorService = Executors.newSingleThreadExecutor { task ->
            Thread(task, "husk-events").apply { isDaemon = true }
        }
    }
}
