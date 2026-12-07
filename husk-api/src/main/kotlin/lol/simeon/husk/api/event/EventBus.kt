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
 * delays its own events. Login waits for every root's handlers, but at most 5 seconds per root
 * once they start; a root still busy after that is logged and the login is refused ("server
 * busy"), so keep login handlers quick.
 * [publish] itself runs handlers on the caller's thread.
 */
interface EventBus {
    fun <T : Event> subscribe(type: Class<T>, handler: (T) -> Unit)
    fun publish(event: Event)
}

/** Reified sugar: `events.subscribe<PlayerJoinEvent> { ... }`. */
inline fun <reified T : Event> EventBus.subscribe(noinline handler: (T) -> Unit) =
    subscribe(T::class.java, handler)
