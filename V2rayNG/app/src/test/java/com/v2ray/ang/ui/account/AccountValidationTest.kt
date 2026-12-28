package com.v2ray.ang.ui.account

import com.v2ray.ang.dto.account.AccountErrorCode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Locale

class AccountValidationTest {

    private val gb = 1024L * 1024L * 1024L
    private val dayMillis = 24L * 60L * 60L * 1000L

    @Test
    fun identifierNormalizationMatchesServerRules() {
        assertEquals("ali@example.com", AccountValidation.normalizeIdentifier("  Ali@Example.COM "))
        assertEquals("989121234567", AccountValidation.normalizeIdentifier("0098 912-123-4567"))
        assertEquals("989121234567", AccountValidation.normalizeIdentifier("+98 (912) 1234567"))
    }

    @Test
    fun identifierValidationRejectsEmptyAndMalformedValues() {
        assertEquals(AccountErrorCode.INVALID_IDENTIFIER, AccountValidation.validateIdentifier(""))
        assertEquals(AccountErrorCode.INVALID_IDENTIFIER, AccountValidation.validateIdentifier("   "))
        assertEquals(AccountErrorCode.INVALID_IDENTIFIER, AccountValidation.validateIdentifier("ali@"))
        assertEquals(AccountErrorCode.INVALID_IDENTIFIER, AccountValidation.validateIdentifier("ali@example"))
        assertEquals(AccountErrorCode.INVALID_IDENTIFIER, AccountValidation.validateIdentifier("1234567"))
        assertEquals(AccountErrorCode.INVALID_IDENTIFIER, AccountValidation.validateIdentifier("1234567890123456"))
        assertNull(AccountValidation.validateIdentifier("ali.rezaei@example.com"))
        assertNull(AccountValidation.validateIdentifier("+98 912 123 4567"))
    }

    @Test
    fun passwordNeedsEightCharactersAndANonDigit() {
        assertEquals(AccountErrorCode.WEAK_PASSWORD, AccountValidation.validatePassword(""))
        assertEquals(AccountErrorCode.WEAK_PASSWORD, AccountValidation.validatePassword("1234567"))
        assertEquals(AccountErrorCode.WEAK_PASSWORD, AccountValidation.validatePassword("12345678"))
        assertEquals(
            AccountErrorCode.WEAK_PASSWORD,
            AccountValidation.validatePassword("a".repeat(129))
        )
        assertNull(AccountValidation.validatePassword("1234abcd"))
        assertNull(AccountValidation.validatePassword("a".repeat(128)))
    }

    @Test
    fun codeMustBeExactlySixDigits() {
        assertNull(AccountValidation.validateCode("123456"))
        assertNull(AccountValidation.validateCode(" 123456 "))
        assertEquals(AccountErrorCode.INVALID_CODE, AccountValidation.validateCode("12345"))
    }

    @Test
    fun usernameRules() {
        assertNull(AccountValidation.validateUsername("ali_2026"))
        assertNull(AccountValidation.validateUsername("  ALI_2026 "))
        assertEquals(AccountErrorCode.INVALID_USERNAME, AccountValidation.validateUsername("ab"))
        assertEquals(AccountErrorCode.INVALID_USERNAME, AccountValidation.validateUsername("ali reza"))
        assertEquals(AccountErrorCode.INVALID_USERNAME, AccountValidation.validateUsername("ali-2026"))
        assertEquals(AccountErrorCode.INVALID_USERNAME, AccountValidation.validateUsername("a".repeat(25)))
    }

    @Test
    fun loginIdAcceptsEmailPhoneAndUsername() {
        assertNull(AccountValidation.validateLoginId("ali@example.com"))
        assertNull(AccountValidation.validateLoginId("+98 912 123 4567"))
        assertNull(AccountValidation.validateLoginId("ali_2026"))
        assertEquals(AccountErrorCode.INVALID_USERNAME, AccountValidation.validateLoginId("ab"))
        assertEquals(AccountErrorCode.INVALID_IDENTIFIER, AccountValidation.validateLoginId("  "))
    }

    @Test
    fun passwordConfirmationMustMatch() {
        assertNull(AccountValidation.validatePasswordConfirmation("1234abcd", "1234abcd"))
        assertEquals(
            AccountErrorCode.PASSWORD_MISMATCH,
            AccountValidation.validatePasswordConfirmation("1234abcd", "1234abce")
        )
        assertEquals(
            AccountErrorCode.PASSWORD_MISMATCH,
            AccountValidation.validatePasswordConfirmation("1234abcd", "")
        )
        assertEquals(AccountErrorCode.INVALID_CODE, AccountValidation.validateCode("1234567"))
        assertEquals(AccountErrorCode.INVALID_CODE, AccountValidation.validateCode("12345a"))
        assertFalse(AccountValidation.isCodeComplete("12345"))
        assertTrue(AccountValidation.isCodeComplete("123456"))
        assertFalse(AccountValidation.isCodeComplete("1234567"))
    }

