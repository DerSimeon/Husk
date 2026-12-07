package lol.simeon.husk.proxy

import lol.simeon.husk.FakePlayer
import lol.simeon.husk.api.proxy.BungeeCord
import lol.simeon.mycelium.Version
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import kotlin.test.Test
import kotlin.test.assertEquals

class BungeeCordTest {
    @Test
    fun `connect uses the legacy channel before 1_13 and the namespaced one after`() {
        val old = FakePlayer(protocolVersion = Version.MINECRAFT_1_12_2)
        val new = FakePlayer(protocolVersion = Version.MINECRAFT_1_13)
        BungeeCord.connect(old, "lobby")
        BungeeCord.connect(new, "lobby")

        assertEquals("BungeeCord", old.pluginMessages.single().first)
        assertEquals("bungeecord:main", new.pluginMessages.single().first)
        val data = DataInputStream(ByteArrayInputStream(new.pluginMessages.single().second))
        assertEquals("Connect", data.readUTF())
        assertEquals("lobby", data.readUTF())
        assertEquals(0, data.available())
    }
}
