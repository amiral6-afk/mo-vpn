package com.v2ray.ang.ui.account

import com.v2ray.ang.dto.account.AccountErrorCode
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

/**
 * Client-side mirror of the account server rules plus display formatting.
 *
 * Kept free of Android APIs so the branches can be asserted by JVM unit tests. The server remains
 * authoritative; these checks only avoid a round trip for obviously invalid input.
 */
object AccountValidation {

    private val EMAIL = Regex(
        "^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?" +
            "(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$"
    )
    private val DIGITS = Regex("\\d+")
    private val CODE = Regex("\\d{6}")
    private val USERNAME = Regex("^[a-z0-9_]{3,24}$")

    private const val MIN_PASSWORD_LENGTH = 8
    private const val MAX_PASSWORD_LENGTH = 128
    private const val MIN_PHONE_DIGITS = 8
    private const val MAX_PHONE_DIGITS = 15

    private const val MB = 1024L * 1024L
    private const val GB = 1024L * MB
    private const val TB = 1024L * GB
    private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L

    /** How long the panel gives a fresh order to be paid before it closes it, in seconds. */
    const val PAYMENT_WINDOW_SECONDS = 20 * 60

    /** Lowercased email or digits-only phone, matching how the server stores identifiers. */
    fun normalizeIdentifier(raw: String): String {
        val value = raw.trim()
        if (value.contains('@')) return value.lowercase(Locale.ROOT)
        return value.replace(Regex("[^\\d]"), "").removePrefix("00")
    }

    /**
     * Lowercased email, digits-only phone or username. Used for sign-in and password reset, where
     * any of the three identifies the account.
     */
    fun normalizeLoginId(raw: String): String = raw.trim().lowercase(Locale.ROOT)

    /** True when the value can be an email, a phone number or a username. */
    fun validateLoginId(raw: String): AccountErrorCode? {
        val value = raw.trim()
        if (value.isEmpty()) return AccountErrorCode.INVALID_IDENTIFIER
        if (value.contains('@')) return validateIdentifier(value)
        val digits = normalizeIdentifier(value)
        if (digits.length in MIN_PHONE_DIGITS..MAX_PHONE_DIGITS) return null
        return validateUsername(value)
    }

    /** Usernames are 3-24 characters of lowercase letters, digits or underscore. */
    fun validateUsername(raw: String): AccountErrorCode? =
        if (USERNAME.matches(normalizeLoginId(raw))) null else AccountErrorCode.INVALID_USERNAME

    /** The repeated password must match exactly. */
    fun validatePasswordConfirmation(password: String, confirmation: String): AccountErrorCode? =
        if (password == confirmation) null else AccountErrorCode.PASSWORD_MISMATCH

    /** Returns the failure code, or null when the identifier can be sent to the server. */
    fun validateIdentifier(raw: String): AccountErrorCode? {
        val value = raw.trim()
        if (value.isEmpty()) return AccountErrorCode.INVALID_IDENTIFIER
        if (value.contains('@')) {
            return if (EMAIL.matches(value.lowercase(Locale.ROOT))) null
            else AccountErrorCode.INVALID_IDENTIFIER
        }
        val digits = normalizeIdentifier(value)
        return if (digits.length in MIN_PHONE_DIGITS..MAX_PHONE_DIGITS) null
        else AccountErrorCode.INVALID_IDENTIFIER
    }

    /** At least 8 characters and not digits only; the design's "exactly 8 digits" rule is rejected. */
    fun validatePassword(password: String): AccountErrorCode? = when {
        password.length < MIN_PASSWORD_LENGTH -> AccountErrorCode.WEAK_PASSWORD
        password.length > MAX_PASSWORD_LENGTH -> AccountErrorCode.WEAK_PASSWORD
        password.all { it.isDigit() } -> AccountErrorCode.WEAK_PASSWORD
        else -> null
    }

    /** One-time codes are exactly six digits. */
    fun validateCode(code: String): AccountErrorCode? =
        if (CODE.matches(code.trim())) null else AccountErrorCode.INVALID_CODE

    /** Whole days left until [expiresAtSeconds]; 0 when expired or unset. */
    fun daysRemaining(expiresAtSeconds: Long, nowMillis: Long): Int {
        if (expiresAtSeconds <= 0L) return 0
        val remainingMillis = expiresAtSeconds * 1000L - nowMillis
        if (remainingMillis <= 0L) return 0
        return ceil(remainingMillis.toDouble() / MILLIS_PER_DAY).toInt()
    }

    /**
     * Seconds left to pay an order before the panel closes it, rounded up so the bar starts full.
     *
     * [payableUntilSeconds] is the deadline the server enforces; a payload written before that
     * field existed falls back to the created time plus the panel's own window.
     */
    fun paymentSecondsLeft(
        createdAtSeconds: Long,
        payableUntilSeconds: Long,
        nowMillis: Long
    ): Int {
        val fallback = if (createdAtSeconds > 0L) createdAtSeconds + PAYMENT_WINDOW_SECONDS else 0L
        val deadline = if (payableUntilSeconds > 0L) payableUntilSeconds else fallback
        if (deadline <= 0L) return 0
        val remainingMillis = deadline * 1000L - nowMillis
        if (remainingMillis <= 0L) return 0
        return ((remainingMillis + 999L) / 1000L).toInt()
    }

    /**
     * Countdown text as `mm:ss` in the device's digits, so the two fields keep a stable width and
     * the figure reads like the rest of the localized screen.
     */
    fun countdown(seconds: Int, locale: Locale): String {
        val safe = seconds.coerceAtLeast(0)
        val digits = java.text.NumberFormat.getIntegerInstance(locale).apply {
            isGroupingUsed = false
            minimumIntegerDigits = 2
        }
        return "${digits.format(safe / 60)}:${digits.format(safe % 60)}"
    }

    /** A traffic counter split into a display value and a unit the UI localizes. */
    data class Traffic(val value: String, val unit: TrafficUnit)

    enum class TrafficUnit { MB, GB, TB }

    fun traffic(bytes: Long): Traffic {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= TB -> Traffic(format(safe / TB.toDouble(), 2), TrafficUnit.TB)
            safe >= GB -> Traffic(format(safe / GB.toDouble(), if (safe < 10L * GB) 1 else 0), TrafficUnit.GB)
            else -> Traffic(format(safe / MB.toDouble(), 1), TrafficUnit.MB)
        }
    }

    /** Uses a fixed locale so the grouping is identical on every device. */
    fun price(amount: Long): String = String.format(Locale.ROOT, "%,d", amount)

    private fun format(value: Double, decimals: Int): String =
        String.format(Locale.ROOT, "%.${decimals}f", value)

    /** True when a value can be opened in the browser instead of the subscription QR screen. */
    fun isSafeWebUrl(value: String?): Boolean {
        val url = value?.trim().orEmpty()
        return url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
    }

    /** True when the string is six digits, used by the OTP field to enable its action. */
    fun isCodeComplete(code: String): Boolean = DIGITS.matches(code) && code.length == 6
}
