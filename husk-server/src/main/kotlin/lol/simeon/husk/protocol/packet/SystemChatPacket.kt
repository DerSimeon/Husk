package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.husk.protocol.writeComponentSafe
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.text.Component

/** System Chat Message (1.19+). [overlay] = action bar. Older clients take [LegacyChatPacket]. */
class SystemChatPacket(val content: Component, val overlay: Boolean) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.writeComponentSafe(content, version)
        if (version.isAtLeast(Version.MINECRAFT_1_19_1)) {
            buf.writeBoolean(overlay)
        } else {
            buf.writeVarInt(if (overlay) LegacyChatPacket.GAME_INFO else LegacyChatPacket.SYSTEM) // 1.19.0
        }
    }
}
