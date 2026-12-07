package lol.simeon.husk.protocol

import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

/** Builds a [ServerboundPacket] from the buffer for a given protocol version. */
fun interface PacketDecoder {
    fun decode(buf: ByteMessage, version: Version): ServerboundPacket
}
