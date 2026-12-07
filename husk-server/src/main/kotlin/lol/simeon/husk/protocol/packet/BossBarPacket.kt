package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.husk.protocol.writeComponentSafe
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.text.Component
import java.util.UUID

/** Boss Bar (1.9+). Colours/divisions are wire enum ordinals; map from Adventure's enums when sending. */
class BossBarPacket(val uuid: UUID, val action: Action) : ClientboundPacket {
    sealed interface Action {
        val id: Int
        fun encode(buf: ByteMessage, version: Version)
    }

    class Add(
        val title: Component,
        val health: Float,
        val color: Int,
        val division: Int,
        val flags: Int,
    ) : Action {
        override val id = 0
        override fun encode(buf: ByteMessage, version: Version) {
            buf.writeComponentSafe(title, version)
            buf.buf.writeFloat(health)
            buf.writeVarInt(color)
            buf.writeVarInt(division)
            buf.buf.writeByte(flags)
        }
    }

    object Remove : Action {
        override val id = 1
        override fun encode(buf: ByteMessage, version: Version) = Unit
    }

    class UpdateHealth(val health: Float) : Action {
        override val id = 2
        override fun encode(buf: ByteMessage, version: Version) = buf.buf.writeFloat(health).let {}
    }

    class UpdateTitle(val title: Component) : Action {
        override val id = 3
        override fun encode(buf: ByteMessage, version: Version) = buf.writeComponentSafe(title, version)
    }

    class UpdateStyle(val color: Int, val division: Int) : Action {
        override val id = 4
        override fun encode(buf: ByteMessage, version: Version) {
            buf.writeVarInt(color)
            buf.writeVarInt(division)
        }
    }

    class UpdateFlags(val flags: Int) : Action {
        override val id = 5
        override fun encode(buf: ByteMessage, version: Version) = buf.buf.writeByte(flags).let {}
    }

    override fun encode(buf: ByteMessage, version: Version) {
        buf.writeUUID(uuid)
        buf.writeVarInt(action.id)
        action.encode(buf, version)
    }
}
