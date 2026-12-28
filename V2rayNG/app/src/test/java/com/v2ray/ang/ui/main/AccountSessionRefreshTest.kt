package com.v2ray.ang.ui.main

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * `/me` used to run on every resume, so switching between the main screen and a dialog repeated the
 * call; the interval keeps one a minute while a new or ended session still checks at once.
 */
class AccountSessionRefreshTest {

    @Test
    fun `the first check always happens`() {
        assertTrue(shouldRefreshAccountSession(lastLoadAtMs = 0L, nowMs = 5_000L))
    }

    @Test
    fun `a resume right after a check reuses the payload`() {
        assertFalse(shouldRefreshAccountSession(lastLoadAtMs = 1_000L, nowMs = 1_000L + 59_999L))
    }

    @Test
    fun `a resume after the interval asks the panel again`() {
        assertTrue(shouldRefreshAccountSession(lastLoadAtMs = 1_000L, nowMs = 1_000L + 60_000L))
    }

    @Test
    fun `a forced check ignores the interval`() {
        assertTrue(shouldRefreshAccountSession(lastLoadAtMs = 1_000L, nowMs = 1_001L, force = true))
    }
}
