package lol.simeon.husk

import lol.simeon.husk.api.HuskServer
import lol.simeon.husk.api.player.Player
import net.kyori.adventure.text.Component
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Default [HuskServer]. The connection handler registers players on entering PLAY. */
class HuskServerImpl(override val version: String) : HuskServer {
    private val online = ConcurrentHashMap<UUID, Player>()
    private val view = Collections.unmodifiableCollection(online.values)

    override fun players(): Collection<Player> = view

    override fun player(uuid: UUID): Player? = online[uuid]

    override fun player(username: String): Player? =
        online.values.firstOrNull { it.username.equals(username, ignoreCase = true) }

    override fun broadcast(message: Component) = online.values.forEach { it.sendMessage(message) }

    /** @return the player previously registered under the same UUID, which the caller should kick. */
    fun register(player: Player): Player? = online.put(player.uuid, player)

    /** Removes [player] only if it is still the one registered under its UUID. */
    fun unregister(player: Player): Boolean = online.remove(player.uuid, player)
}
