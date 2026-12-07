package lol.simeon.husk.protocol

import io.netty.buffer.ByteBufOutputStream
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer
import java.io.DataOutputStream

/**
 * [ByteMessage.writeComponent] that also handles plain text on 1.20.3+. Adventure serializes an
 * unstyled text component as a bare JSON string, and mycelium 1.0.3 casts the NBT root to a
 * compound, so it throws. Network NBT allows a string root: tag id 8, then modified UTF-8.
 *
 * ponytail: drop once mycelium writes non-compound component roots itself.
 */
fun ByteMessage.writeComponentSafe(value: Component, version: Version) {
    val tree = GsonComponentSerializer.gson().serializeToTree(value)
    if (!version.isAtLeast(Version.MINECRAFT_1_20_3) || !tree.isJsonPrimitive) return writeComponent(value, version)
    buf.writeByte(STRING_TAG)
    DataOutputStream(ByteBufOutputStream(buf)).writeUTF(tree.asString)
}

private const val STRING_TAG = 8
