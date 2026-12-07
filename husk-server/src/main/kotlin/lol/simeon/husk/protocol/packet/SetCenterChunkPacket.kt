package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

/** Set Center Chunk (update_view_position): the chunk the client centers its view on. */
class SetCenterChunkPacket(val chunkX: Int, val chunkZ: Int) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.writeVarInt(chunkX)
        buf.writeVarInt(chunkZ)
    }
}
