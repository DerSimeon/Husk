package lol.simeon.husk.event

import lol.simeon.husk.api.event.Event
import lol.simeon.husk.api.event.EventBus
import lol.simeon.husk.logging.Log
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

/**
 * Typed bus: a handler gets events that are instances of its type, in subscription order. Each
 * subscription has an owner (a root's name) so errors name the culprit and a disabled root's
 * handlers can be dropped.
 *
 * [publishAsync] runs each owner's handlers on that owner's own thread, off the network threads:
 * one root's slow handler never delays another root's events, while each root still sees its
 * events in publish order. [executorFor] makes an owner's executor (tests pass a direct one).
 */
class EventBusImpl(
    private val executorFor: (owner: String) -> Executor = ::newEventThread,
) : EventBus, AutoCloseable {
    private class Subscription(val owner: String, val type: Class<*>, val handler: (Any) -> Unit)

    private val subscriptions = CopyOnWriteArrayList<Subscription>()
    private val executors = ConcurrentHashMap<String, Executor>()

    @Volatile
    private var closed = false

    override fun <T : Event> subscribe(type: Class<T>, handler: (T) -> Unit) = subscribe(SERVER, type, handler)

    @Suppress("UNCHECKED_CAST")
    fun <T : Event> subscribe(owner: String, type: Class<T>, handler: (T) -> Unit) {
        subscriptions += Subscription(owner, type, handler as (Any) -> Unit)
    }

    /** Drops [owner]'s handlers and, once its queued events ran, its thread. */
    fun unsubscribeAll(owner: String) {
        subscriptions.removeIf { it.owner == owner }
        (executors.remove(owner) as? ExecutorService)?.shutdown()
    }

    /** The bus as one root sees it: its subscriptions are tagged with [owner]. */
    fun forOwner(owner: String): EventBus = object : EventBus {
        override fun <T : Event> subscribe(type: Class<T>, handler: (T) -> Unit) =
            this@EventBusImpl.subscribe(owner, type, handler)

        override fun publish(event: Event) = this@EventBusImpl.publish(event)
    }

    override fun publish(event: Event) = run(subscriptions.filter { it.type.isInstance(event) }, event)

    @Suppress("TooGenericExceptionCaught") // isolating roots from each other is the point
    private fun run(subs: List<Subscription>, event: Event) {
        for (sub in subs) {
            try {
                sub.handler(event)
            } catch (e: Exception) {
                Log.error("Root '${sub.owner}' failed handling ${event.javaClass.simpleName}", e)
            }
        }
    }

    /**
     * Publishes on each listening owner's thread; the future completes with [event] once every
     * owner's handlers ran. With a [timeout], an owner still busy after it is logged and no longer
     * waited for (its handlers keep running, but their later changes to [event] may be missed).
     * Completes at once when nobody listens or the bus is closed. Never completes exceptionally.
     */
    fun <T : Event> publishAsync(event: T, timeout: Duration? = null): CompletableFuture<T> {
        val byOwner = subscriptions.filter { it.type.isInstance(event) }.groupBy { it.owner }
        val done = byOwner.mapNotNull { (owner, subs) ->
            val future = submit(owner) { run(subs, event) } ?: return@mapNotNull null
            if (timeout == null) return@mapNotNull future
            future.completeOnTimeout(TIMED_OUT, timeout.toMillis(), TimeUnit.MILLISECONDS).thenAccept {
                if (it === TIMED_OUT) {
                    val name = event.javaClass.simpleName
                    Log.warn("Root '$owner' took over ${timeout.toMillis()} ms on $name; not waiting for it")
                }
            }
        }
        return CompletableFuture.allOf(*done.toTypedArray()).thenApply { event }
    }

    /** Runs [task] on [owner]'s executor; null if the bus or that executor is shut down. */
    private fun submit(owner: String, task: () -> Unit): CompletableFuture<Any?>? {
        if (closed) return null
        return try {
            CompletableFuture.supplyAsync({ task() }, executors.computeIfAbsent(owner, executorFor))
        } catch (_: RejectedExecutionException) {
            null
        }
    }

    override fun close() {
        closed = true
        executors.values.forEach { (it as? ExecutorService)?.shutdown() }
        executors.clear()
    }

    private companion object {
        const val SERVER = "server"
        val TIMED_OUT = Any()

        // ponytail: one platform thread per root; virtual threads if roots ever number in the hundreds.
        fun newEventThread(owner: String): ExecutorService = Executors.newSingleThreadExecutor { task ->
            Thread(task, "husk-events-$owner").apply { isDaemon = true }
        }
    }
}
