package lol.simeon.husk.protocol.packet

import lol.simeon.husk.api.player.ProfileProperty
import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import java.util.UUID

class LoginSuccessPacket(
    val uuid: UUID,
    val username: String,
    val properties: List<ProfileProperty> = emptyList(),
) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        if (version.isAtLeast(Version.MINECRAFT_1_16)) {
            buf.writeUUID(uuid)
        } else {
            buf.writeString(uuid.toString()) // 1.8–1.15 sent the UUID as a string
        }
        buf.writeString(username)
        if (version.isAtLeast(Version.MINECRAFT_1_19)) {
            buf.writeProperties(properties) // before 1.19 properties only travel in Player Info
        }
        // "strict error handling" boolean existed only 1.20.5 (766) .. 1.21 (767); removed in 1.21.2.
        if (version.isAtLeast(Version.MINECRAFT_1_20_5) && !version.isAtLeast(Version.MINECRAFT_1_21_2)) {
            buf.buf.writeBoolean(false)
        }
        // 26.2 (proto 776) appended a session-id UUID after the game profile. Offline mode has no
        // real session, so reuse the profile UUID — the client doesn't validate it here.
        if (version.isAtLeast(Version.MINECRAFT_26_2)) {
            buf.writeUUID(uuid)
        }
    }
}
