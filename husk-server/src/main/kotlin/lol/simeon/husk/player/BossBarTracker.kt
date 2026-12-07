package lol.simeon.husk.player

import lol.simeon.husk.protocol.packet.BossBarPacket
import lol.simeon.mycelium.Version
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.Component
import java.util.UUID

/**
 * The boss bars one player sees (1.9+; 1.8 has no boss bar packet, so it does nothing there).
 * Each shown bar gets a wire UUID, and a listener pushes later changes to the client.
 */
internal class BossBarTracker(private val player: PlayerImpl) : BossBar.Listener {
    // Guarded by `this`: show, hide, clear and the listener's updates take the lock, so a bar's
    // packets are queued Add → updates → Remove even when the bar changes on another thread.
    private val shown = HashMap<BossBar, UUID>()
    private var closed = false

    private val supported get() = player.protocolVersion.isAtLeast(Version.MINECRAFT_1_9)

    @Synchronized
    fun show(bar: BossBar) {
        if (!supported || closed || bar in shown) return
        val id = UUID.randomUUID()
        shown[bar] = id
        bar.addListener(this) // changes from here on wait for the lock, so they follow the Add
        val add = BossBarPacket.Add(bar.name(), bar.progress(), bar.color().ordinal, bar.overlay().ordinal, flags(bar))
        player.send(BossBarPacket(id, add))
    }

    @Synchronized
    fun hide(bar: BossBar) {
        bar.removeListener(this)
        val id = shown.remove(bar) ?: return
        player.send(BossBarPacket(id, BossBarPacket.Remove))
    }

    /** The player left: stop listening, and ignore any later [show] so no listener leaks. */
    @Synchronized
    fun clear() {
        closed = true
        shown.keys.forEach { it.removeListener(this) }
        shown.clear()
    }

    @Synchronized
    private fun update(bar: BossBar, action: BossBarPacket.Action) {
        shown[bar]?.let { player.send(BossBarPacket(it, action)) }
    }

    override fun bossBarNameChanged(bar: BossBar, oldName: Component, newName: Component) =
        update(bar, BossBarPacket.UpdateTitle(newName))

    override fun bossBarProgressChanged(bar: BossBar, oldProgress: Float, newProgress: Float) =
        update(bar, BossBarPacket.UpdateHealth(newProgress))

    override fun bossBarColorChanged(bar: BossBar, oldColor: BossBar.Color, newColor: BossBar.Color) =
        update(bar, BossBarPacket.UpdateStyle(newColor.ordinal, bar.overlay().ordinal))

    override fun bossBarOverlayChanged(bar: BossBar, oldOverlay: BossBar.Overlay, newOverlay: BossBar.Overlay) =
        update(bar, BossBarPacket.UpdateStyle(bar.color().ordinal, newOverlay.ordinal))

    override fun bossBarFlagsChanged(bar: BossBar, flagsAdded: Set<BossBar.Flag>, flagsRemoved: Set<BossBar.Flag>) =
        update(bar, BossBarPacket.UpdateFlags(flags(bar)))

    /** Vanilla bits: darken screen 1, boss music 2, fog 4 (Adventure's [BossBar.Flag] order). */
    private fun flags(bar: BossBar): Int = bar.flags().sumOf { 1 shl it.ordinal }
}
