package lol.simeon.husk.api

import lol.simeon.husk.api.player.Player
import net.kyori.adventure.text.Component
import java.util.UUID

/** The running server, as roots see it. */
interface HuskServer {
    /** Server version string. */
    val version: String

    /** Players currently in PLAY. A live, read-only view; safe to iterate from any thread. */
    fun players(): Collection<Player>

    fun player(uuid: UUID): Player?

    /** Case-insensitive. */
    fun player(username: String): Player?

    /** Send a chat message to every connected player. */
    fun broadcast(message: Component)
}
