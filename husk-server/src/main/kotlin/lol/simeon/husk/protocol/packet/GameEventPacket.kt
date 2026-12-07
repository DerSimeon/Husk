package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

/** Game Event (game_state_change): a u8 reason + f32 value. Reason 13 = start waiting for chunks. */
class GameEventPacket(val reason: Int, val value: Float = 0f) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.buf.writeByte(reason)
        buf.buf.writeFloat(value)
    }
}
