package lol.simeon.husk.net

/**
 * Where a connection is in the login and configuration exchange; each of their packets is
 * accepted in one step only.
 */
internal enum class LoginStep {
    /** Waiting for Login Start. */
    START,

    /** Asked the proxy for forwarding data; waiting for its Login Plugin Response. */
    FORWARDING,

    /** Roots are deciding on the login (PlayerLoginEvent); nothing is accepted meanwhile. */
    VERIFYING,

    /** Login Success sent; a 1.20.2+ client answers with Login Acknowledged. */
    SUCCESS_SENT,

    /** Configuration on 1.20.5+: Select Known Packs sent; waiting for the client's packs. */
    KNOWN_PACKS_SENT,

    /** Registries and Finish Configuration sent; waiting for the client's ack. */
    CONFIGURATION_SENT,

    /** In PLAY, or refused. */
    DONE,
}
