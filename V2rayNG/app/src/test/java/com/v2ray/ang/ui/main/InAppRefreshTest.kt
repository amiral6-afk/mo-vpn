package com.v2ray.ang.ui.main

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InAppRefreshTest {

    @Test
    fun `the first load always happens`() {
        assertTrue(shouldRefreshInAppContent(lastLoadAtMs = 0L, nowMs = 5_000L))
    }

    @Test
    fun `a resume right after a load reuses the loaded content`() {
        assertFalse(
            shouldRefreshInAppContent(
                lastLoadAtMs = 1_000L,
                nowMs = 1_000L + IN_APP_REFRESH_MIN_INTERVAL_MS - 1
            )
        )
    }

    @Test
    fun `a resume after the interval asks the panel again`() {
        assertTrue(
            shouldRefreshInAppContent(
                lastLoadAtMs = 1_000L,
                nowMs = 1_000L + IN_APP_REFRESH_MIN_INTERVAL_MS
            )
        )
    }

    @Test
    fun `a forced refresh ignores the interval`() {
        assertTrue(shouldRefreshInAppContent(lastLoadAtMs = 1_000L, nowMs = 1_001L, force = true))
    }
}
