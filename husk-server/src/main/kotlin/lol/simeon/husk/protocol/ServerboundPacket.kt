package lol.simeon.husk.protocol

/** A packet the server receives. Decoding is done by a registered [PacketDecoder]. */
interface ServerboundPacket : Packet
