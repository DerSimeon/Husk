package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

class PongResponsePacket(val payload: Long) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.buf.writeLong(payload)
    }
}
