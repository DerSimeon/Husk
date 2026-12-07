package lol.simeon.husk.player

import io.netty.channel.Channel
import io.netty.channel.ChannelFutureListener
import lol.simeon.husk.api.player.Player
import lol.simeon.husk.api.player.ProfileProperty
import lol.simeon.husk.logging.Log
import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.husk.protocol.packet.ClearTitlesPacket
import lol.simeon.husk.protocol.packet.DisconnectPacket
import lol.simeon.husk.protocol.packet.LegacyChatPacket
import lol.simeon.husk.protocol.packet.LegacyTitlePacket
import lol.simeon.husk.protocol.packet.PluginMessagePacket
import lol.simeon.husk.protocol.packet.SetSubtitleTextPacket
import lol.simeon.husk.protocol.packet.SetTitleTextPacket
import lol.simeon.husk.protocol.packet.SetTitleTimesPacket
import lol.simeon.husk.protocol.packet.SoundPacket
import lol.simeon.husk.protocol.packet.SystemChatPacket
import lol.simeon.husk.protocol.packet.TransferPacket
import lol.simeon.husk.session.Connection
import lol.simeon.mycelium.Version
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.sound.Sound
import net.kyori.adventure.text.Component
import net.kyori.adventure.title.Title
import net.kyori.adventure.title.TitlePart
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [Player] over a Netty [channel] that is in PLAY. Every send is handed to the channel's event
 * loop, so any thread may call it; after the channel closes sends are dropped.
 */
class PlayerImpl(
    private val channel: Channel,
    private val connection: Connection,
    identity: Identity,
    override val remoteAddress: InetSocketAddress,
    override val virtualHost: InetSocketAddress,
    private val spawnY: Double,
) : Player {
    override val uuid: UUID = identity.uuid
    override val username: String = identity.username
    override val properties: List<ProfileProperty> = identity.properties
    override val protocolVersion: Version get() = connection.protocolVersion
    override val isOnline: Boolean get() = channel.isActive && !quit.get()

    private val quit = AtomicBoolean()

    private val bossBars = BossBarTracker(this)

    private fun atLeast(version: Version) = protocolVersion.isAtLeast(version)

    /** Writes [packets] in order and flushes once, on the event loop. */
    internal fun send(vararg packets: ClientboundPacket) {
        if (!isOnline) return
        channel.eventLoop().execute {
            for (packet in packets) channel.write(packet).addListener(logFailure(packet))
            channel.flush()
        }
    }

    private fun logFailure(packet: ClientboundPacket) = ChannelFutureListener { future ->
        if (!future.isSuccess && future.channel().isActive) {
            Log.warn("Could not send ${packet.javaClass.simpleName} to $username: ${future.cause()?.message}")
        }
    }

    override fun sendMessage(message: Component) = send(chat(message, overlay = false))

    override fun sendActionBar(message: Component) = send(chat(message, overlay = true))

    private fun chat(message: Component, overlay: Boolean): ClientboundPacket = when {
        atLeast(Version.MINECRAFT_1_19) -> SystemChatPacket(message, overlay)
        else -> LegacyChatPacket(message, if (overlay) LegacyChatPacket.GAME_INFO else LegacyChatPacket.SYSTEM)
    }

    override fun <T : Any> sendTitlePart(part: TitlePart<T>, value: T) {
        val modern = atLeast(Version.MINECRAFT_1_17)
        val packet = when (part) {
            TitlePart.TITLE -> if (modern) {
                SetTitleTextPacket(value as Component)
            } else {
                LegacyTitlePacket(LegacyTitlePacket.Action.TITLE, value as Component)
            }
            TitlePart.SUBTITLE -> if (modern) {
                SetSubtitleTextPacket(value as Component)
            } else {
                LegacyTitlePacket(LegacyTitlePacket.Action.SUBTITLE, value as Component)
            }
            TitlePart.TIMES -> {
                val times = value as Title.Times
                val ticks = listOf(times.fadeIn(), times.stay(), times.fadeOut())
                    .map { (it.toMillis() / MS_PER_TICK).toInt() }
                if (modern) {
                    SetTitleTimesPacket(ticks[0], ticks[1], ticks[2])
                } else {
                    LegacyTitlePacket(LegacyTitlePacket.Action.TIMES, times = ticks.toIntArray())
                }
            }
            else -> return
        }
        send(packet)
    }

    override fun clearTitle() = clearTitles(reset = false)

    override fun resetTitle() = clearTitles(reset = true)

    private fun clearTitles(reset: Boolean) = send(
        if (atLeast(Version.MINECRAFT_1_17)) {
            ClearTitlesPacket(reset)
        } else {
            LegacyTitlePacket(if (reset) LegacyTitlePacket.Action.RESET else LegacyTitlePacket.Action.CLEAR)
        },
    )

    override fun showBossBar(bar: BossBar) = bossBars.show(bar)

    override fun hideBossBar(bar: BossBar) = bossBars.hide(bar)

    /** Plays at the player (the limbo spawn point; players can't move). */
    override fun playSound(sound: Sound) = playSound(sound, 0.0, spawnY, 0.0)

    override fun playSound(sound: Sound, emitter: Sound.Emitter) {
        if (emitter == Sound.Emitter.self()) playSound(sound) // there are no other entities here
    }

    override fun playSound(sound: Sound, x: Double, y: Double, z: Double) =
        send(SoundPacket(sound, x, y, z, sound.seed().orElse(ThreadLocalRandom.current().nextLong())))

    override fun sendPluginMessage(channel: String, data: ByteArray) =
        send(PluginMessagePacket(PluginMessagePacket.channelFor(channel, data, protocolVersion), data))

    override fun transfer(host: String, port: Int): Boolean {
        if (!atLeast(Version.MINECRAFT_1_20_5) || !isOnline) return false
        send(TransferPacket(host, port))
        return true
    }

    override fun disconnect(reason: Component) {
        channel.eventLoop().execute {
            channel.writeAndFlush(DisconnectPacket(reason)).addListener(ChannelFutureListener.CLOSE)
        }
    }

    /** Called once the connection closed: stop listening to boss bars. */
    /**
     * Marks the player as gone: sends stop, boss bars stop listening. True only for the first
     * call, so exactly one [lol.simeon.husk.api.event.PlayerQuitEvent] is published for it, whether
     * its connection closed or a newer login with the same UUID replaced it.
     */
    internal fun markQuit(): Boolean {
        if (!quit.compareAndSet(false, true)) return false
        bossBars.clear()
        return true
    }

    override fun toString() = "Player($username, $uuid, $protocolVersion)"

    private companion object {
        const val MS_PER_TICK = 50
    }
}
