package lol.simeon.husk.protocol.packet

import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.husk.protocol.writeComponentSafe
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.text.Component

/**
 * Title (1.8–1.16.5): one packet with an action. 1.11 inserted "action bar" at 2, shifting the
 * later actions up by one; [Action.ordinal] is the 1.11+ id. [text] for TITLE/SUBTITLE, the three
 * tick counts for TIMES.
 */
class LegacyTitlePacket(
    val action: Action,
    val text: Component? = null,
    val times: IntArray? = null,
) : ClientboundPacket {
    enum class Action { TITLE, SUBTITLE, ACTION_BAR, TIMES, CLEAR, RESET }

    override fun encode(buf: ByteMessage, version: Version) {
        val shifted = action.ordinal > Action.ACTION_BAR.ordinal && !version.isAtLeast(Version.MINECRAFT_1_11)
        buf.writeVarInt(if (shifted) action.ordinal - 1 else action.ordinal)
        when (action) {
            Action.TITLE, Action.SUBTITLE, Action.ACTION_BAR -> buf.writeComponentSafe(requireNotNull(text), version)
            Action.TIMES -> requireNotNull(times).forEach { buf.buf.writeInt(it) }
            Action.CLEAR, Action.RESET -> Unit
        }
    }
}
