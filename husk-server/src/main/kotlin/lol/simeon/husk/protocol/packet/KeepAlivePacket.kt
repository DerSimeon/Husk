package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

class KeepAlivePacket(val id: Long) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        // Keep Alive payload became a Long in 1.12.2 (protocol 340); VarInt in 1.12.1 and before.
        if (version.isAtLeast(Version.MINECRAFT_1_12_2)) buf.buf.writeLong(id) else buf.writeVarInt(id.toInt())
    }
}
