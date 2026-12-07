package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

/** Login-phase disconnect. Always a raw JSON chat string, even on modern versions. */
class LoginDisconnectPacket(val reasonJson: String) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) = buf.writeString(reasonJson)
}
