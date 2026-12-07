package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.NamespacedKey
import lol.simeon.mycelium.Version

class PluginMessagePacket(val channel: NamespacedKey, val data: ByteArray) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        // Channel is a NamespacedKey (identifier) since 1.13; a plain string before (TODO).
        buf.writeNamespacedKey(channel)
        buf.buf.writeBytes(data)
    }
}
