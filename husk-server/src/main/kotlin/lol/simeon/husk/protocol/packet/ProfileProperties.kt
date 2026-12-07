package lol.simeon.husk.protocol.packet

import lol.simeon.husk.api.player.ProfileProperty
import lol.simeon.mycelium.ByteMessage

/** Game profile properties: count, then name, value and optional signature each. */
fun ByteMessage.writeProperties(properties: List<ProfileProperty>) = writeList(properties) {
    writeString(it.name)
    writeString(it.value)
    writeOptional(it.signature) { signature -> writeString(signature) }
}
