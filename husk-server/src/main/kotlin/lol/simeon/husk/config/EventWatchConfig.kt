package lol.simeon.husk.config

/**
 * Diagnostics for root event handlers; both are off (0) by default.
 *
 * [hangWarningMs]: warn, with the handler thread's stack, when one handler runs longer than this.
 * [backlogWarning]: warn when a root has more than this many events queued but not yet handled,
 * i.e. events pile up (and stay in memory) faster than the root gets through them.
 */
data class EventWatchConfig(
    val hangWarningMs: Long = 0,
    val backlogWarning: Int = 0,
)
