package lol.simeon.husk.api.player

/** One game profile property; [signature] is null when unsigned. */
data class ProfileProperty(val name: String, val value: String, val signature: String? = null)
