package lol.simeon.husk.api.event

import lol.simeon.husk.api.player.Player

/** [player] is in PLAY, registered on the server, and can receive packets. */
class PlayerJoinEvent(val player: Player) : Event
