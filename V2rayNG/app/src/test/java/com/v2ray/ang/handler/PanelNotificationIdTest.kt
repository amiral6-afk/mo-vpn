package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A panel broadcast must keep its own notification slot: two live messages sharing one id would
 * replace each other instead of stacking, which is what the old sequence modulo did.
 */
class PanelNotificationIdTest {

    @Test
    fun messagesBeyondAThousandSequencesKeepSeparateSlots() {
        assertNotEquals(
            PanelNotifier.notificationIdFor(null, 1),
            PanelNotifier.notificationIdFor(null, 1001)
        )
    }

    @Test
    fun theSameMessageKeepsItsSlotAcrossPolls() {
        assertEquals(
            PanelNotifier.notificationIdFor("n_12345", 7),
            PanelNotifier.notificationIdFor("n_12345", 7)
        )
    }

    @Test
    fun differentMessagesUseDifferentSlots() {
        assertNotEquals(
            PanelNotifier.notificationIdFor("n_1", 1),
            PanelNotifier.notificationIdFor("n_2", 2)
        )
    }

    @Test
    fun aSlotNeverFallsBelowTheReservedBase() {
        assertTrue(PanelNotifier.notificationIdFor("n_1", 1) >= AppConfig.PANEL_NOTIFICATION_ID_BASE)
        assertTrue(PanelNotifier.notificationIdFor(null, Long.MAX_VALUE) >= AppConfig.PANEL_NOTIFICATION_ID_BASE)
    }
}
