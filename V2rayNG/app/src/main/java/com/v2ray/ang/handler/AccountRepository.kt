package com.v2ray.ang.handler

import com.v2ray.ang.dto.account.AccountAuth
import com.v2ray.ang.dto.account.AccountDiscount
import com.v2ray.ang.dto.account.AccountOrder
import com.v2ray.ang.dto.account.AccountPlan
import com.v2ray.ang.dto.account.AccountResult
import com.v2ray.ang.dto.account.AccountResetChannel
import com.v2ray.ang.dto.account.AccountResetDelivery
import com.v2ray.ang.dto.account.AccountSession
import com.v2ray.ang.dto.account.AccountUser
import com.v2ray.ang.dto.account.AppRelease
import com.v2ray.ang.dto.account.NotificationPage
import com.v2ray.ang.dto.account.PaymentInfo
import com.v2ray.ang.dto.account.SupportMessage
import com.v2ray.ang.dto.account.SupportThread

/**
 * Narrow seam over [AccountManager].
 *
 * It exists so [com.v2ray.ang.ui.account.AccountViewModel] state transitions can be asserted in
 * JVM tests without the network, MMKV, or the Android Keystore. [AccountManager] remains the only
 * production implementation and the only owner of the API base and the session token.
 */
interface AccountRepository {

    /** API base compiled into the app, or null when this build has none. */
    suspend fun apiBase(): String?

    /** True when a session token is available for the current server. */
    suspend fun hasSession(): Boolean

    /** Forgets the local session without contacting the server. */
    suspend fun signOut()

    /** Apps the panel can deliver a reset code through, with the masked destination of each. */
    suspend fun resetChannels(identifier: String): AccountResult<List<AccountResetChannel>>

    /**
     * Asks for a reset code through [channel]; the panel delivers it in the background. A chat app
     * is told [destination] (Telegram username or WhatsApp number), which the panel never stores.
     */
    suspend fun requestResetCode(
        identifier: String,
        channel: String,
        destination: String?
    ): AccountResult<AccountResetDelivery>

    /** Current delivery state of the live reset code; the code itself never comes back. */
    suspend fun resetDeliveryStatus(identifier: String): AccountResult<AccountResetDelivery?>

    /** [inviteCode] is optional; null registers an account without an inviter. */
    suspend fun register(
        identifier: String,
        username: String,
        password: String,
        inviteCode: String? = null
    ): AccountResult<AccountAuth>

    suspend fun login(identifier: String, password: String): AccountResult<AccountAuth>

    /** Links an invite code to the signed-in account; only possible before its first paid order. */
    suspend fun applyInvite(code: String): AccountResult<AccountUser>

    /** Replaces a forgotten password with [password] after verifying the mailed code. */
    suspend fun resetPassword(identifier: String, code: String, password: String): AccountResult<AccountAuth>

    suspend fun logout()

    suspend fun me(): AccountResult<AccountUser>

    /** Promotional cards the panel publishes for this app version; public, no session needed. */
    suspend fun ads(): AccountResult<List<com.v2ray.ang.dto.AppAd>>

    /** One "seen" impression for an ad, sent at most once per app run. */
    suspend fun reportAdView(id: String)

    /** One "seen" impression for an in-app message, sent at most once per app run. */
    suspend fun reportMessageView(id: String)

    /**
     * Last account payload the panel returned, kept so the account page can show it while the
     * panel is unreachable. Null before the first successful load or after signing out.
     */
    suspend fun cachedUser(): AccountUser?

    /** Stores or clears that offline copy; null clears it. */
    suspend fun saveCachedUser(user: AccountUser?)

    /** Devices signed in to this account, newest activity first. */
    suspend fun sessions(): AccountResult<List<AccountSession>>

    /** Ends one device's session and returns what is left; the current one signs this app out. */
    suspend fun revokeSession(sessionId: String): AccountResult<List<AccountSession>>

    /** Replaces the password after proving the old one; other devices are signed out. */
    suspend fun changePassword(currentPassword: String, password: String): AccountResult<Unit>

    /** Update card the panel publishes; [AppRelease.versionCode] 0 means none. */
    suspend fun appRelease(): AccountResult<AppRelease>

    /** Every order of this account, newest first. */
    suspend fun orders(): AccountResult<List<AccountOrder>>

    /** Support chat of the signed-in account, oldest message first, with unread and typing state. */
    suspend fun supportThread(): AccountResult<SupportThread>

    /** A live "typing…" ping; the panel shows it in its chat for a few seconds. */
    suspend fun sendSupportTyping()

    /** Sends one picture with an optional caption, quoting [replyToId] when answering a message. */
    suspend fun sendSupportImage(
        bytes: ByteArray,
        mime: String,
        text: String,
        replyToId: String? = null
    ): AccountResult<List<SupportMessage>>

    /** Bytes of one chat picture; only a message of this account's own chat is served. */
    suspend fun supportImage(messageId: String): AccountResult<ByteArray>

    /**
     * Sends one chat message, quoting [replyToId] when it answers an earlier message, and returns
     * the conversation as the server now stores it.
     */
    suspend fun sendSupportMessage(
        text: String,
        replyToId: String? = null
    ): AccountResult<List<SupportMessage>>

    /** Adds or removes this account's reaction on one message; the server answers with the chat. */
    suspend fun toggleSupportReaction(messageId: String, emoji: String): AccountResult<List<SupportMessage>>

    /** Panel broadcasts newer than [since], polled by the background notification task. */
    suspend fun notifications(since: Long): AccountResult<NotificationPage>

    suspend fun plans(): AccountResult<List<AccountPlan>>

    /** Validates a discount code for one plan and returns the percent it takes off. */
    suspend fun checkDiscount(code: String, planId: String): AccountResult<AccountDiscount>

    /** Creates the order; [discountCode] is optional and always priced again by the server. */
    suspend fun createOrder(planId: String, discountCode: String? = null): AccountResult<AccountOrder>

    /** Owner card and the notes shown before the card number. */
    suspend fun paymentInfo(): AccountResult<PaymentInfo>

    /** Current stage of one order owned by the signed-in user. */
    suspend fun order(orderId: String): AccountResult<AccountOrder>

    /** Sends one already compressed receipt image for [orderId]. */
    suspend fun uploadReceipt(orderId: String, bytes: ByteArray, mime: String): AccountResult<AccountOrder>

    /** Closes the customer's own order so it can no longer be paid or reviewed. */
    suspend fun cancelOrder(orderId: String): AccountResult<AccountOrder>
}