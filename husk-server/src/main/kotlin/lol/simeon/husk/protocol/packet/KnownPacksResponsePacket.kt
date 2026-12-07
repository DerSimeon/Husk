package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ServerboundPacket

/** The client's reply to [SelectKnownPacksPacket]: the offered packs it actually has. */
class KnownPacksResponsePacket(val packs: List<KnownPack>) : ServerboundPacket
