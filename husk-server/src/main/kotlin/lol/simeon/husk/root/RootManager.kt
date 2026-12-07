package lol.simeon.husk.root

import lol.simeon.husk.api.HuskServer
import lol.simeon.husk.api.scheduler.Scheduler
import lol.simeon.husk.event.EventBusImpl
import lol.simeon.husk.event.SERVER_OWNER
import lol.simeon.husk.logging.Log
import java.util.logging.Logger

/** Drives root lifecycle: enable on boot, disable in reverse order on shutdown. */
class RootManager(
    private val server: HuskServer,
    private val events: EventBusImpl,
    private val scheduler: Scheduler,
) {
    private val enabled = mutableListOf<LoadedRoot>()

    /**
     * Enables [roots] in order. A root's name owns its event subscriptions, so a root named like
     * the server or like one tried before it is refused rather than mixed up with the other.
     */
    fun enableAll(roots: List<LoadedRoot>) {
        val taken = mutableSetOf(SERVER_OWNER)
        for (loaded in roots) {
            val name = loaded.descriptor.name
            if (!taken.add(name)) {
                Log.error("Not enabling root $name: that name is reserved or taken by another root")
                loaded.classLoader.close()
                continue
            }
            try {
                val context = RootContextImpl(
                    server,
                    Logger.getLogger(name),
                    events.forOwner(name),
                    scheduler,
                    loaded.descriptor,
                )
                loaded.root.onEnable(context)
                enabled += loaded
                Log.success("Enabled root $name v${loaded.descriptor.version}")
            } catch (e: Exception) {
                events.unsubscribeAll(name)
                Log.error("Failed to enable root $name: ${e.message}")
            }
        }
    }

    fun disableAll() {
        for (loaded in enabled.asReversed()) {
            events.unsubscribeAll(loaded.descriptor.name)
            try {
                loaded.root.onDisable()
                loaded.classLoader.close()
            } catch (e: Exception) {
                Log.error("Error disabling root ${loaded.descriptor.name}: ${e.message}")
            }
        }
        enabled.clear()
    }
}
