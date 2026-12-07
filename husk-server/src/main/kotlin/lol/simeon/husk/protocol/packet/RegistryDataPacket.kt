package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.nbt.CompoundBinaryTag

/**
 * One registry's data (1.20.2+): registry id + entries, each an identifier and an optional nameless
 * NBT compound. Sent during CONFIGURATION so the client can build its registries before PLAY.
 */
class RegistryDataPacket(
    val registryId: String,
    val entries: List<Entry>,
) : ClientboundPacket {
    class Entry(val key: String, val data: CompoundBinaryTag?)

    override fun encode(buf: ByteMessage, version: Version) {
        buf.writeString(registryId)
        buf.writeList(entries) { entry ->
            buf.writeString(entry.key)
            buf.writeOptional(entry.data) { buf.writeCompoundTag(it, version) }
        }
    }
}
