package lol.simeon.husk.root

import lol.simeon.husk.api.HuskServer
import lol.simeon.husk.api.scheduler.Scheduler
import lol.simeon.husk.event.EventBusImpl
import lol.simeon.husk.logging.Log
import java.util.logging.Logger

/** Drives root lifecycle: enable on boot, disable in reverse order on shutdown. */
class RootManager(
    private val server: HuskServer,
    private val events: EventBusImpl,
    private val scheduler: Scheduler,
) {
    private val enabled = mutableListOf<LoadedRoot>()

    fun enableAll(roots: List<LoadedRoot>) {
        for (loaded in roots) {
            val name = loaded.descriptor.name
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
