package lol.simeon.husk.protocol.packet

import io.netty.buffer.Unpooled
import lol.simeon.husk.protocol.ClientboundPacket
import lol.simeon.husk.protocol.PacketRegistry
import lol.simeon.husk.session.ConnectionState
import lol.simeon.mycelium.ByteMessage
import lol.simeon.mycelium.Version
import net.kyori.adventure.key.Key
import net.kyori.adventure.sound.Sound
import net.kyori.adventure.text.Component
import lol.simeon.husk.protocol.componentJson
import lol.simeon.husk.protocol.writeComponentSafe
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.event.HoverEvent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RootApiPacketsTest {
    private val play = PacketRegistry[ConnectionState.PLAY]

    private fun encode(packet: ClientboundPacket, version: Version) =
        ByteMessage(Unpooled.buffer()).also { packet.encode(it, version) }

    @Test
    fun `plugin message channel is a legacy name before 1_13 and a namespaced key after`() {
        val data = byteArrayOf(1, 2)
        assertEquals("BungeeCord", PluginMessagePacket.channelFor("BungeeCord", data, Version.MINECRAFT_1_12_2))
        assertEquals("bungeecord:main", PluginMessagePacket.channelFor("bungeecord:main", data, Version.MINECRAFT_1_13))
        assertEquals("minecraft:brand", PluginMessagePacket.channelFor("brand", data, Version.MINECRAFT_1_21))

        val invalid = listOf(
            "BungeeCord" to Version.MINECRAFT_1_13,
            "x".repeat(21) to Version.MINECRAFT_1_8,
            "" to Version.MINECRAFT_1_8,
        )
        for ((channel, version) in invalid) {
            assertFailsWith<IllegalArgumentException>(channel) {
                PluginMessagePacket.channelFor(channel, data, version)
            }
        }
        assertFailsWith<IllegalArgumentException> {
            PluginMessagePacket.channelFor("a:b", ByteArray(PluginMessagePacket.MAX_DATA + 1), Version.MINECRAFT_1_21)
        }
    }

    @Test
    fun `click and hover events go out in each version's shape`() {
        val link = Component.text("site")
            .clickEvent(ClickEvent.openUrl("https://example.net"))
            .hoverEvent(HoverEvent.showText(Component.text("go")))
        fun wire(version: Version): String {
            val buf = ByteMessage(Unpooled.buffer()).apply { writeComponentSafe(link, version) }
            return buf.buf.toString(Charsets.ISO_8859_1) // NBT keys and JSON are ASCII here
        }
        val legacy = listOf("\"clickEvent\"", "\"hoverEvent\"") // JSON string before 1.20.3
        val camel = listOf("clickEvent", "hoverEvent", "value") // NBT keys up to 1.21.4
        val snake = listOf("click_event", "hover_event") // NBT keys from 1.21.5
        for ((version, expected, absent) in listOf(
            Triple(Version.MINECRAFT_1_20_2, legacy, snake),
            Triple(Version.MINECRAFT_1_20_3, camel, snake),
            Triple(Version.MINECRAFT_1_21_4, camel, snake),
            Triple(Version.MINECRAFT_1_21_5, snake, listOf("clickEvent", "hoverEvent")),
        )) {
            val bytes = wire(version)
            for (key in expected) assertTrue(key in bytes, "$version: no $key")
            for (key in absent) assertFalse(key in bytes, "$version: has $key")
        }
    }

    @Test
    fun `item hovers before 1_16 carry the item as SNBT, not null`() {
        val item = Component.text("sword").hoverEvent(
            HoverEvent.showItem(Key.key("minecraft:diamond_sword"), 1),
        )
        val json = componentJson(Version.MINECRAFT_1_12_2).serialize(item)
        assertTrue("minecraft:diamond_sword" in json, json)
        assertFalse("\"value\":null" in json, json)
    }

    @Test
    fun `colours before 1_16 are rounded to named ones`() {
        val red = Component.text("x", TextColor.color(0xFF5556))
        assertEquals("""{"color":"red","text":"x"}""", componentJson(Version.MINECRAFT_1_12_2).serialize(red))
        assertEquals("""{"color":"#FF5556","text":"x"}""", componentJson(Version.MINECRAFT_1_16).serialize(red))
    }

    @Test
    fun `plugin message encodes channel string then raw bytes`() {
        val buf = encode(PluginMessagePacket("bungeecord:main", byteArrayOf(7, 8, 9)), Version.MINECRAFT_1_21)
        assertEquals("bungeecord:main", buf.readString())
        assertContentEquals(byteArrayOf(7, 8, 9), ByteArray(buf.buf.readableBytes()).also { buf.buf.readBytes(it) })
    }

    @Test
    fun `serverbound plugin message decodes at its per-version id`() {
        val ids = listOf(
            Version.MINECRAFT_1_8 to 0x17,
            Version.MINECRAFT_1_12_2 to 0x09,
            Version.MINECRAFT_1_21 to 0x12,
        )
        for ((version, id) in ids) {
            val buf = ByteMessage(Unpooled.buffer())
            buf.writeString("BungeeCord")
            buf.buf.writeBytes(byteArrayOf(4, 2))
            val packet = assertIs<ServerboundPluginMessagePacket>(play.decode(id, version, buf), "$version")
            assertEquals("BungeeCord", packet.channel)
            assertContentEquals(byteArrayOf(4, 2), packet.data)
        }
    }

    @Test
    fun `transfer exists from 1_20_5 and encodes host and varint port`() {
        val packet = TransferPacket("prod.example.net", 25566)
        assertNull(play.idOf(packet, 765), "1.20.3/4 has no Transfer packet")
        assertEquals(0x73, play.idOf(packet, Version.MINECRAFT_1_20_5))
        assertEquals(0x84, play.idOf(packet, Version.MINECRAFT_26_3))

        val buf = encode(packet, Version.MINECRAFT_1_20_5)
        assertEquals("prod.example.net", buf.readString())
        assertEquals(25566, buf.readVarInt())
        assertEquals(0, buf.buf.readableBytes())
    }

    @Test
    fun `system chat writes a varint position on 1_19 and a boolean from 1_19_1`() {
        val v119 = encode(SystemChatPacket(Component.text("hi"), overlay = true), Version.MINECRAFT_1_19)
        v119.readString()
        assertEquals(LegacyChatPacket.GAME_INFO, v119.readVarInt())

        val v1191 = encode(SystemChatPacket(Component.text("hi"), overlay = true), Version.MINECRAFT_1_19_1)
        v1191.readString()
        assertEquals(true, v1191.buf.readBoolean())
    }

    @Test
    fun `plain and styled components encode on every version`() {
        val styled = Component.text("hi", NamedTextColor.RED)
        for (version in Version.entries.filter { it.protocol > 0 }) {
            encode(SystemChatPacket(Component.text("hi"), overlay = false), version)
            encode(SystemChatPacket(styled, overlay = false), version)
            encode(DisconnectPacket(Component.text("bye")), version)
        }
        // 1.20.3+ plain text is a nameless NBT string root: tag 8, u16 length, UTF-8.
        val nbt = encode(DisconnectPacket(Component.text("bye")), Version.MINECRAFT_1_20_3)
        assertEquals(8, nbt.buf.readByte().toInt())
        assertEquals("bye", java.io.DataInputStream(io.netty.buffer.ByteBufInputStream(nbt.buf)).readUTF())
        assertEquals(0x0a, encode(DisconnectPacket(styled), Version.MINECRAFT_1_20_3).buf.readByte().toInt())
    }

    @Test
    fun `styled and plain children mixed in one component encode as a compound list on 1_20_3+`() {
        // Adventure writes {"extra":[{"color":"red","text":"Hi"}," there"],"text":""}: a mixed list.
        val mixed = Component.text().append(Component.text("Hi", NamedTextColor.RED), Component.text(" there")).build()
        for (version in Version.entries.filter { it.protocol > 0 }) {
            encode(SystemChatPacket(mixed, overlay = false), version)
        }

        val tag = encode(DisconnectPacket(mixed), Version.MINECRAFT_1_20_3).readCompoundTag(Version.MINECRAFT_1_20_3)
        val extra = tag.getList("extra")
        assertEquals("Hi", extra.getCompound(0).getString("text"))
        assertEquals("red", extra.getCompound(0).getString("color"))
        assertEquals(" there", extra.getCompound(1).getString("text"))
    }

    @Test
    fun `legacy chat adds a nil sender uuid from 1_16 and maps up to 1_18_2`() {
        val packet = LegacyChatPacket(Component.text("hi"), LegacyChatPacket.SYSTEM)
        assertEquals(0x02, play.idOf(packet, Version.MINECRAFT_1_8))
        assertEquals(0x0f, play.idOf(packet, Version.MINECRAFT_1_18_2))

        val v18 = encode(packet, Version.MINECRAFT_1_8)
        v18.readString()
        assertEquals(1, v18.buf.readByte().toInt())
        assertEquals(0, v18.buf.readableBytes())

        val v116 = encode(packet, Version.MINECRAFT_1_16)
        v116.readString()
        v116.buf.readByte()
        assertEquals(16, v116.buf.readableBytes(), "sender UUID")
    }

    @Test
    fun `legacy title actions shift down by one before 1_11`() {
        val times = LegacyTitlePacket(LegacyTitlePacket.Action.TIMES, times = intArrayOf(10, 70, 20))
        assertEquals(2, encode(times, Version.MINECRAFT_1_10).readVarInt())
        assertEquals(3, encode(times, Version.MINECRAFT_1_11).readVarInt())
        val subtitle = LegacyTitlePacket(LegacyTitlePacket.Action.SUBTITLE, Component.text("s"))
        assertEquals(1, encode(subtitle, Version.MINECRAFT_1_8).readVarInt())
    }

    @Test
    fun `sound encoding per version range`() {
        val sound = Sound.sound(Key.key("entity.experience_orb.pickup"), Sound.Source.UI, 1f, 1f)
        val packet = SoundPacket(sound, 1.0, 2.0, 3.0, seed = 42)

        val v18 = encode(packet, Version.MINECRAFT_1_8)
        assertEquals("entity.experience_orb.pickup", v18.readString(), "1.8 drops the namespace")
        assertEquals(8, v18.buf.readInt())
        v18.buf.skipBytes(8 + 4) // y, z, volume
        assertEquals(63, v18.buf.readUnsignedByte().toInt(), "1.8 pitch is a byte")
        assertEquals(0, v18.buf.readableBytes())

        val v19 = encode(packet, Version.MINECRAFT_1_9)
        assertEquals("minecraft:entity.experience_orb.pickup", v19.readString())
        assertEquals(0, v19.readVarInt(), "no ui category before 1.21.6: master")

        val modern = encode(packet, Version.MINECRAFT_1_21_6)
        assertEquals(0, modern.readVarInt(), "inline sound event")
        assertEquals("minecraft:entity.experience_orb.pickup", modern.readString())
        assertEquals(false, modern.buf.readBoolean())
        assertEquals(Sound.Source.UI.ordinal, modern.readVarInt())
        modern.buf.skipBytes(12 + 4 + 4)
        assertEquals(42L, modern.buf.readLong())
        assertEquals(0, modern.buf.readableBytes())

        assertEquals(0x29, play.idOf(packet, Version.MINECRAFT_1_8))
        assertEquals(0x5e, play.idOf(packet, Version.MINECRAFT_1_19_3))
    }
}
