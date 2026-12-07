package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ServerboundPacket
import java.util.UUID

class LoginStartPacket(val username: String, val uuid: UUID?) : ServerboundPacket
