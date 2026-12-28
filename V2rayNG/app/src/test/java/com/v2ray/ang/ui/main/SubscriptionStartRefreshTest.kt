package com.v2ray.ang.ui.main

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SubscriptionStartRefreshTest {

    private val now = 1_000_000_000L

    @Test
    fun theFirstStartAlwaysDownloadsTheStoredFeed() {
        assertTrue(shouldRefreshSubscriptionOnStart(now, lastRefreshMillis = 0L))
    }

    @Test
    fun aQuickSecondStartReusesTheDownload() {
        assertFalse(shouldRefreshSubscriptionOnStart(now, lastRefreshMillis = now - 1_000L))
    }

    @Test
    fun openingTheAppLaterDownloadsAgain() {
        assertTrue(shouldRefreshSubscriptionOnStart(now, lastRefreshMillis = now - AUTO_REFRESH_INTERVAL_MS))
    }
}
