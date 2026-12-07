package lol.simeon.husk.net

import io.netty.buffer.ByteBuf
import io.netty.buffer.Unpooled
import io.netty.channel.embedded.EmbeddedChannel
import lol.simeon.husk.HuskServerImpl
import lol.simeon.husk.api.event.PlayerJoinEvent
import lol.simeon.husk.api.event.PlayerLoginEvent
import lol.simeon.husk.api.event.PlayerQuitEvent
import lol.simeon.husk.api.event.PluginMessageEvent
import lol.simeon.husk.api.event.subscribe
import lol.simeon.husk.api.player.Player
import lol.simeon.husk.api.proxy.BungeeCord
import lol.simeon.husk.config.HuskConfig
import lol.simeon.husk.config.PingConfig
import lol.simeon.husk.event.EventBusImpl
import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.husk.protocol.PacketRegistry
import lol.simeon.husk.protocol.RegistryStore
import lol.simeon.husk.protocol.packet.BossBarPacket
import lol.simeon.husk.protocol.packet.JoinGamePacket
import lol.simeon.husk.protocol.packet.LegacyChatPacket
import lol.simeon.husk.protocol.packet.LegacyTitlePacket
import lol.simeon.husk.protocol.packet.PlayerPositionPacket
import lol.simeon.husk.protocol.packet.PluginMessagePacket
import lol.simeon.husk.protocol.packet.SetTitleTextPacket
import lol.simeon.husk.protocol.packet.SoundPacket
import lol.simeon.husk.protocol.packet.SystemChatPacket
import lol.simeon.husk.protocol.packet.TransferPacket
import lol.simeon.husk.session.Connection
import lol.simeon.husk.session.ConnectionState
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.key.Key
import net.kyori.adventure.sound.Sound
import net.kyori.adventure.text.Component
import net.kyori.adventure.title.Title
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Drives the real pipeline from handshake to spawn for every supported protocol and checks the
 * client ends up in PLAY having received Join Game and the spawn position. An encoder that throws
 * (missing id, unsupported shape) drops its frame, so a missing packet fails here.
 */
class JoinFlowTest {
    private val config = HuskConfig(
        host = "0.0.0.0", port = 25565, maxPlayers = 20, rootsDir = "roots", brand = "Husk",
        dimension = "minecraft:overworld", playerList = true,
        ping = PingConfig(versionName = "Husk", protocol = -1, description = "test"),
    )
    private val registries = RegistryStore()
    private val server = HuskServerImpl("test")

    // Runs handlers inline, so events have fired by the time a packet has been handled.
    private val events = EventBusImpl { Executor(Runnable::run) }

    // Every Version plus in-between protocols the enum can't express (1.9.1, 1.12.1, 1.16.1,
    // 1.16.4, 1.17.1, 1.20.1, 1.20.4).
    private val protocols = (Version.entries.filter { it.protocol > 0 }.map { it.protocol } +
        listOf(108, 110, 338, 736, 754, 756, 763, 765, 777)).distinct().sorted()

    @Test
    fun `every protocol reaches PLAY with join game and spawn position`() {
        for (protocol in protocols) join(protocol).finishAndReleaseAll()
    }

    @Test
    fun `every protocol registers a player that roots can reach, and unregisters it on close`() {
        val joined = mutableListOf<Player>()
        val quit = mutableListOf<Player>()
        events.subscribe<PlayerJoinEvent> { joined += it.player }
        events.subscribe<PlayerQuitEvent> { quit += it.player }

        for (protocol in protocols) {
            joined.clear()
            quit.clear()
            val channel = join(protocol)
            val player = assertNotNull(server.player("Tester"), "protocol $protocol")
            assertEquals(listOf(player), joined, "protocol $protocol")
            assertEquals("localhost", player.virtualHost.hostString)
            assertTrue(player.isOnline)

            exerciseAudience(protocol, player, channel)

            channel.close()
            assertNull(server.player("Tester"), "protocol $protocol: still registered after close")
            assertEquals(listOf(player), quit, "protocol $protocol")
            assertFalse(player.isOnline)
            channel.finishAndReleaseAll()
        }
    }

