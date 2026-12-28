package com.v2ray.ang.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TunnelHealthPolicyTest {

    @Test
    fun aTunnelIsNotRecoveredBeforeEveryProbeInTheWindowFailed() {
        assertFalse(TunnelHealthPolicy.shouldRecover(0))
        assertFalse(TunnelHealthPolicy.shouldRecover(1))
        assertFalse(TunnelHealthPolicy.shouldRecover(TunnelHealthPolicy.FAILURES_BEFORE_RECOVERY - 1))
    }

    @Test
    fun aTunnelIsRecoveredOnceTheFailedProbesReachTheThreshold() {
        assertTrue(TunnelHealthPolicy.shouldRecover(TunnelHealthPolicy.FAILURES_BEFORE_RECOVERY))
        assertTrue(TunnelHealthPolicy.shouldRecover(TunnelHealthPolicy.FAILURES_BEFORE_RECOVERY + 5))
    }

    @Test
    fun probesKeepTheShortIntervalWhileTheTunnelAnswers() {
        assertEquals(
            TunnelHealthPolicy.PROBE_INTERVAL_MS,
            TunnelHealthPolicy.nextProbeDelayMillis(lastRecoveryFailed = false)
        )
    }

    @Test
    fun aFailedRecoveryBacksOffInsteadOfReloadingEveryProbeInterval() {
        assertEquals(
            TunnelHealthPolicy.RECOVERY_RETRY_INTERVAL_MS,
            TunnelHealthPolicy.nextProbeDelayMillis(lastRecoveryFailed = true)
        )
        assertTrue(
            TunnelHealthPolicy.RECOVERY_RETRY_INTERVAL_MS > TunnelHealthPolicy.PROBE_INTERVAL_MS
        )
    }
}
