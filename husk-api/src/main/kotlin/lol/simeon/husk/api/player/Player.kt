package lol.simeon.husk.api.player

import lol.simeon.mycelium.Version
import net.kyori.adventure.audience.Audience
import net.kyori.adventure.text.Component
import java.net.InetSocketAddress
import java.util.UUID

/**
 * A player in the PLAY phase. Lives from just before [lol.simeon.husk.api.event.PlayerJoinEvent]
 * until [lol.simeon.husk.api.event.PlayerQuitEvent]; after that every send is a no-op.
 *
 * Every method is safe to call from any thread: packets are handed to the connection's own
 * event loop. As an Adventure [Audience] it supports, per client version:
 *  - `sendMessage`, `sendActionBar`: all versions.
 *  - `showTitle` / `sendTitlePart` / `clearTitle` / `resetTitle`: all versions.
 *  - `showBossBar` / `hideBossBar` (live updates included): 1.9+; ignored on 1.8.
 *  - `playSound(sound)`, `playSound(sound, x, y, z)`, `playSound(sound, Emitter.self())`: all
 *    versions. The client only plays sound names it knows (1.8 uses pre-flattening names).
 * Other Audience methods (tab list header, books, resource packs, stopSound, signed chat) are
 * not implemented and do nothing.
 */
interface Player : Audience {
    val uuid: UUID
    val username: String
    val protocolVersion: Version

    /** The player's address: the socket peer, or the real client IP when Velocity forwards it. */
    val remoteAddress: InetSocketAddress

    /** Host and port the client typed to connect (from the handshake), unresolved. */
    val virtualHost: InetSocketAddress

    /** Game profile properties (e.g. `textures`). Empty in offline mode without forwarding. */
    val properties: List<ProfileProperty>

    /** False once the connection has closed. */
    val isOnline: Boolean

    /**
     * Sends a custom payload on [channel]. Clients before 1.13 take legacy names such as
     * `BungeeCord` (at most 20 chars); 1.13+ take namespaced keys such as `bungeecord:main`
     * (a key without a namespace gets `minecraft:`). [data] is at most 1 MiB.
     *
     * @throws IllegalArgumentException if [channel] or [data] is invalid for this player's version.
     */
    fun sendPluginMessage(channel: String, data: ByteArray)

    /**
     * Sends the client to another server directly with the Transfer packet. The target must
     * accept transfers (`accepts-transfers=true` on vanilla/Paper).
     *
     * @return false, and sends nothing, if the client is older than 1.20.5 (no Transfer packet)
     *   or already offline. Behind a proxy use [lol.simeon.husk.api.proxy.BungeeCord.connect].
     */
    fun transfer(host: String, port: Int): Boolean

    fun disconnect(reason: Component)
}
