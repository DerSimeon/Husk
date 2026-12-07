package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.nbt.BinaryTagTypes
import net.kyori.adventure.nbt.CompoundBinaryTag

/**
 * Join Game / Login (play). Three eras:
 *  - 1.8–1.15: numeric dimension (-1/0/1), no registries.
 *  - 1.16–1.20.1: the whole registry [codec] is embedded here (1.16.2–1.18.2 also embed the
 *    dimension type's element; 1.16 and 1.19+ name it instead).
 *  - 1.20.2+: registries went to CONFIGURATION; the dimension type is named (1.20.2–1.20.4) or
 *    indexed by [dimensionId] (1.20.5+).
 * [dimensionName] is the dimension_type key (also used as the world name). [codec] is the captured
 * registry codec for the client's protocol; required only for 1.16–1.20.1.
 */
class JoinGamePacket(
    val entityId: Int,
    val dimensionId: Int,
    val dimensionName: String,
    val gamemode: Int,
    val viewDistance: Int = 10,
    val codec: CompoundBinaryTag? = null,
) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) = encode(buf, version, version.protocol)

    override fun encode(buf: ByteMessage, version: Version, protocol: Int) = when {
        version.isAtLeast(Version.MINECRAFT_1_20_2) -> encodeConfigured(buf, version)
        version.isAtLeast(Version.MINECRAFT_1_16) -> encodeWithCodec(buf, version)
        else -> encodeLegacy(buf, version, protocol)
    }

    private fun encodeLegacy(buf: ByteMessage, version: Version, protocol: Int) {
        buf.buf.writeInt(entityId)
        buf.buf.writeByte(gamemode)
        val dimension = when (dimensionName) {
            "minecraft:the_nether" -> -1
            "minecraft:the_end" -> 1
            else -> 0
        }
        // Dimension widened from i8 to i32 in 1.9.1 (protocol 108) — finer than the Version enum.
        if (protocol >= PROTOCOL_1_9_1) buf.buf.writeInt(dimension) else buf.buf.writeByte(dimension)
        if (!version.isAtLeast(Version.MINECRAFT_1_14)) buf.buf.writeByte(0) // difficulty: peaceful
        if (version.isAtLeast(Version.MINECRAFT_1_15)) buf.buf.writeLong(0L) // hashed seed
        buf.buf.writeByte(MAX_PLAYERS)
        buf.writeString("default") // level type
        if (version.isAtLeast(Version.MINECRAFT_1_14)) buf.writeVarInt(viewDistance)
        buf.writeBoolean(false) // reduced debug info
        if (version.isAtLeast(Version.MINECRAFT_1_15)) buf.writeBoolean(true) // enable respawn screen
    }

    private fun encodeWithCodec(buf: ByteMessage, version: Version) {
        val codec = requireNotNull(codec) { "JoinGamePacket needs the registry codec on $version" }
        buf.buf.writeInt(entityId)
        if (version.isAtLeast(Version.MINECRAFT_1_16_2)) buf.writeBoolean(false) // isHardcore
        buf.buf.writeByte(gamemode)
        buf.buf.writeByte(0xFF) // previous gamemode = -1 (none)
        buf.writeList(listOf(dimensionName)) { buf.writeString(it) } // world names
        buf.writeCompoundTag(codec, version)
        if (version.isAtLeast(Version.MINECRAFT_1_16_2) && !version.isAtLeast(Version.MINECRAFT_1_19)) {
            buf.writeCompoundTag(dimensionElement(codec), version) // 1.16.2–1.18.2: the type itself
        } else {
            buf.writeString(dimensionName) // 1.16–1.16.1 and 1.19+: the type's key
        }
        buf.writeString(dimensionName) // world name
        buf.buf.writeLong(0L) // hashed seed
        if (version.isAtLeast(Version.MINECRAFT_1_16_2)) {
            buf.writeVarInt(MAX_PLAYERS)
        } else {
            buf.buf.writeByte(MAX_PLAYERS)
        }
        buf.writeVarInt(viewDistance)
        if (version.isAtLeast(Version.MINECRAFT_1_18)) buf.writeVarInt(viewDistance) // simulation distance
        buf.writeBoolean(false) // reduced debug info
        buf.writeBoolean(true) // enable respawn screen
        buf.writeBoolean(false) // is debug
        buf.writeBoolean(false) // is flat
        if (version.isAtLeast(Version.MINECRAFT_1_19)) buf.writeBoolean(false) // no death location
        if (version.isAtLeast(Version.MINECRAFT_1_20)) buf.writeVarInt(0) // portal cooldown
    }

    private fun encodeConfigured(buf: ByteMessage, version: Version) {
        buf.buf.writeInt(entityId)
        buf.writeBoolean(false) // isHardcore
        buf.writeList(listOf(dimensionName)) { buf.writeString(it) } // world names
        buf.writeVarInt(MAX_PLAYERS) // max players (client ignores)
        buf.writeVarInt(viewDistance)
        buf.writeVarInt(viewDistance) // simulation distance
        buf.writeBoolean(false) // reduced debug info
        buf.writeBoolean(true) // enable respawn screen
        buf.writeBoolean(false) // do limited crafting
        // SpawnInfo
        if (version.isAtLeast(Version.MINECRAFT_1_20_5)) {
            buf.writeVarInt(dimensionId)
        } else {
            buf.writeString(dimensionName)
        }
        buf.writeString(dimensionName)
        buf.buf.writeLong(0L) // hashed seed
        if (version.isAtLeast(Version.MINECRAFT_26_3)) {
            buf.writeVarInt(gamemode)
            buf.writeVarInt(0) // previous gamemode: optional VarInt, 0 = none (else id + 1)
        } else {
            buf.buf.writeByte(gamemode) // gamemode (i8)
            buf.buf.writeByte(0xFF) // previous gamemode = -1 (none)
        }
        buf.writeBoolean(false) // is debug
        buf.writeBoolean(false) // is flat
        buf.writeBoolean(false) // no death location
        buf.writeVarInt(0) // portal cooldown
        if (version.isAtLeast(Version.MINECRAFT_1_21_2)) buf.writeVarInt(63) // sea level (1.21.2+)
        if (version.isAtLeast(Version.MINECRAFT_26_2)) buf.writeBoolean(false) // online mode (26.2+); offline
        if (version.isAtLeast(Version.MINECRAFT_1_20_5)) buf.writeBoolean(false) // enforces secure chat
    }

    /** The dimension_type registry element for [dimensionName] (first entry if it isn't listed). */
    private fun dimensionElement(codec: CompoundBinaryTag): CompoundBinaryTag {
        val entries = codec.getCompound("minecraft:dimension_type").getList("value", BinaryTagTypes.COMPOUND)
            .map { it as CompoundBinaryTag }
        val entry = entries.firstOrNull { it.getString("name") == dimensionName } ?: entries.first()
        return entry.getCompound("element")
    }

    private companion object {
        const val MAX_PLAYERS = 20
        const val PROTOCOL_1_9_1 = 108
    }
}
