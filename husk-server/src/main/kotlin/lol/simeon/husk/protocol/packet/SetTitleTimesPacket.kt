package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

class SetTitleTimesPacket(val fadeIn: Int, val stay: Int, val fadeOut: Int) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.buf.writeInt(fadeIn)
        buf.buf.writeInt(stay)
        buf.buf.writeInt(fadeOut)
    }
}
