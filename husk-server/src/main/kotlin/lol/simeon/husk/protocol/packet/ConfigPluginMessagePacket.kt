package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.NamespacedKey
import lol.simeon.mycelium.Version

class ConfigPluginMessagePacket(val channel: NamespacedKey, val data: ByteArray) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.writeNamespacedKey(channel)
        buf.buf.writeBytes(data)
    }
}
