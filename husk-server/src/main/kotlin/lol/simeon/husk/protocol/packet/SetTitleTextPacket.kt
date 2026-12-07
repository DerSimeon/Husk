package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.husk.protocol.writeComponentSafe
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.text.Component

class SetTitleTextPacket(val title: Component) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) = buf.writeComponentSafe(title, version)
}
