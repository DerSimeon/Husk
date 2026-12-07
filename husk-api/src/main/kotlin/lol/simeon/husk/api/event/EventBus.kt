package lol.simeon.husk.api.event

/**
 * Minimal typed event bus.
 *
 * A handler gets every published event that is an instance of its type (subscribe to [Event] to
 * see all). Handlers run in subscription order. A handler that throws is logged and skipped; the
 * other handlers and the player's connection are unaffected.
 *
 * Server events (login, join, quit, plugin message) run on the subscribing root's own event
 * thread, never on a network thread, and in publish order for that root. A root that blocks only
 * delays its own events, except logins: they wait for every root, at most 5 seconds per root
 * (including time it spends on earlier events), and a root not done by then gets the login
 * refused ("server busy"). Keep handlers quick.
 * [publish] itself runs handlers on the caller's thread.
 */
interface EventBus {
    fun <T : Event> subscribe(type: Class<T>, handler: (T) -> Unit)
    fun publish(event: Event)
}

/** Reified sugar: `events.subscribe<PlayerJoinEvent> { ... }`. */
inline fun <reified T : Event> EventBus.subscribe(noinline handler: (T) -> Unit) =
    subscribe(T::class.java, handler)
