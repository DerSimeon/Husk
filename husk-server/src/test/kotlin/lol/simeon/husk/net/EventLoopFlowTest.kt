package lol.simeon.husk.net

import io.netty.bootstrap.Bootstrap
import io.netty.bootstrap.ServerBootstrap
import io.netty.buffer.ByteBuf
import io.netty.buffer.Unpooled
import io.netty.channel.Channel
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInitializer
import io.netty.channel.DefaultEventLoopGroup
import io.netty.channel.SimpleChannelInboundHandler
import io.netty.channel.local.LocalAddress
import io.netty.channel.local.LocalChannel
import io.netty.channel.local.LocalServerChannel
import lol.simeon.husk.HuskServerImpl
import lol.simeon.husk.api.event.PlayerJoinEvent
import lol.simeon.husk.api.event.PlayerLoginEvent
import lol.simeon.husk.api.event.PlayerQuitEvent
import lol.simeon.husk.config.HuskConfig
import lol.simeon.husk.config.PingConfig
import lol.simeon.husk.event.EventBusImpl
import lol.simeon.husk.protocol.RegistryStore
import lol.simeon.husk.session.Connection
import lol.simeon.mycelium.ByteMessage
import java.time.Duration
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Logins over real event loops (Netty's in-process transport), with roots on their own threads:
 * what [JoinFlowTest]'s single-threaded channels can't show, such as connections racing each
 * other or a login answered from a root's timeout.
 */
class EventLoopFlowTest {
    private val config = HuskConfig(
        host = "0.0.0.0", port = 0, maxPlayers = 20, rootsDir = "roots", brand = "Husk",
        dimension = "minecraft:overworld", playerList = false,
        ping = PingConfig(versionName = "Husk", protocol = -1, description = "test"),
    )
    private val server = HuskServerImpl("test")
    private val events = EventBusImpl()
    private val loops = DefaultEventLoopGroup(4)
    private val address = LocalAddress(UUID.randomUUID().toString())

    @AfterTest
    fun close() {
        loops.shutdownGracefully().sync()
        events.close()
    }

    /** Same-UUID logins: never a join while someone is online, never a quit for someone who isn't. */
    @Test
    fun `racing same-uuid logins reach roots as join, quit, join`() {
        val seen = Collections.synchronizedList(mutableListOf<String>())
        events.subscribe("root", PlayerJoinEvent::class.java) { seen += "join ${System.identityHashCode(it.player)}" }
        events.subscribe("root", PlayerQuitEvent::class.java) { seen += "quit ${System.identityHashCode(it.player)}" }
        serve()

        repeat(ROUNDS) {
            val start = CountDownLatch(1)
            val clients = (1..2).map { connect() }
            val threads = clients.map { client -> Thread { start.await(); login(client) }.apply { start() } }
            start.countDown()
            threads.forEach { it.join() }
            clients.forEach { it.close().sync() }
        }
        awaitTrue { seen.size == ROUNDS * 2 * 2 } // two joins and two quits per round

        val online = mutableSetOf<String>()
        for (entry in seen.toList()) {
            val (kind, who) = entry.split(' ')
            when (kind) {
                "join" -> assertTrue(online.isEmpty() && online.add(who), "join while $online online: $seen")
                else -> assertTrue(online.remove(who), "quit for $who, not online: $seen")
            }
        }
        assertEquals(emptySet(), online)
    }

    @Test
    fun `a root that misses the login timeout gets the player kicked as server busy`() {
        val release = CountDownLatch(1)
        events.subscribe("stuck", PlayerLoginEvent::class.java) { release.await() }
        val joined = Collections.synchronizedList(mutableListOf<Any>())
        events.subscribe("root", PlayerJoinEvent::class.java) { joined += it }
        serve(loginTimeout = Duration.ofMillis(100))

        val frames = LinkedBlockingQueue<Pair<Int, String>>()
        val client = connect(frames)
        client.write(handshake(MODERN))
        client.writeAndFlush(frame(0x00) { writeString("Tester"); writeUUID(UUID(1, 2)) })

        try {
            assertTrue(client.closeFuture().await(5, TimeUnit.SECONDS), "not kicked")
        } finally {
            release.countDown()
        }
        val (id, body) = assertNotNullFrame(frames.poll())
        assertEquals(0x00, id, "expected Login Disconnect")
        assertTrue("busy" in body, body)
        assertNull(frames.poll(), "more than the kick was sent")
        assertNull(server.player("Tester"))
        assertTrue(joined.isEmpty())
    }

    private fun assertNotNullFrame(frame: Pair<Int, String>?) = frame ?: fail("nothing sent before close")

    private fun serve(loginTimeout: Duration = Duration.ofSeconds(5)) {
        ServerBootstrap().group(loops).channel(LocalServerChannel::class.java)
            .childHandler(object : ChannelInitializer<LocalChannel>() {
                override fun initChannel(ch: LocalChannel) {
                    val connection = Connection()
                    ch.pipeline().addLast(
                        VarIntFrameDecoder(), VarIntFrameEncoder(),
                        PacketDecoder(connection), PacketEncoder(connection),
                        ConnectionHandler(connection, config, RegistryStore(), server, events, loginTimeout),
                    )
                }
            }).bind(address).sync()
    }

    /** A client; with [frames], what the server sends is collected as (packet id, rest as text). */
    private fun connect(frames: LinkedBlockingQueue<Pair<Int, String>>? = null): Channel =
        Bootstrap().group(loops).channel(LocalChannel::class.java)
            .handler(object : ChannelInitializer<LocalChannel>() {
                override fun initChannel(ch: LocalChannel) {
                    if (frames == null) return // the pipeline's tail drops what the server sends
                    ch.pipeline().addLast(VarIntFrameDecoder(), object : SimpleChannelInboundHandler<ByteBuf>() {
                        override fun channelRead0(ctx: ChannelHandlerContext, msg: ByteBuf) {
                            val id = ByteMessage(msg).readVarInt()
                            frames += id to msg.toString(Charsets.UTF_8)
                        }
                    })
                }
            })
            .connect(address).sync().channel()

    /** 1.8 login: handshake, then Login Start goes straight to PLAY (no roots veto the login). */
    private fun login(client: Channel) {
        client.write(handshake(LEGACY))
        client.writeAndFlush(frame(0x00) { writeString("Tester") }).sync()
    }

    private fun handshake(protocol: Int) =
        frame(0x00) { writeVarInt(protocol); writeString("localhost"); buf.writeShort(PORT); writeVarInt(2) }

    private fun frame(id: Int, body: ByteMessage.() -> Unit): Any {
        val payload = Unpooled.buffer().also { ByteMessage(it).apply { writeVarInt(id); body() } }
        val frame = Unpooled.buffer()
        ByteMessage(frame).writeVarInt(payload.readableBytes())
        return frame.writeBytes(payload).also { payload.release() }
    }

    private fun awaitTrue(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            if (System.nanoTime() > deadline) fail("timed out")
            Thread.sleep(5)
        }
    }

    private companion object {
        const val ROUNDS = 300
        const val LEGACY = 47
        const val MODERN = 772
        const val PORT = 25565
    }
}
