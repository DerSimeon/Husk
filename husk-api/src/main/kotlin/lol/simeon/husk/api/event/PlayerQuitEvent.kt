package lol.simeon.husk.api.event

import lol.simeon.husk.api.player.Player

/** [player]'s connection closed and it is no longer registered. Sends to it are no-ops. */
class PlayerQuitEvent(val player: Player) : Event
