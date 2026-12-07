package lol.simeon.husk.net

import io.netty.bootstrap.Bootstrap
import io.netty.bootstrap.ServerBootstrap
import io.netty.buffer.Unpooled
import io.netty.channel.Channel
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.channel.ChannelInitializer
import io.netty.channel.DefaultEventLoopGroup
import io.netty.channel.local.LocalAddress
import io.netty.channel.local.LocalChannel
import io.netty.channel.local.LocalServerChannel
import lol.simeon.husk.HuskServerImpl
import lol.simeon.husk.api.event.PlayerJoinEvent
import lol.simeon.husk.api.event.PlayerQuitEvent
import lol.simeon.husk.config.HuskConfig
import lol.simeon.husk.config.PingConfig
import lol.simeon.husk.event.EventBusImpl
import lol.simeon.husk.protocol.RegistryStore
import lol.simeon.husk.session.Connection
import lol.simeon.mycelium.ByteMessage
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Same-UUID logins racing on different event loops, with a root on its own thread: the root must
 * see joins and quits in an order that makes sense (never a join while someone is still online,
 * never a quit for someone not online), and every join gets exactly one quit.
 */
class ConcurrentJoinTest {
    private val config = HuskConfig(
        host = "0.0.0.0", port = 0, maxPlayers = 20, rootsDir = "roots", brand = "Husk",
        dimension = "minecraft:overworld", playerList = false,
        ping = PingConfig(versionName = "Husk", protocol = -1, description = "test"),
    )

    @Test
    fun `racing same-uuid logins reach roots as join, quit, join`() {
        val server = HuskServerImpl("test")
        val events = EventBusImpl()
        val seen = Collections.synchronizedList(mutableListOf<String>())
        events.subscribe("root", PlayerJoinEvent::class.java) { seen += "join ${System.identityHashCode(it.player)}" }
        events.subscribe("root", PlayerQuitEvent::class.java) { seen += "quit ${System.identityHashCode(it.player)}" }

        val loops = DefaultEventLoopGroup(4)
        val address = LocalAddress("husk-concurrent-join")
        val acceptor = ServerBootstrap().group(loops).channel(LocalServerChannel::class.java)
            .childHandler(object : ChannelInitializer<LocalChannel>() {
                override fun initChannel(ch: LocalChannel) {
                    val connection = Connection()
                    ch.pipeline().addLast(
                        VarIntFrameDecoder(), VarIntFrameEncoder(),
                        PacketDecoder(connection), PacketEncoder(connection),
                        ConnectionHandler(connection, config, RegistryStore(), server, events),
                    )
                }
            }).bind(address).sync().channel()

        try {
            repeat(ROUNDS) {
                val start = CountDownLatch(1)
                val clients = (1..2).map { connect(loops, address) }
                val threads = clients.map { client -> Thread { start.await(); login(client) }.apply { start() } }
                start.countDown()
                threads.forEach { it.join() }
                clients.forEach { it.close().sync() }
            }
            awaitTrue { seen.size == ROUNDS * 2 * 2 } // two joins and two quits per round
        } finally {
            acceptor.close().sync()
            loops.shutdownGracefully().sync()
            events.close()
        }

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

    private fun connect(loops: DefaultEventLoopGroup, address: LocalAddress): Channel =
        Bootstrap().group(loops).channel(LocalChannel::class.java)
            .handler(object : ChannelInboundHandlerAdapter() {}) // drop what the server sends
            .connect(address).sync().channel()

    /** 1.8 login: handshake, then Login Start goes straight to PLAY (no roots veto the login). */
    private fun login(client: Channel) {
        client.write(
            frame(0x00) { writeVarInt(PROTOCOL); writeString("localhost"); buf.writeShort(PORT); writeVarInt(2) },
        )
        client.writeAndFlush(frame(0x00) { writeString("Tester") }).sync()
    }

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
        const val PROTOCOL = 47
        const val PORT = 25565
    }
}
