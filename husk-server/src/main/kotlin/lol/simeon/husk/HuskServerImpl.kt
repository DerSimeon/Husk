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

    /**
     * Registers [player], then runs [announce] with the player it replaced (which the caller should
     * kick). [announce] runs under the lock [unregister] takes too, so events published from it
     * reach roots in registration order even when connections on different threads race.
     */
    fun register(player: Player, announce: (replaced: Player?) -> Unit = {}): Player? =
        synchronized(lock) { online.put(player.uuid, player).also(announce) }

    /** Removes [player] only if it is still the one registered under its UUID; [announce] as in [register]. */
    fun unregister(player: Player, announce: () -> Unit = {}): Boolean =
        synchronized(lock) { online.remove(player.uuid, player).also { announce() } }

    private val lock = Any()
}