    /** Every Audience feature sends its packet for this version, and the channel survives it. */
    private fun exerciseAudience(protocol: Int, player: Player, channel: EmbeddedChannel) {
        val version = player.protocolVersion
        player.sendMessage(Component.text("hello"))
        player.sendActionBar(Component.text("bar"))
        player.showTitle(Title.title(Component.text("t"), Component.text("s")))
        player.playSound(Sound.sound(Key.key("block.note_block.pling"), Sound.Source.MASTER, 1f, 1f))
        player.sendPluginMessage(BungeeCord.channel(player), byteArrayOf(1))
        player.showBossBar(BossBar.bossBar(Component.text("boss"), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS))
        val transferred = player.transfer("prod.example.net", 25565)
        assertEquals(version.isAtLeast(Version.MINECRAFT_1_20_5), transferred, "protocol $protocol transfer")
        channel.runPendingTasks()

        val sent = drain(channel)
        val modernChat = version.isAtLeast(Version.MINECRAFT_1_19)
        val modernTitle = version.isAtLeast(Version.MINECRAFT_1_17)
        val expected = buildList<ClientboundPacket> {
            add(if (modernChat) SystemChatPacket(Component.empty(), false) else LegacyChatPacket(Component.empty(), 1))
            add(
                if (modernTitle) {
                    SetTitleTextPacket(Component.empty())
                } else {
                    LegacyTitlePacket(LegacyTitlePacket.Action.TITLE)
                },
            )
            add(SoundPacket(Sound.sound(Key.key("x"), Sound.Source.MASTER, 1f, 1f), 0.0, 0.0, 0.0, 0))
            add(PluginMessagePacket("", ByteArray(0)))
            if (version.isAtLeast(Version.MINECRAFT_1_9)) add(BossBarPacket(UUID(0, 0), BossBarPacket.Remove))
            if (transferred) add(TransferPacket("", 0))
        }
        val play = PacketRegistry[ConnectionState.PLAY]
        for (packet in expected) {
            val id = play.idOf(packet, protocol)
            val name = packet.javaClass.simpleName
            assertTrue(id in sent, "protocol $protocol ($version): no $name (0x%02x) in $sent".format(id))
        }
        assertTrue(channel.isActive, "protocol $protocol: channel closed by an API call")
    }

    @Test
    fun `serverbound plugin messages reach roots`() {
        val received = mutableListOf<PluginMessageEvent>()
        events.subscribe<PluginMessageEvent> { received += it }
        for ((protocol, id) in listOf(47 to 0x17, 772 to 0x15)) {
            received.clear()
            val channel = join(protocol)
            channel.send(id) { writeString("BungeeCord"); buf.writeBytes(byteArrayOf(9, 9)) }
            val event = received.single()
            assertEquals("BungeeCord", event.channel)
            assertContentEquals(byteArrayOf(9, 9), event.data)
            assertEquals("Tester", event.player.username)
            channel.finishAndReleaseAll()
        }
    }

    @Test
    fun `a second login with the same uuid quits the first before the second joins, once`() {
        val seen = mutableListOf<String>()
        events.subscribe<PlayerJoinEvent> { seen += "join ${System.identityHashCode(it.player)}" }
        events.subscribe<PlayerQuitEvent> { seen += "quit ${System.identityHashCode(it.player)}" }

        val first = join(772)
        val a = System.identityHashCode(server.player("Tester"))
        val second = join(772) // same name, so same offline UUID
        val b = System.identityHashCode(server.player("Tester"))
        first.runPendingTasks() // the kick closes the first connection
        assertFalse(first.isActive)

        assertEquals(listOf("join $a", "quit $a", "join $b"), seen)
        assertTrue(second.isActive)
        first.finishAndReleaseAll()
        second.finishAndReleaseAll()
    }

    @Test
    fun `without forwarding the client's uuid is ignored for the offline one`() {
        val channel = join(772) // the client claims UUID(1, 2)
        val player = assertNotNull(server.player("Tester"))
        assertEquals(offlineUuid("Tester"), player.uuid)
        assertNull(server.player(UUID(1, 2)))
        channel.finishAndReleaseAll()
    }