    @Test
    fun daysRemainingRoundsUpAndNeverGoesNegative() {
        assertEquals(0, AccountValidation.daysRemaining(0L, 0L))
        assertEquals(0, AccountValidation.daysRemaining(-5L, 0L))
        assertEquals(1, AccountValidation.daysRemaining(dayMillis / 1000L, 0L))
        assertEquals(2, AccountValidation.daysRemaining(dayMillis / 1000L + 60L, 0L))
        assertEquals(1, AccountValidation.daysRemaining(dayMillis / 1000L, dayMillis / 2L))
        assertEquals(0, AccountValidation.daysRemaining(dayMillis / 1000L, dayMillis))
        assertEquals(0, AccountValidation.daysRemaining(dayMillis / 1000L, dayMillis * 2L))
    }

    @Test
    fun trafficPicksAUnitAndFixedDecimals() {
        assertEquals(AccountValidation.Traffic("0.0", AccountValidation.TrafficUnit.MB), AccountValidation.traffic(0L))
        assertEquals(
            AccountValidation.Traffic("512.0", AccountValidation.TrafficUnit.MB),
            AccountValidation.traffic(512L * 1024L * 1024L)
        )
        assertEquals(AccountValidation.Traffic("1.0", AccountValidation.TrafficUnit.GB), AccountValidation.traffic(gb))
        assertEquals(
            AccountValidation.Traffic("10", AccountValidation.TrafficUnit.GB),
            AccountValidation.traffic(10L * gb)
        )
        assertEquals(
            AccountValidation.Traffic("1.00", AccountValidation.TrafficUnit.TB),
            AccountValidation.traffic(1024L * gb)
        )
        assertEquals(
            AccountValidation.Traffic("0.0", AccountValidation.TrafficUnit.MB),
            AccountValidation.traffic(-1L)
        )
    }

    @Test
    fun priceUsesStableGrouping() {
        assertEquals("0", AccountValidation.price(0L))
        assertEquals("1,250,000", AccountValidation.price(1_250_000L))
    }

    @Test
    fun onlyHttpUrlsAreSafeToOpen() {
        assertTrue(AccountValidation.isSafeWebUrl("https://pay.example.com/order/1"))
        assertTrue(AccountValidation.isSafeWebUrl("HTTP://example.com"))
        assertFalse(AccountValidation.isSafeWebUrl(null))
        assertFalse(AccountValidation.isSafeWebUrl(""))
        assertFalse(AccountValidation.isSafeWebUrl("javascript:alert(1)"))
        assertFalse(AccountValidation.isSafeWebUrl("vless://example"))
        assertFalse(AccountValidation.isSafeWebUrl("example.com"))
    }

    @Test
    fun paymentTimeFollowsTheServerDeadline() {
        val created = 1_000_000L
        // A full window, its midpoint and half a second left, which still reads as one second.
        assertEquals(1200, AccountValidation.paymentSecondsLeft(created, created + 1200, created * 1000L))
        assertEquals(
            600,
            AccountValidation.paymentSecondsLeft(created, created + 1200, (created + 600) * 1000L)
        )
        assertEquals(
            1,
            AccountValidation.paymentSecondsLeft(created, created + 1200, (created + 1200) * 1000L - 500L)
        )
        // An older payload without the deadline field falls back to the panel's own window.
        assertEquals(1200, AccountValidation.paymentSecondsLeft(created, 0L, created * 1000L))
        // A closed order or a payload without times never counts below zero.
        assertEquals(
            0,
            AccountValidation.paymentSecondsLeft(created, created + 1200, (created + 1201) * 1000L)
        )
        assertEquals(0, AccountValidation.paymentSecondsLeft(0L, 0L, 5_000L))
    }

    @Test
    fun countdownKeepsTwoDigitFields() {
        assertEquals("02:05", AccountValidation.countdown(125, Locale.US))
        assertEquals("20:00", AccountValidation.countdown(1200, Locale.US))
        assertEquals("00:09", AccountValidation.countdown(9, Locale.US))
        assertEquals("00:00", AccountValidation.countdown(0, Locale.US))
        assertEquals("00:00", AccountValidation.countdown(-5, Locale.US))
    }
}
