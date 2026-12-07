package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ServerboundPacket

/** First packet a client sends. `nextState`: 1 = status, 2 = login, 3 = transfer (1.20.5+). */
class HandshakePacket(
    val protocolVersion: Int,
    val serverAddress: String,
    val serverPort: Int,
    val nextState: Int,
) : ServerboundPacket
