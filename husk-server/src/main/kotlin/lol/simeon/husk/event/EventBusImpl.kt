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
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Owner of the server's own subscriptions; no root may take this name. */
const val SERVER_OWNER = "server"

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
    private val dropping = ConcurrentHashMap.newKeySet<String>() // owners we warned about dropping for
    private val retired = mutableSetOf<String>() // unsubscribed owners; also the lock for (un)subscribing
    // Cancelled checks are removed at once, not left queued until their delay runs out.
    private val watchdog: ScheduledThreadPoolExecutor? = if (watch.hangWarningMs > 0) {
        ScheduledThreadPoolExecutor(1, ::watchdogThread).apply { removeOnCancelPolicy = true }
    } else {
        null
    }

    @Volatile
    private var closed = false

    override fun <T : Event> subscribe(type: Class<T>, handler: (T) -> Unit) = subscribe(SERVER_OWNER, type, handler)

    /**
     * Subscribing creates [owner]'s executor; publishing only looks it up. So once
     * [unsubscribeAll] removed it, an event published concurrently can't bring it back, and a
     * disabled owner subscribing late (from a leftover task) is refused.
     */
    @Suppress("UNCHECKED_CAST")
    fun <T : Event> subscribe(owner: String, type: Class<T>, handler: (T) -> Unit) = synchronized(retired) {
        check(!closed) { "event bus is closed" }
        check(owner !in retired) { "'$owner' is disabled and can't subscribe" }
        executors.computeIfAbsent(owner, executorFor)
        subscriptions += Subscription(owner, type, handler as (Any) -> Unit)
    }

    /**
     * Drops [owner]'s handlers and its thread for good, waiting (up to [DRAIN_TIMEOUT_S] s) for
     * events already queued to finish, so the caller can then disable the root and close its classes.
     */
    fun unsubscribeAll(owner: String) {
        val removed = synchronized(retired) {
            retired += owner
            subscriptions.removeIf { it.owner == owner }
            executors.remove(owner)
        }
        val executor = removed as? ExecutorService ?: return
        executor.shutdown()
        if (!executor.awaitTermination(DRAIN_TIMEOUT_S, TimeUnit.SECONDS)) {
            Log.warn("Root '$owner' still handling events after ${DRAIN_TIMEOUT_S}s; disabling it anyway")
        }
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
        val thread = Thread.currentThread()
        val started = System.nanoTime()
        val name = event.javaClass.simpleName
        val hung = AtomicBoolean()
        val warn = Runnable {
            hung.set(true)
            val stack = thread.stackTrace.take(STACK_DEPTH).joinToString("\n") { "    at $it" }
            val limit = watch.hangWarningMs
            Log.warn("Root '$owner' has been handling $name for over $limit ms on ${thread.name}:\n$stack")
        }
        val check = watchdog?.let { dog ->
            try {
                dog.schedule(warn, watch.hangWarningMs, TimeUnit.MILLISECONDS)
            } catch (_: RejectedExecutionException) {
                null // bus closed: nothing to watch for
            }
        } ?: return null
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
     * owner's handlers ran. Completes at once when nobody listens or the bus is closed.
     *
     * With a [timeout], counted from now (time spent on the owner's earlier events counts too, so
     * a stuck owner can't hold the caller forever), an owner not done by then is logged and the
     * future fails with a [TimeoutException]: the caller can't know what that owner would have
     * decided. Without one it never completes exceptionally.
     *
     * A [droppable] event is not queued for an owner that already has [MAX_BACKLOG] events
     * waiting, so a stalled root can't make the server hold ever more of them in memory.
     */
    fun <T : Event> publishAsync(
        event: T,
        timeout: Duration? = null,
        droppable: Boolean = false,
    ): CompletableFuture<T> {
        val byOwner = subscriptions.filter { it.type.isInstance(event) }.groupBy { it.owner }
        val timedOut = AtomicBoolean()
        val done = byOwner.mapNotNull { (owner, subs) ->
            val future = submit(owner, droppable) { run(subs, event) } ?: return@mapNotNull null
            if (timeout == null) return@mapNotNull future
            future.completeOnTimeout(TIMED_OUT, timeout.toMillis(), TimeUnit.MILLISECONDS).thenAccept {
                if (it === TIMED_OUT) {
                    timedOut.set(true)
                    val name = event.javaClass.simpleName
                    Log.warn("Root '$owner' not done with $name after ${timeout.toMillis()} ms; refusing it")
                }
            }
        }
        // handle, not thenApply: even if a task died (a VM error), the caller gets the event back.
        return CompletableFuture.allOf(*done.toTypedArray()).handle { _, _ ->
            if (timedOut.get()) throw TimeoutException("a root took over ${timeout?.toMillis()} ms")
            event
        }
    }

    /**
     * Runs [task] on [owner]'s executor; null if the bus is closed, [owner] was unsubscribed, or
     * the task is [droppable] and [owner] is [MAX_BACKLOG] behind.
     */
    private fun submit(owner: String, droppable: Boolean, task: () -> Unit): CompletableFuture<Any?>? {
        val queued = pending.computeIfAbsent(owner) { AtomicInteger() }
        // Take the slot first: a check-then-increment would let concurrent publishers overshoot.
        val count = queued.incrementAndGet()
        val executor = executors[owner]?.takeUnless { closed || droppable && tooFarBehind(owner, count) }
        if (executor == null) {
            queued.decrementAndGet()
            return null
        }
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
            }, executor)
        } catch (_: RejectedExecutionException) {
            queued.decrementAndGet()
            null
        }
    }

    /** True if [count] (this event included) is over [MAX_BACKLOG]; warns once each time [owner] gets there. */
    private fun tooFarBehind(owner: String, count: Int): Boolean {
        if (count <= MAX_BACKLOG) {
            dropping.remove(owner)
            return false
        }
        if (dropping.add(owner)) Log.warn("Root '$owner' is $MAX_BACKLOG events behind; dropping plugin messages")
        return true
    }

    // Under the subscribe lock, so a subscribe racing with close can't add an executor after the clear.
    override fun close() = synchronized(retired) {
        closed = true
        watchdog?.shutdownNow()
        executors.values.forEach { (it as? ExecutorService)?.shutdown() }
        executors.clear()
    }

    private companion object {
        const val STACK_DEPTH = 12
        const val DRAIN_TIMEOUT_S = 5L
        const val MAX_BACKLOG = 1024 // droppable events per root; plugin messages: ≤ 32 MiB
        val TIMED_OUT = Any()

        fun watchdogThread(task: Runnable) = Thread(task, "husk-events-watchdog").apply { isDaemon = true }

        // ponytail: one platform thread per root; virtual threads if roots ever number in the hundreds.
        fun newEventThread(owner: String): ExecutorService = Executors.newSingleThreadExecutor { task ->
            Thread(task, "husk-events-$owner").apply { isDaemon = true }
        }
    }
}
