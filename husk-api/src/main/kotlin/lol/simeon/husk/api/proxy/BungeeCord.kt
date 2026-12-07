package lol.simeon.husk.api.proxy

import lol.simeon.husk.api.player.Player
import lol.simeon.mycelium.Version
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * The BungeeCord plugin messaging channel, as understood by BungeeCord and by Velocity with
 * `bungee-plugin-message-channel = true`. Messages go out as a clientbound plugin message on the
 * player's connection; the proxy intercepts them. Without a proxy the client just ignores them.
 */
object BungeeCord {
    const val LEGACY_CHANNEL = "BungeeCord"
    const val CHANNEL = "bungeecord:main"

    /** The channel name the proxy expects for [player]'s client version. */
    fun channel(player: Player): String =
        if (player.protocolVersion.isAtLeast(Version.MINECRAFT_1_13)) CHANNEL else LEGACY_CHANNEL

    /** Sends a message made of UTF strings (subchannel first), e.g. `send(p, "Connect", "lobby")`. */
    fun send(player: Player, subchannel: String, vararg args: String) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeUTF(subchannel)
            args.forEach(out::writeUTF)
        }
        player.sendPluginMessage(channel(player), bytes.toByteArray())
    }

    /** Asks the proxy to move [player] to the server registered as [server]. */
    fun connect(player: Player, server: String) = send(player, "Connect", server)
}
