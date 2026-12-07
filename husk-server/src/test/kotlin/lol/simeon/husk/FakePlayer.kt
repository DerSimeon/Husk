package lol.simeon.husk

import lol.simeon.husk.api.player.Player
import lol.simeon.husk.api.player.ProfileProperty
import lol.simeon.mycelium.Version
import net.kyori.adventure.text.Component
import java.net.InetSocketAddress
import java.util.UUID

/** A [Player] with no connection behind it, for registry and event tests. */
class FakePlayer(override val uuid: UUID = UUID.randomUUID(), override val username: String = "Tester") : Player {
    override val protocolVersion: Version = Version.MINECRAFT_1_21
    override val remoteAddress = InetSocketAddress.createUnresolved("127.0.0.1", 1)
    override val virtualHost = InetSocketAddress.createUnresolved("localhost", 25565)
    override val properties = emptyList<ProfileProperty>()
    override val isOnline = true

    override fun sendPluginMessage(channel: String, data: ByteArray) = Unit
    override fun transfer(host: String, port: Int) = false
    override fun disconnect(reason: Component) = Unit
}
