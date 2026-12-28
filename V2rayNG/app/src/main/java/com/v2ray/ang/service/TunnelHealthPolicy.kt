package com.v2ray.ang.service

/**
 * Deterministic rules for the tunnel health watchdog owned by `CoreServiceManager`.
 *
 * A running core can keep its outbound socket open while no traffic gets through, so the app looks
 * connected while every request times out. The watchdog probes the tunnel through the core itself
 * and reloads it once the tunnel has been dead for long enough to not be a momentary hiccup.
 */
object TunnelHealthPolicy {
    /** Time between two probes while the tunnel answers. */
    const val PROBE_INTERVAL_MS = 30_000L

    /**
     * Time before the next probe after a reload that did not restore the tunnel, or that could not
     * run at all. Longer than [PROBE_INTERVAL_MS] so an upstream outage does not reload the core
     * every probe interval.
     */
    const val RECOVERY_RETRY_INTERVAL_MS = 60_000L

    /** Consecutive failed probes that mean the tunnel is dead rather than briefly slow. */
    const val FAILURES_BEFORE_RECOVERY = 3

    fun shouldRecover(consecutiveFailures: Int): Boolean =
        consecutiveFailures >= FAILURES_BEFORE_RECOVERY

    fun nextProbeDelayMillis(lastRecoveryFailed: Boolean): Long =
        if (lastRecoveryFailed) RECOVERY_RETRY_INTERVAL_MS else PROBE_INTERVAL_MS
}
