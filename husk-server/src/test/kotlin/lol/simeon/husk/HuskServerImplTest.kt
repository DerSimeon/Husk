package lol.simeon.husk

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class HuskServerImplTest {
    private val server = HuskServerImpl("test")

    @Test
    fun `registered players are listed and found by uuid and case-insensitive name`() {
        val player = FakePlayer(username = "Notch")
        assertNull(server.register(player))

        assertEquals(listOf(player), server.players().toList())
        assertSame(player, server.player(player.uuid))
        assertSame(player, server.player("nOtCh"))
        assertNull(server.player("Jeb"))
    }

    @Test
    fun `unregister removes the player and empties the lookups`() {
        val player = FakePlayer()
        server.register(player)

        assertTrue(server.unregister(player))
        assertTrue(server.players().isEmpty())
        assertNull(server.player(player.uuid))
        assertFalse(server.unregister(player))
    }

    @Test
    fun `a second login with the same uuid replaces the first, whose late unregister is ignored`() {
        val first = FakePlayer()
        val second = FakePlayer(uuid = first.uuid)
        server.register(first)

        assertSame(first, server.register(second))
        assertFalse(server.unregister(first))
        assertSame(second, server.player(first.uuid))
    }
}
