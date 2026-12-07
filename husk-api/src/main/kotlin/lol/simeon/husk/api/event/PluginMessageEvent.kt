package lol.simeon.husk.api.event

import lol.simeon.husk.api.player.Player

/**
 * A serverbound custom payload in PLAY, from the client or from a proxy in front of it (the
 * two can't be told apart on the wire). [channel] is as sent: a legacy name before 1.13, a
 * namespaced key from 1.13.
 */
class PluginMessageEvent(val player: Player, val channel: String, val data: ByteArray) : Event
