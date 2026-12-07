package lol.simeon.husk.root

import lol.simeon.husk.HuskServerImpl
import lol.simeon.husk.api.Root
import lol.simeon.husk.api.RootContext
import lol.simeon.husk.api.RootDescriptor
import lol.simeon.husk.event.EventBusImpl
import lol.simeon.husk.scheduler.SchedulerImpl
import java.net.URL
import java.net.URLClassLoader
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

class RootManagerTest {
    private val enabled = mutableListOf<String>()

    private fun root(name: String, tag: String = name) = LoadedRoot(
        object : Root {
            override fun onEnable(context: RootContext) {
                enabled += tag
            }
        },
        RootDescriptor(name, "Main", "1.0", null),
        URLClassLoader(arrayOf<URL>()),
    )

    @Test
    fun `a root named like the server or an earlier root is not enabled`() {
        SchedulerImpl().use { scheduler ->
            val manager = RootManager(HuskServerImpl("test"), EventBusImpl { Executor(Runnable::run) }, scheduler)

            manager.enableAll(listOf(root("server"), root("a", "first a"), root("a", "second a"), root("b")))

            assertEquals(listOf("first a", "b"), enabled)
        }
    }
}
