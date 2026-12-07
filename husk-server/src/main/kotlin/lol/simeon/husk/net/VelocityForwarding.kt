package lol.simeon.husk.net

import io.netty.buffer.Unpooled
import lol.simeon.husk.api.player.ProfileProperty
import lol.simeon.husk.player.Identity
import lol.simeon.mycelium.ByteMessage
import java.net.InetAddress
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Velocity "modern" player-info forwarding: the server sends a login plugin request on
 * [CHANNEL]; the proxy answers with `HMAC-SHA256(secret, payload) ++ payload`, where the payload
 * carries the real address, UUID, name and profile properties. Only the signed payload is trusted.
 */
object VelocityForwarding {
    const val CHANNEL = "velocity:player_info"

    /** Forwarding version asked for: 1 = the original format (address, UUID, name, properties). */
    const val REQUEST_VERSION: Byte = 1

    private const val SIGNATURE_LENGTH = 32
    private const val HMAC = "HmacSHA256"

    /**
     * Returns the player the proxy vouches for (real IP, UUID, name, properties such as the skin),
     * or null if the signature is wrong or the payload is malformed.
     */
    fun verify(secret: String, data: ByteArray): Identity? {
        val body = if (data.size > SIGNATURE_LENGTH) data.copyOfRange(SIGNATURE_LENGTH, data.size) else return null
        val mac = Mac.getInstance(HMAC).apply { init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), HMAC)) }
        val signed = MessageDigest.isEqual(mac.doFinal(body), data.copyOfRange(0, SIGNATURE_LENGTH))
        return if (signed) runCatching { parse(body) }.getOrNull() else null
    }

    private fun parse(body: ByteArray): Identity {
        val buf = ByteMessage(Unpooled.wrappedBuffer(body))
        buf.readVarInt() // forwarding version
        // Velocity sends an IP literal; ofLiteral never does a DNS lookup and rejects anything else.
        val address = InetAddress.ofLiteral(buf.readString(Short.MAX_VALUE.toInt()))
        val uuid = buf.readUUID()
        val name = buf.readString(16)
        val properties = buf.readList {
            ProfileProperty(buf.readString(), buf.readString(), buf.readOptional { buf.readString() })
        }
        return Identity(uuid, name, address, properties)
    }
}
