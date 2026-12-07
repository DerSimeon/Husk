package lol.simeon.husk.protocol

import com.google.gson.JsonElement
import com.google.gson.JsonPrimitive
import io.netty.buffer.ByteBufOutputStream
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.nbt.BinaryTag
import net.kyori.adventure.nbt.ByteBinaryTag
import net.kyori.adventure.nbt.CompoundBinaryTag
import net.kyori.adventure.nbt.DoubleBinaryTag
import net.kyori.adventure.nbt.IntBinaryTag
import net.kyori.adventure.nbt.ListBinaryTag
import net.kyori.adventure.nbt.StringBinaryTag
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer
import java.io.DataOutputStream
import kotlin.math.floor

/**
 * [ByteMessage.writeComponent] that works for every component on 1.20.3+, where components are
 * NBT. mycelium 1.0.3 converts Adventure's JSON tree to NBT as-is, which breaks twice:
 *  - an unstyled text component serializes as a bare string, but mycelium casts the root to a
 *    compound; network NBT allows a string root (tag id 8, then modified UTF-8), so write that;
 *  - unstyled children serialize as bare strings next to styled (object) children, and an NBT
 *    list can't mix types; such strings become `{"text": ...}`, which means the same thing.
 *
 * ponytail: drop once mycelium writes these shapes itself.
 */
fun ByteMessage.writeComponentSafe(value: Component, version: Version) {
    if (!version.isAtLeast(Version.MINECRAFT_1_20_3)) return writeComponent(value, version)
    when (val tag = toTag(GsonComponentSerializer.gson().serializeToTree(value))) {
        is CompoundBinaryTag -> writeCompoundTag(tag, version)
        is StringBinaryTag -> {
            buf.writeByte(STRING_TAG)
            DataOutputStream(ByteBufOutputStream(buf)).writeUTF(tag.value())
        }
        else -> error("component root is ${tag.type()}") // gson never emits a bare number/bool root
    }
}

private fun toTag(element: JsonElement): BinaryTag = when {
    element.isJsonObject -> CompoundBinaryTag.builder().apply {
        element.asJsonObject.entrySet().forEach { (key, value) -> put(key, toTag(value)) }
    }.build()
    element.isJsonArray -> {
        val items = element.asJsonArray.map(::toTag)
        val mixed = items.map { it.type() }.distinct().size > 1
        ListBinaryTag.from(if (mixed) items.map(::asCompound) else items)
    }
    element.isJsonPrimitive -> primitive(element.asJsonPrimitive)
    else -> error("JSON null in a component")
}

/** A list entry as a component compound: non-compounds become `{"text": "<value>"}`. */
private fun asCompound(tag: BinaryTag): BinaryTag = when (tag) {
    is CompoundBinaryTag -> tag
    is StringBinaryTag -> CompoundBinaryTag.builder().putString("text", tag.value()).build()
    else -> CompoundBinaryTag.builder().putString("text", tagText(tag)).build()
}

private fun tagText(tag: BinaryTag): String = when (tag) {
    is IntBinaryTag -> tag.value().toString()
    is DoubleBinaryTag -> tag.value().toString()
    is ByteBinaryTag -> (tag.value() != 0.toByte()).toString()
    else -> tag.toString()
}

private fun primitive(p: JsonPrimitive): BinaryTag = when {
    p.isBoolean -> ByteBinaryTag.byteBinaryTag(if (p.asBoolean) 1 else 0)
    p.isNumber -> {
        val n = p.asDouble
        if (n == floor(n) && !n.isInfinite() && n in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble()) {
            IntBinaryTag.intBinaryTag(n.toInt())
        } else {
            DoubleBinaryTag.doubleBinaryTag(n)
        }
    }
    else -> StringBinaryTag.stringBinaryTag(p.asString)
}

private const val STRING_TAG = 8
