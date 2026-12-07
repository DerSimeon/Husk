package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

/** JSON status document (favicon, players, version, description). */
class StatusResponsePacket(val json: String) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) = buf.writeString(json)
}
