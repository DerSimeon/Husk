package lol.simeon.husk.player

import lol.simeon.husk.protocol.packet.BossBarPacket
import lol.simeon.mycelium.Version
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.Component
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The boss bars one player sees (1.9+; 1.8 has no boss bar packet, so it does nothing there).
 * Each shown bar gets a wire UUID, and a listener pushes later changes to the client.
 */
internal class BossBarTracker(private val player: PlayerImpl) : BossBar.Listener {
    private val shown = ConcurrentHashMap<BossBar, UUID>()

    private val supported get() = player.protocolVersion.isAtLeast(Version.MINECRAFT_1_9)

    fun show(bar: BossBar) {
        if (!supported || !player.isOnline) return
        val id = UUID.randomUUID()
        if (shown.putIfAbsent(bar, id) != null) return
        bar.addListener(this)
        val add = BossBarPacket.Add(bar.name(), bar.progress(), bar.color().ordinal, bar.overlay().ordinal, flags(bar))
        player.send(BossBarPacket(id, add))
    }

    fun hide(bar: BossBar) {
        val id = shown.remove(bar) ?: return
        bar.removeListener(this)
        player.send(BossBarPacket(id, BossBarPacket.Remove))
    }

    fun clear() {
        shown.keys.forEach { it.removeListener(this) }
        shown.clear()
    }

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
