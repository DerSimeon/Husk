package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.PacketMapping
import lol.simeon.husk.protocol.StateRegistry
import lol.simeon.husk.protocol.clientbound
import lol.simeon.mycelium.Version

object StatusPackets {
    fun register(reg: StateRegistry) {
        // status ids are 0x00 / 0x01 across the whole range
        reg.serverbound("ping_start", PacketMapping.of(Version.MINECRAFT_1_8 to 0x00)) { _, _ -> StatusRequestPacket() }
        reg.serverbound("ping", PacketMapping.of(Version.MINECRAFT_1_8 to 0x01)) { buf, _ ->
            PingRequestPacket(buf.buf.readLong())
        }
        reg.clientbound<StatusResponsePacket>("server_info", PacketMapping.of(Version.MINECRAFT_1_8 to 0x00))
        reg.clientbound<PongResponsePacket>("ping", PacketMapping.of(Version.MINECRAFT_1_8 to 0x01))
    }
}
