package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version

/**
 * Plugin Message (custom_payload). [channel] goes out as given: build it with [channelFor] so it
 * is valid for the client's version, since an invalid identifier disconnects 1.13+ clients.
 */
class PluginMessagePacket(val channel: String, val data: ByteArray) : ClientboundPacket {
    override fun encode(buf: ByteMessage, version: Version) {
        buf.writeString(channel)
        buf.buf.writeBytes(data)
    }

    companion object {
        const val MAX_LEGACY_CHANNEL = 20
        const val MAX_DATA = 1_048_576
        private val IDENTIFIER = Regex("[a-z0-9_.-]+:[a-z0-9_./-]+")

        /**
         * Validates [channel] for [version]: before 1.13 any name up to 20 chars; from 1.13 a
         * namespaced key (a bare path gets `minecraft:`). Also checks the 1 MiB payload cap.
         * @return the channel as it goes on the wire.
         */
        fun channelFor(channel: String, data: ByteArray, version: Version): String {
            require(data.size <= MAX_DATA) { "Plugin message data is ${data.size} bytes; max is $MAX_DATA" }
            require(channel.isNotEmpty()) { "Plugin message channel is empty" }
            if (!version.isAtLeast(Version.MINECRAFT_1_13)) {
                require(channel.length <= MAX_LEGACY_CHANNEL) {
                    "Channel '$channel' is longer than $MAX_LEGACY_CHANNEL chars, the limit before 1.13"
                }
                return channel
            }
            val key = if (':' in channel) channel else "minecraft:$channel"
            require(IDENTIFIER.matches(key)) {
                "Channel '$channel' is not a valid namespaced key for $version " +
                    "(e.g. use bungeecord:main, not BungeeCord)"
            }
            return key
        }
    }
}
