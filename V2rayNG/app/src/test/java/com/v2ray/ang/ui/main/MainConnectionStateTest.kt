package com.v2ray.ang.ui.main

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The connection bar shows how long the session has run and the home section shows why it failed.
 * Both come from the running-state transition, so the clock must start once and the error must
 * survive a stop but not a live connection.
 */
class MainConnectionStateTest {

    @Test
    fun `the session clock starts when the service becomes running`() {
        val state = MainUiState().withRunningState(running = true, nowMillis = 1_000L)

        assertEquals(1_000L, state.connectedSinceMillis)
    }

    @Test
    fun `a later running update keeps the first start time`() {
        val started = MainUiState().withRunningState(running = true, nowMillis = 1_000L)
        val updated = started.withRunningState(running = true, nowMillis = 9_000L)

        assertEquals(1_000L, updated.connectedSinceMillis)
    }

    @Test
    fun `a stop clears the session clock`() {
        val started = MainUiState().withRunningState(running = true, nowMillis = 1_000L)
        val stopped = started.withRunningState(running = false, nowMillis = 9_000L)

        assertNull(stopped.connectedSinceMillis)
    }

    @Test
    fun `a failed start keeps its reason`() {
        val state = MainUiState(lastError = "Core exited")
            .withRunningState(running = false, nowMillis = 1_000L)

        assertEquals("Core exited", state.lastError)
    }

    @Test
    fun `a live connection clears the error`() {
        val state = MainUiState(lastError = "Core exited")
            .withRunningState(running = true, nowMillis = 1_000L)

        assertNull(state.lastError)
    }

    @Test
    fun `the session time reads as minutes and seconds under an hour`() {
        assertEquals("00:59", formatSessionTime(59_000L))
    }

    @Test
    fun `the session time adds hours after sixty minutes`() {
        assertEquals("1:02:03", formatSessionTime(3_723_000L))
    }

    @Test
    fun `a negative session time clamps to zero`() {
        assertEquals("00:00", formatSessionTime(-5_000L))
    }
}
