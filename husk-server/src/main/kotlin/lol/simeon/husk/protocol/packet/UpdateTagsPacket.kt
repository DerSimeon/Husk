package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

/**
 * Update Tags (1.20.5+ configuration form): per registry, a set of tags mapping a tag id to the
 * registry entry indices it covers. The client validates its built-in tag references against this.
 */
class UpdateTagsPacket(val registries: List<TagRegistry>) : ClientboundPacket {
    class TagRegistry(val registryId: String, val tags: List<Tag>)
    class Tag(val name: String, val entryIds: IntArray)

    override fun encode(buf: ByteMessage, version: Version) {
        buf.writeList(registries) { registry ->
            buf.writeString(registry.registryId)
            buf.writeList(registry.tags) { tag ->
                buf.writeString(tag.name)
                buf.writeVarInt(tag.entryIds.size)
                for (id in tag.entryIds) buf.writeVarInt(id)
            }
        }
    }
}
