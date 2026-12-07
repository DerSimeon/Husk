package lol.simeon.husk.example

import lol.simeon.husk.api.Root
import lol.simeon.husk.api.RootContext
import lol.simeon.husk.api.event.PlayerJoinEvent
import lol.simeon.husk.api.event.PlayerQuitEvent
import lol.simeon.husk.api.event.subscribe
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor

/** Proves the API + loader end-to-end: logs joins and quits and greets every player. */
class ExampleRoot : Root {
    override fun onEnable(context: RootContext) {
        val log = context.logger
        context.events.subscribe<PlayerJoinEvent> { event ->
            val player = event.player
            log.info("${player.username} joined from ${player.remoteAddress} on ${player.protocolVersion}")
            player.sendMessage(Component.text("Welcome to the void, ${player.username}!", NamedTextColor.GRAY))
        }
        context.events.subscribe<PlayerQuitEvent> { log.info("${it.player.username} left") }
        log.info("ExampleRoot enabled on Husk ${context.server.version}")
    }

    override fun onDisable() {
        // nothing to clean up: the server drops this root's event handlers
    }
}
