package lol.simeon.husk.config

/**
 * Player-info forwarding. [velocityModern] makes Husk complete Velocity's modern forwarding
 * handshake with [secret] and take the player's name and UUID from it, instead of trusting
 * the Login Start packet. Required when the proxy runs `player-info-forwarding-mode = "modern"`.
 */
data class ForwardingConfig(
    val velocityModern: Boolean,
    val secret: String,
)
