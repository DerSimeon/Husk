package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.husk.protocol.writeComponentSafe
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.text.Component
import java.util.UUID

/** Chat Message (1.8–1.18.2): JSON + position (1 system, 2 action bar) + a nil sender UUID from 1.16. */
class LegacyChatPacket(val content: Component, val position: Int) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.writeComponentSafe(content, version)
        buf.buf.writeByte(position)
        if (version.isAtLeast(Version.MINECRAFT_1_16)) buf.writeUUID(UUID(0, 0))
    }

    companion object {
        const val SYSTEM = 1
        const val GAME_INFO = 2
    }
}
