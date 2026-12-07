package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ServerboundPacket

/** Answer to a [LoginPluginRequestPacket]. [data] is the rest of the packet, empty when not [successful]. */
class LoginPluginResponsePacket(val messageId: Int, val successful: Boolean, val data: ByteArray) : ServerboundPacket
