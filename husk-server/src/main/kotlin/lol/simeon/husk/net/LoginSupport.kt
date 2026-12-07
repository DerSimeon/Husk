package lol.simeon.husk.net

import io.netty.channel.ChannelHandlerContext
import lol.simeon.husk.protocol.packet.LoginDisconnectPacket
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer
import lol.simeon.husk.player.Identity
import java.net.InetSocketAddress
import java.util.UUID

/** Offline-mode UUID: name-based, matching the vanilla `OfflinePlayer:<name>` scheme. */
internal fun offlineUuid(name: String): UUID =
    UUID.nameUUIDFromBytes("OfflinePlayer:$name".toByteArray(Charsets.UTF_8))

/** Escapes [s] for use inside a JSON string literal. */
internal fun escape(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")

/** The forwarded client IP when Velocity vouched for one, else the socket peer. */
internal fun remoteAddress(ctx: ChannelHandlerContext, identity: Identity): InetSocketAddress {
    val socket = ctx.channel().remoteAddress() as? InetSocketAddress
    return when {
        identity.address != null -> InetSocketAddress(identity.address, socket?.port ?: 0)
        socket != null -> socket
        else -> InetSocketAddress.createUnresolved("unknown", 0) // non-IP transport (tests)
    }
}

/** Kicks the player during login with a plain-text reason, then closes the connection. */
internal fun ChannelHandlerContext.disconnectLogin(message: String) = disconnectLogin(Component.text(message))

/** Kicks the player during login with [reason], then closes the connection. */
internal fun ChannelHandlerContext.disconnectLogin(reason: Component) {
    val json = GsonComponentSerializer.gson().serialize(reason)
    writeAndFlush(LoginDisconnectPacket(json)).addListener { close() }
}
