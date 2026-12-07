package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

/**
 * Select Known Packs (1.20.5+): offers packs the client may have built in. For registry entries
 * from a pack the client confirms, Registry Data can omit the entry's data and the client loads its
 * own copy — so registry *contents* never need to match the client's version exactly.
 */
class SelectKnownPacksPacket(val packs: List<KnownPack>) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) = buf.writeList(packs) {
        buf.writeString(it.namespace)
        buf.writeString(it.id)
        buf.writeString(it.version)
    }
}
