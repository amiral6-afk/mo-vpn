package com.v2ray.ang.ui.main

import com.v2ray.ang.dto.account.AccountOrder
import com.v2ray.ang.dto.account.AccountUser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The purchase card on the main pages follows `openOrder`; the order stays in progress until the
 * owner delivers the subscription link from the panel.
 */
class AccountWaitingTest {

    @Test
    fun guestAndSettledAccountsHaveNoCard() {
        assertNull(waitingFrom(null))
        assertNull(waitingFrom(AccountUser(id = "u1")))
        assertNull(
            waitingFrom(
                AccountUser(
                    id = "u1",
                    openOrder = AccountOrder(id = "o1", status = AccountOrder.STATUS_PAID)
                )
            )
        )
    }

    @Test
    fun aReceiptUnderReviewWaitsOnlyForTheLink() {
        val waiting = waitingFrom(
            AccountUser(
                id = "u1",
                workingHours = " ۹:۰۰ تا ۲۳:۰۰ ",
                delayBonusGbPerHour = 1,
                openOrder = AccountOrder(
                    id = "o1",
                    status = AccountOrder.STATUS_AWAITING_REVIEW,
                    bonusGb = 3
                )
            )
        )
        assertTrue(waiting!!.awaitingDelivery)
        assertEquals(3, waiting.bonusGb)
        assertEquals(1, waiting.bonusGbPerHour)
        assertEquals("۹:۰۰ تا ۲۳:۰۰", waiting.workingHours)
    }

    @Test
    fun anOrderWithoutAReceiptStillAsksTheCustomerToPay() {
        val waiting = waitingFrom(
            AccountUser(
                id = "u1",
                workingHours = "   ",
                delayBonusGbPerHour = 1,
                openOrder = AccountOrder(id = "o1", status = AccountOrder.STATUS_PENDING)
            )
        )
        assertFalse(waiting!!.awaitingDelivery)
        assertEquals(0, waiting.bonusGb)
        // The delay promise belongs after the receipt, not on the "pay now" card.
        assertEquals(0, waiting.bonusGbPerHour)
        assertNull(waiting.workingHours)
    }

    @Test
    fun negativeBonusValuesFromAnOlderServerAreClamped() {
        val waiting = waitingFrom(
            AccountUser(
                id = "u1",
                delayBonusGbPerHour = -2,
                openOrder = AccountOrder(
                    id = "o1",
                    status = AccountOrder.STATUS_REJECTED,
                    bonusGb = -5
                )
            )
        )
        assertEquals(0, waiting!!.bonusGb)
        assertEquals(0, waiting.bonusGbPerHour)
    }
}
