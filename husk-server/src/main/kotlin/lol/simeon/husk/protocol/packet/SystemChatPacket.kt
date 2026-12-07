package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.text.Component

/** System Chat Message (1.19+). Pre-1.19 used the legacy "chat" packet (TODO in translate). */
class SystemChatPacket(val content: Component, val overlay: Boolean) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.writeComponent(content, version)
        buf.writeBoolean(overlay) // 1.19.1+; 1.19.0 used a VarInt position (TODO)
    }
}
