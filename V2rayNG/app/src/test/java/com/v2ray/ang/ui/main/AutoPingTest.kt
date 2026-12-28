package com.v2ray.ang.ui.main

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.ServersCache
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AutoPingTest {

    private val interval = 10 * 60 * 1000L
    private val now = 1_000_000_000L

    private fun server(guid: String, delay: Long) =
        ServersCache(
            guid = guid,
            profile = ProfileItem(configType = EConfigType.VMESS, remarks = guid),
            testDelayMillis = delay
        )

    @Test
    fun aShownGroupStartsARunEvenBeforeAnyDelayExists() {
        assertTrue(
            shouldAutoPing(
                servers = listOf(server("a", 0L), server("b", 0L)),
                isTesting = false,
                nowMillis = now,
                lastAutoPingMillis = 0L,
                minIntervalMillis = interval
            )
        )
    }

    @Test
    fun knownDelaysAreRefreshedOnceTheIntervalPassed() {
        assertTrue(
            shouldAutoPing(
                servers = listOf(server("a", 120L), server("b", -1L)),
                isTesting = false,
                nowMillis = now,
                lastAutoPingMillis = now - interval,
                minIntervalMillis = interval
            )
        )
    }

    @Test
    fun aRunningTestIsNeverInterrupted() {
        assertFalse(
            shouldAutoPing(
                servers = listOf(server("a", 0L)),
                isTesting = true,
                nowMillis = now,
                lastAutoPingMillis = 0L,
                minIntervalMillis = interval
            )
        )
    }

    @Test
    fun theIntervalKeepsTabSwitchingFromRepeatingTheRun() {
        assertFalse(
            shouldAutoPing(
                servers = listOf(server("a", 0L)),
                isTesting = false,
                nowMillis = now,
                lastAutoPingMillis = now - interval + 1,
                minIntervalMillis = interval
            )
        )
    }

    @Test
    fun openingTheAppStartsARunWithoutWaitingForTheInterval() {
        assertTrue(
            shouldAutoPing(
                servers = listOf(server("a", 120L)),
                isTesting = false,
                nowMillis = now,
                lastAutoPingMillis = now,
                minIntervalMillis = interval,
                force = true
            )
        )
    }

    @Test
    fun aForcedRunNeverInterruptsARunningTest() {
        assertFalse(
            shouldAutoPing(
                servers = listOf(server("a", 120L)),
                isTesting = true,
                nowMillis = now,
                lastAutoPingMillis = now,
                minIntervalMillis = interval,
                force = true
            )
        )
    }

    @Test
    fun anEmptyGroupDoesNothing() {
        assertFalse(
            shouldAutoPing(
                servers = emptyList(),
                isTesting = false,
                nowMillis = now,
                lastAutoPingMillis = 0L,
                minIntervalMillis = interval
            )
        )
    }
}
