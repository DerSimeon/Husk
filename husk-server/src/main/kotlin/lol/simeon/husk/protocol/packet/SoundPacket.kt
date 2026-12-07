package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.sound.Sound

/**
 * Plays [sound] at a fixed position. One class over two wire packets: Named Sound Effect up to
 * 1.19.2 and Sound Effect (with an inline sound event) from 1.19.3. Per version:
 *  - 1.8: bare name (namespace dropped), no category, pitch as u8 (×63), no seed.
 *  - 1.9: category added. 1.10: pitch becomes f32. 1.19: random seed appended.
 *  - 1.19.3+: inline holder (id 0, name, no fixed range). The `ui` category exists from 1.21.6;
 *    older clients get `master` instead.
 * Positions are block coordinates, sent as fixed-point ×8 ints.
 */
class SoundPacket(val sound: Sound, val x: Double, val y: Double, val z: Double, val seed: Long) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        if (version.isAtLeast(Version.MINECRAFT_1_19_3)) {
            buf.writeVarInt(0) // inline sound event
            buf.writeString(sound.name().asString())
            buf.writeBoolean(false) // no fixed range
        } else {
            val key = sound.name()
            buf.writeString(if (version.isAtLeast(Version.MINECRAFT_1_9)) key.asString() else key.value())
        }
        if (version.isAtLeast(Version.MINECRAFT_1_9)) buf.writeVarInt(category(version))
        buf.buf.writeInt((x * FIXED_POINT).toInt())
        buf.buf.writeInt((y * FIXED_POINT).toInt())
        buf.buf.writeInt((z * FIXED_POINT).toInt())
        buf.buf.writeFloat(sound.volume())
        if (version.isAtLeast(Version.MINECRAFT_1_10)) {
            buf.buf.writeFloat(sound.pitch())
        } else {
            buf.buf.writeByte((sound.pitch() * LEGACY_PITCH).toInt().coerceIn(0, 255))
        }
        if (version.isAtLeast(Version.MINECRAFT_1_19)) buf.buf.writeLong(seed)
    }

    private fun category(version: Version): Int {
        val uiMissing = sound.source() == Sound.Source.UI && !version.isAtLeast(Version.MINECRAFT_1_21_6)
        return if (uiMissing) 0 else sound.source().ordinal
    }

    private companion object {
        const val FIXED_POINT = 8.0
        const val LEGACY_PITCH = 63f
    }
}
