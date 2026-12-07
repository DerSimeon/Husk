package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ServerboundPacket

/** Serverbound Plugin Message (PLAY). [channel] as sent: legacy name before 1.13, identifier after. */
class ServerboundPluginMessagePacket(val channel: String, val data: ByteArray) : ServerboundPacket
