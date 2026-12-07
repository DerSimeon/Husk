package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

/** Login Plugin Request (1.13+): asks the client — or a proxy in front of us — to answer on [channel]. */
class LoginPluginRequestPacket(val messageId: Int, val channel: String, val data: ByteArray) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.writeVarInt(messageId)
        buf.writeString(channel)
        buf.buf.writeBytes(data)
    }
}
