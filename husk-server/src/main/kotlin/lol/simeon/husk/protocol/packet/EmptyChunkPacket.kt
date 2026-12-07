package lol.simeon.husk.protocol.packet

import io.netty.buffer.Unpooled
import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.nbt.CompoundBinaryTag

/**
 * An all-air Chunk Data + light packet (map_chunk). Every section is a single-valued air palette
 * with the given [biomeId]; [sectionCount] must equal the dimension height / 16. Empty heightmaps,
 * block entities, and light — enough for a void limbo. Only sent to 1.20.3+ (older clients leave
 * the terrain screen without chunks). Layout by version:
 *  - 1.20.3–1.21.4: NBT heightmaps; paletted containers carry a (zero) data-array length.
 *  - 1.21.5+: heightmaps are a prefixed array; the data-array length is gone.
 *  - 26.1+: each section adds a fluid count after the block count.
 */
class EmptyChunkPacket(
    val chunkX: Int,
    val chunkZ: Int,
    val sectionCount: Int,
    val biomeId: Int,
) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.buf.writeInt(chunkX)
        buf.buf.writeInt(chunkZ)
        val compact = version.isAtLeast(Version.MINECRAFT_1_21_5) // array heightmaps, no data-array lengths
        if (compact) buf.writeVarInt(0) else buf.writeCompoundTag(CompoundBinaryTag.empty(), version)

        val sections = Unpooled.buffer()
        try {
            val out = ByteMessage(sections)
            // Single-valued paletted container: bits per entry 0, the value, then (pre-1.21.5) an empty data array.
            fun singleValued(value: Int) {
                sections.writeByte(0)
                out.writeVarInt(value)
                if (!compact) out.writeVarInt(0)
            }
            repeat(sectionCount) {
                sections.writeShort(0) // block count
                if (version.isAtLeast(Version.MINECRAFT_26_1)) sections.writeShort(0) // fluid count
                singleValued(0) // block states: air
                singleValued(biomeId) // biomes
            }
            buf.writeVarInt(sections.readableBytes())
            buf.buf.writeBytes(sections)
        } finally {
            sections.release()
        }

        buf.writeVarInt(0) // block entities
        buf.writeVarInt(0) // sky light mask
        buf.writeVarInt(0) // block light mask
        buf.writeVarInt(0) // empty sky light mask
        buf.writeVarInt(0) // empty block light mask
        buf.writeVarInt(0) // sky light arrays
        buf.writeVarInt(0) // block light arrays
    }
}
