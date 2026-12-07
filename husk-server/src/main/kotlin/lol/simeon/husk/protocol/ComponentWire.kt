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
import net.kyori.adventure.text.serializer.json.JSONOptions
import net.kyori.adventure.text.serializer.json.legacyimpl.NBTLegacyHoverEventSerializer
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
 * Older versions get the JSON string, in the shape [componentJson] picks for them.
 *
 * ponytail: drop once mycelium writes these shapes itself.
 */
fun ByteMessage.writeComponentSafe(value: Component, version: Version) {
    if (!version.isAtLeast(Version.MINECRAFT_1_20_3)) return writeString(componentJson(version).serialize(value))
    when (val tag = toTag(componentJson(version).serializeToTree(value))) {
        is CompoundBinaryTag -> writeCompoundTag(tag, version)
        is StringBinaryTag -> {
            buf.writeByte(STRING_TAG)
            DataOutputStream(ByteBufOutputStream(buf)).writeUTF(tag.value())
        }
        else -> error("component root is ${tag.type()}") // gson never emits a bare number/bool root
    }
}

/**
 * Adventure's JSON for [version]'s client. The shape changed over time (RGB colours from 1.16,
 * `click_event`/`hover_event` instead of `clickEvent`/`hoverEvent` from 1.21.5, ...), and a
 * client drops what it doesn't understand, so the default (newest) shape would lose click and
 * hover on older clients.
 */
fun componentJson(version: Version): GsonComponentSerializer =
    BY_VERSION.firstOrNull { version.isAtLeast(it.first) }?.second ?: OLDEST

/** First version of each JSON shape Adventure knows, newest first, with its data version. */
private val BY_VERSION = listOf(
    Version.MINECRAFT_1_21_6 to 4422,
    Version.MINECRAFT_1_21_5 to 4298,
    Version.MINECRAFT_1_21_4 to 4174,
    Version.MINECRAFT_1_20_5 to 3819,
    Version.MINECRAFT_1_20_3 to 3679,
    Version.MINECRAFT_1_16 to 2526,
).map { (version, dataVersion) -> version to serializerAt(dataVersion) }

// Pre-1.16 hovers carry item/entity as SNBT in a "value" field; without this they'd be null.
private val OLDEST = serializerAt(0) { legacyHoverEventSerializer(NBTLegacyHoverEventSerializer.get()) }

private fun serializerAt(dataVersion: Int, extra: GsonComponentSerializer.Builder.() -> Unit = {}) =
    GsonComponentSerializer.builder().options(JSONOptions.byDataVersion().at(dataVersion)).apply(extra).build()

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
