package lol.simeon.husk.root

import lol.simeon.husk.api.HuskServer
import lol.simeon.husk.api.RootContext
import lol.simeon.husk.api.RootDescriptor
import lol.simeon.husk.api.event.EventBus
import lol.simeon.husk.api.scheduler.Scheduler
import java.util.logging.Logger

internal class RootContextImpl(
    override val server: HuskServer,
    override val logger: Logger,
    override val events: EventBus,
    override val scheduler: Scheduler,
    override val descriptor: RootDescriptor,
) : RootContext
