package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

/** Clear Titles (1.17+): hides the title; [reset] also forgets subtitle and times. */
class ClearTitlesPacket(val reset: Boolean) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) = buf.writeBoolean(reset).let {}
}
