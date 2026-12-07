package lol.simeon.husk.event

import lol.simeon.husk.api.event.Event
import lol.simeon.husk.api.event.EventBus
import lol.simeon.husk.config.EventWatchConfig
import lol.simeon.husk.logging.Log
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Typed bus: a handler gets events that are instances of its type, in subscription order. Each
 * subscription has an owner (a root's name) so errors name the culprit and a disabled root's
 * handlers can be dropped.
 *
 * [publishAsync] runs each owner's handlers on that owner's own thread, off the network threads:
 * one root's slow handler never delays another root's events, while each root still sees its
 * events in publish order. [executorFor] makes an owner's executor (tests pass a direct one).
 *
 * [watch] turns on hang and backlog warnings (see [EventWatchConfig]); both are off by default.
 */
class EventBusImpl(
    private val watch: EventWatchConfig = EventWatchConfig(),
    private val executorFor: (owner: String) -> Executor = ::newEventThread,
) : EventBus, AutoCloseable {
    private class Subscription(val owner: String, val type: Class<*>, val handler: (Any) -> Unit)

    private val subscriptions = CopyOnWriteArrayList<Subscription>()
    private val executors = ConcurrentHashMap<String, Executor>()
    private val pending = ConcurrentHashMap<String, AtomicInteger>()
    private val watchdog: ScheduledExecutorService? =
        if (watch.hangWarningMs > 0) Executors.newSingleThreadScheduledExecutor(::watchdogThread) else null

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
            val done = watchHang(sub.owner, event)
            try {
                sub.handler(event)
            } catch (e: Throwable) {
                // Errors too: TODO(), NoClassDefFoundError and AssertionError are a root's bug, not
                // the server's. Only a VM failure (out of memory, stack overflow) goes on up.
                if (e is VirtualMachineError) throw e
                Log.error("Root '${sub.owner}' failed handling ${event.javaClass.simpleName}", e)
            } finally {
                done?.invoke()
            }
        }
    }

    /**
     * If hang warnings are on, warns (with this thread's stack) once a handler of [owner] has run
     * for [EventWatchConfig.hangWarningMs]. Returns the callback to run when the handler returns.
     */
    private fun watchHang(owner: String, event: Event): (() -> Unit)? {
        val dog = watchdog ?: return null
        val thread = Thread.currentThread()
        val started = System.nanoTime()
        val name = event.javaClass.simpleName
        val hung = AtomicBoolean()
        val check = dog.schedule({
            hung.set(true)
            val stack = thread.stackTrace.take(STACK_DEPTH).joinToString("\n") { "    at $it" }
            val limit = watch.hangWarningMs
            Log.warn("Root '$owner' has been handling $name for over $limit ms on ${thread.name}:\n$stack")
        }, watch.hangWarningMs, TimeUnit.MILLISECONDS)
        return {
            check.cancel(false)
            if (hung.get()) {
                val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
                Log.warn("Root '$owner' finished $name after $ms ms")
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
        // handle, not thenApply: even if a task died (a VM error), the caller gets the event back.
        return CompletableFuture.allOf(*done.toTypedArray()).handle { _, _ -> event }
    }

    /** Runs [task] on [owner]'s executor; null if the bus or that executor is shut down. */
    private fun submit(owner: String, task: () -> Unit): CompletableFuture<Any?>? {
        if (closed) return null
        val queued = pending.computeIfAbsent(owner) { AtomicInteger() }
        val count = queued.incrementAndGet()
        if (watch.backlogWarning > 0 && count == watch.backlogWarning + 1) {
            val limit = watch.backlogWarning
            Log.warn("Root '$owner' has over $limit events waiting; it handles them slower than they arrive")
        }
        return try {
            CompletableFuture.supplyAsync<Any?>({
                try {
                    task()
                } finally {
                    queued.decrementAndGet()
                }
            }, executors.computeIfAbsent(owner, executorFor))
        } catch (_: RejectedExecutionException) {
            queued.decrementAndGet()
            null
        }
    }

    override fun close() {
        closed = true
        watchdog?.shutdownNow()
        executors.values.forEach { (it as? ExecutorService)?.shutdown() }
        executors.clear()
    }

    private companion object {
        const val SERVER = "server"
        const val STACK_DEPTH = 12
        val TIMED_OUT = Any()

        fun watchdogThread(task: Runnable) = Thread(task, "husk-events-watchdog").apply { isDaemon = true }

        // ponytail: one platform thread per root; virtual threads if roots ever number in the hundreds.
        fun newEventThread(owner: String): ExecutorService = Executors.newSingleThreadExecutor { task ->
            Thread(task, "husk-events-$owner").apply { isDaemon = true }
        }
    }
}
