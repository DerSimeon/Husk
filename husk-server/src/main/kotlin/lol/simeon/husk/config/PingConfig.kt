package lol.simeon.husk.config

/** Server-list ping settings. [protocol] of -1 echoes the client's own protocol. */
data class PingConfig(
    val versionName: String,
    val protocol: Int,
    val description: String,
)
