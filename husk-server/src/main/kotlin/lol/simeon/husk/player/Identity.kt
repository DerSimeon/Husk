package lol.simeon.husk.player

import lol.simeon.husk.api.player.ProfileProperty
import java.net.InetAddress
import java.util.UUID

/**
 * Who a player is: from Login Start in offline mode, or from Velocity's signed data when
 * forwarding ([address] is then the real client IP; null means "use the socket peer").
 */
class Identity(
    val uuid: UUID,
    val username: String,
    val address: InetAddress? = null,
    val properties: List<ProfileProperty> = emptyList(),
)