    @Test
    fun `a plugin message flood is capped while roots are behind`() {
        val parked = mutableListOf<Runnable>() // a root that never gets to run
        val stalled = EventBusImpl { Executor { parked += it } }
        stalled.subscribe<PluginMessageEvent> { }
        val channel = join(772, stalled)

        repeat(500) { channel.send(0x15) { writeString("spam:spam"); buf.writeBytes(ByteArray(1024)) } }

        assertEquals(64, parked.size, "events queued for the stalled root")
        parked.removeAt(0).run() // root catches up by one: one more is accepted
        channel.send(0x15) { writeString("spam:spam") }
        assertEquals(64, parked.size)
        assertTrue(channel.isActive)
        channel.finishAndReleaseAll()
    }

    @Test
    fun `a denied login is kicked with the reason before Login Success and never joins`() {
        val joined = mutableListOf<Player>()
        events.subscribe<PlayerLoginEvent> { it.deny(Component.text("Server is closed")) }
        events.subscribe<PlayerJoinEvent> { joined += it.player }
        for (protocol in listOf(47, 772)) {
            val connection = Connection()
            val channel = pipeline(connection)
            connection.protocol = protocol
            channel.handshake(protocol)
            channel.send(0x00) {
                writeString("Tester")
                if (protocol == 772) writeUUID(UUID(1, 2))
            }
            val frames = drainFrames(channel)
            assertEquals(0x00, frames.single().first, "protocol $protocol: expected only Login Disconnect")
            assertTrue("Server is closed" in frames.single().second.readString())
            assertFalse(channel.isActive)
            assertNull(server.player("Tester"))
            channel.finishAndReleaseAll()
        }
        assertTrue(joined.isEmpty())
    }

    @Test
    fun `configuration packets out of order close the connection before PLAY`() {
        val joined = mutableListOf<Player>()
        events.subscribe<PlayerJoinEvent> { joined += it.player }
        val knownPacks: ByteMessage.() -> Unit = {
            writeVarInt(1); writeString("minecraft"); writeString("core"); writeString("test")
        }
        val orders = mapOf<String, List<Pair<Int, ByteMessage.() -> Unit>>>(
            "finish ack before known packs" to listOf(0x03 to {}),
            "known packs twice" to listOf(0x07 to knownPacks, 0x07 to knownPacks),
        )
        for ((name, packets) in orders) {
            val connection = Connection()
            val channel = pipeline(connection)
            connection.protocol = 772
            channel.handshake(772)
            channel.send(0x00) { writeString("Tester"); writeUUID(UUID(1, 2)) }
            channel.send(0x03) {} // login acknowledged
            for ((id, body) in packets) if (channel.isActive) channel.send(id, body)
            assertFalse(channel.isActive, name)
            channel.finishAndReleaseAll()
        }
        assertTrue(joined.isEmpty())
    }

    @Test
    fun `a root that misses the login timeout gets the player kicked as server busy`() {
        val release = CountDownLatch(1)
        val threaded = EventBusImpl() // a real thread per root, so the stuck handler really starts
        threaded.forOwner("stuck").subscribe<PlayerLoginEvent> { release.await() }
        val joined = mutableListOf<Player>()
        threaded.subscribe<PlayerJoinEvent> { joined += it.player }
        try {
            val connection = Connection()
            val channel = pipeline(connection, threaded, loginTimeout = Duration.ofMillis(100))
            connection.protocol = 772
            channel.handshake(772)
            channel.send(0x00) { writeString("Tester"); writeUUID(UUID(1, 2)) }

            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (channel.isActive && System.nanoTime() < deadline) Thread.sleep(10)
            assertFalse(channel.isActive, "not kicked")
            val frames = drainFrames(channel)
            assertEquals(0x00, frames.single().first, "expected only Login Disconnect")
            assertTrue("busy" in frames.single().second.readString())
            assertNull(server.player("Tester"))
            assertTrue(joined.isEmpty())
            channel.finishAndReleaseAll()
        } finally {
            release.countDown()
            threaded.close()
        }
    }

    private fun pipeline(
        connection: Connection,
        bus: EventBusImpl = events,
        loginTimeout: Duration = Duration.ofSeconds(5),
    ) = EmbeddedChannel(
        VarIntFrameDecoder(), VarIntFrameEncoder(),
        PacketDecoder(connection), PacketEncoder(connection),
        ConnectionHandler(connection, config, registries, server, bus, loginTimeout),
    )

