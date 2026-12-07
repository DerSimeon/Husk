package lol.simeon.husk.api.event

import lol.simeon.mycelium.Version
import net.kyori.adventure.text.Component
import java.net.InetSocketAddress
import java.util.UUID

/**
 * A client finished logging in (after Velocity forwarding, if enabled) and is about to get
 * Login Success. Call [deny] to refuse it: it is disconnected with the reason and never joins.
 * There is no [lol.simeon.husk.api.player.Player] yet; this event carries the identity it will have.
 */
class PlayerLoginEvent(
    val uuid: UUID,
    val username: String,
    val protocolVersion: Version,
    val remoteAddress: InetSocketAddress,
) : Event {
    /** Non-null once a handler denied the login. The last handler to call [deny]/[allow] wins. */
    @Volatile
    var denyReason: Component? = null
        private set

    val isDenied: Boolean get() = denyReason != null

    fun deny(reason: Component) {
        denyReason = reason
    }

    fun allow() {
        denyReason = null
    }
}
