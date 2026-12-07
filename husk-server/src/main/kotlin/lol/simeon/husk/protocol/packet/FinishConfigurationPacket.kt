package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

class FinishConfigurationPacket : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) = Unit // no fields
}
