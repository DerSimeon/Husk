package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

/** Player Abilities (clientbound): flags bitfield + fly speed + fov modifier. */
class PlayerAbilitiesPacket(val flags: Int, val flyingSpeed: Float, val fovModifier: Float) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.buf.writeByte(flags)
        buf.buf.writeFloat(flyingSpeed)
        buf.buf.writeFloat(fovModifier)
    }
}
