package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Every live check is a request the panel answers, so a quiet outbox must slow the loop down and a
 * delivered message must bring it back to the fast interval.
 */
class PanelLiveIntervalTest {

    @Test
    fun `an empty poll doubles the wait`() {
        assertEquals(120_000L, PanelNotifier.nextLiveInterval(60_000L, delivered = 0))
    }

    @Test
    fun `the idle wait never grows past five minutes`() {
        assertEquals(
            PanelNotifier.LIVE_IDLE_INTERVAL_MILLIS,
            PanelNotifier.nextLiveInterval(PanelNotifier.LIVE_IDLE_INTERVAL_MILLIS, delivered = 0)
        )
        assertEquals(
            PanelNotifier.LIVE_IDLE_INTERVAL_MILLIS,
            PanelNotifier.nextLiveInterval(240_000L, delivered = 0)
        )
    }

    @Test
    fun `a delivered message returns to the fast interval`() {
        assertEquals(60_000L, PanelNotifier.nextLiveInterval(300_000L, delivered = 1))
    }
}
