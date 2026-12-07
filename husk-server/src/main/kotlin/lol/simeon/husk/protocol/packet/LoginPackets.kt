package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.PacketMapping
import lol.simeon.husk.protocol.StateRegistry
import lol.simeon.husk.protocol.clientbound
import lol.simeon.mycelium.Version

object LoginPackets {
    fun register(reg: StateRegistry) {
        // clientbound login ids are stable across the range
        reg.clientbound<LoginDisconnectPacket>("disconnect", PacketMapping.of(Version.MINECRAFT_1_8 to 0x00))
        reg.clientbound<LoginSuccessPacket>("success", PacketMapping.of(Version.MINECRAFT_1_8 to 0x02))
        reg.clientbound<SetCompressionPacket>("compress", PacketMapping.of(Version.MINECRAFT_1_8 to 0x03))
        reg.clientbound<LoginPluginRequestPacket>("login_plugin_request", PacketMapping.ofProtocol(393 to 0x04))

        reg.serverbound("login_start", PacketMapping.of(Version.MINECRAFT_1_8 to 0x00)) { buf, version ->
            val name = buf.readString(16)
            val uuid = when {
                version.isAtLeast(Version.MINECRAFT_1_20_2) -> buf.readUUID()
                version.isAtLeast(Version.MINECRAFT_1_19_3) -> buf.readOptional { buf.readUUID() }
                version.isAtLeast(Version.MINECRAFT_1_19) -> {
                    // 1.19–1.19.2: optional chat-signing key (timestamp, public key, signature) — skipped.
                    if (buf.readBoolean()) {
                        buf.buf.skipBytes(Long.SIZE_BYTES)
                        repeat(2) { buf.buf.skipBytes(buf.readVarInt()) }
                    }
                    if (version.isAtLeast(Version.MINECRAFT_1_19_1)) buf.readOptional { buf.readUUID() } else null
                }
                else -> null // pre-1.19: name only
            }
            LoginStartPacket(name, uuid)
        }
        reg.serverbound("login_plugin_response", PacketMapping.ofProtocol(393 to 0x02)) { buf, _ ->
            val id = buf.readVarInt()
            val ok = buf.readBoolean()
            val data = ByteArray(buf.buf.readableBytes()).also { buf.buf.readBytes(it) }
            LoginPluginResponsePacket(id, ok, data)
        }
        reg.serverbound("login_acknowledged", PacketMapping.of(Version.MINECRAFT_1_20_2 to 0x03)) { _, _ ->
            LoginAcknowledgedPacket()
        }
    }
}