    private fun EmbeddedChannel.send(id: Int, body: ByteMessage.() -> Unit) {
        val payload = Unpooled.buffer().also { ByteMessage(it).apply { writeVarInt(id); body() } }
        val frame = Unpooled.buffer()
        ByteMessage(frame).writeVarInt(payload.readableBytes())
        frame.writeBytes(payload)
        writeInbound(frame)
    }

    private fun EmbeddedChannel.handshake(protocol: Int) =
        send(0x00) { writeVarInt(protocol); writeString("localhost"); buf.writeShort(25565); writeVarInt(2) }

    /** Outbound packets so far: id and the body after it. */
    private fun drainFrames(channel: EmbeddedChannel): List<Pair<Int, ByteMessage>> {
        val out = mutableListOf<Pair<Int, ByteMessage>>()
        while (true) {
            val f = channel.readOutbound<ByteBuf>() ?: break
            val msg = ByteMessage(f)
            msg.readVarInt() // frame length
            out += msg.readVarInt() to msg
        }
        return out
    }

    private fun drain(channel: EmbeddedChannel): List<Int> = drainFrames(channel).map { (id, msg) ->
        msg.buf.release()
        id
    }

    /** Logs "Tester" in on [protocol] and returns the channel in PLAY. */
    private fun join(protocol: Int, bus: EventBusImpl = events): EmbeddedChannel {
        val connection = Connection()
        val channel = pipeline(connection, bus)
        val version = connection.also { it.protocol = protocol }.protocolVersion
        val out = mutableListOf<Int>() // outbound packet ids, in order

        fun send(id: Int, body: ByteMessage.() -> Unit) {
            channel.send(id, body)
            out += drain(channel)
        }

        channel.handshake(protocol)
        send(0x00) {
            writeString("Tester")
            when {
                version.isAtLeast(Version.MINECRAFT_1_20_2) -> writeUUID(UUID(1, 2))
                version.isAtLeast(Version.MINECRAFT_1_19_3) -> writeBoolean(false)
                version.isAtLeast(Version.MINECRAFT_1_19_1) -> { writeBoolean(false); writeBoolean(false) }
                version.isAtLeast(Version.MINECRAFT_1_19) -> writeBoolean(false)
            }
        }
        if (version.isAtLeast(Version.MINECRAFT_1_20_2)) {
            send(0x03) {} // login acknowledged
            if (version.isAtLeast(Version.MINECRAFT_1_20_5)) {
                // known packs reply: confirm minecraft:core, so registries go out keys-only
                send(0x07) { writeVarInt(1); writeString("minecraft"); writeString("core"); writeString("test") }
            }
            send(if (version.isAtLeast(Version.MINECRAFT_1_20_5)) 0x03 else 0x02) {} // finish configuration ack
        }

        val play = PacketRegistry[ConnectionState.PLAY]
        val joinId = play.idOf(JoinGamePacket(0, 0, "", 0), protocol)
        val positionId = play.idOf(PlayerPositionPacket(0.0, 0.0, 0.0, 0f, 0f, 0, 0), protocol)
        assertEquals(ConnectionState.PLAY, connection.state, "protocol $protocol")
        assertTrue(channel.isActive, "protocol $protocol: channel closed (decode/handler error)")
        assertTrue(joinId in out, "protocol $protocol ($version): no Join Game in $out")
        assertTrue(positionId in out, "protocol $protocol ($version): no spawn position in $out")
        return channel
    }

    @Test
    fun `1_9 writes an i8 dimension, 1_9_1 an i32`() {
        fun size(protocol: Int): Int {
            val buf = ByteMessage(Unpooled.buffer())
            JoinGamePacket(1, 0, "minecraft:overworld", 3).encode(buf, Version.MINECRAFT_1_9, protocol)
            return buf.buf.readableBytes()
        }
        // entity(4) + gamemode(1) + dimension + difficulty(1) + max(1) + "default"(8) + reducedDebug(1)
        assertEquals(17, size(107))
        assertEquals(20, size(108))
    }
}
