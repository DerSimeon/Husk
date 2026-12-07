package lol.simeon.husk.protocol

import lol.simeon.husk.protocol.packet.RegistryDataPacket
import lol.simeon.husk.protocol.packet.UpdateTagsPacket
import net.kyori.adventure.nbt.CompoundBinaryTag

/** The CONFIGURATION-phase registry data + tags to send a client, prebuilt for its protocol. */
class PreparedRegistry(
    /** The raw captured codec: embedded in Join Game (1.16–1.20.1) or sent whole (1.20.2–1.20.4). */
    val codec: CompoundBinaryTag,
    val registryData: List<RegistryDataPacket>,
    val tags: UpdateTagsPacket,
) {
    private val dimensionEntries =
        registryData.firstOrNull { it.registryId == "minecraft:dimension_type" }?.entries.orEmpty()

    /** dimension_type entry id -> its registry index, for the Join Game SpawnInfo. */
    val dimensionIndex: Map<String, Int> =
        dimensionEntries.withIndex().associate { (i, e) -> e.key to i }

    /** dimension_type entry id -> its section count (height / 16), for empty-chunk sizing. */
    val dimensionSections: Map<String, Int> =
        dimensionEntries.associate { it.key to ((it.data?.getInt("height") ?: 256) / 16) }
}
