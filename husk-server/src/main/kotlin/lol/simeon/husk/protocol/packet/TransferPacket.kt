package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

/** Transfer (1.20.5+): the client disconnects and joins [host]:[port] itself. */
class TransferPacket(val host: String, val port: Int) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.writeString(host)
        buf.writeVarInt(port)
    }
}
