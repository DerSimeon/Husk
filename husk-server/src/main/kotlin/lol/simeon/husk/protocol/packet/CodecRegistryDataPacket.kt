package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.nbt.CompoundBinaryTag

/** Registry Data as sent by 1.20.2–1.20.4: the whole registry [codec] as one nameless NBT compound. */
class CodecRegistryDataPacket(val codec: CompoundBinaryTag) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) = buf.writeCompoundTag(codec, version)
}
