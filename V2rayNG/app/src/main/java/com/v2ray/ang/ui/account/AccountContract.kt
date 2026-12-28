package com.v2ray.ang.ui.account

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.v2ray.ang.dto.AppAd
import com.v2ray.ang.dto.account.AccountDiscount
import com.v2ray.ang.dto.account.AccountErrorCode
import com.v2ray.ang.dto.account.AccountOrder
import com.v2ray.ang.dto.account.AccountPlan
import com.v2ray.ang.dto.account.AccountResetChannel
import com.v2ray.ang.dto.account.AccountResetDelivery
import com.v2ray.ang.dto.account.AccountSession
import com.v2ray.ang.dto.account.AccountUser
import com.v2ray.ang.dto.account.AppRelease
import com.v2ray.ang.dto.account.PanelNotification
import com.v2ray.ang.dto.account.PaymentInfo
import com.v2ray.ang.dto.account.SupportMessage

/**
 * Screens owned by the account entry point. The account server address is fixed at build time, so
 * there is no setup screen: an install always talks to the server compiled into it.
 */
enum class AccountScreen {
    SIGN_IN, REGISTER, REGISTER_DONE, RESET, ACCOUNT, PLANS, PAYMENT, SUPPORT, INVITE,
    INBOX, ORDERS, SECURITY
}

/** One-shot notices that are not errors. */
enum class AccountNotice {
    CODE_SENT,
    ORDER_CREATED,
    PAYMENT_UNAVAILABLE,
    RECEIPT_SENT,
    ORDER_CLOSED,
    SIGNED_OUT,
    INVITE_APPLIED,
    PASSWORD_CHANGED,
    SESSION_REVOKED,
    SERVICE_SELECTED
}

/**
 * One subscription the device holds, listed on the account page as a service to switch to.
 *
 * The id is the subscription group id the app already stores, never a list position, and [active]
 * marks the group the main screen connects with.
 */
data class AccountService(
    val id: String,
    val name: String,
    val active: Boolean
)

/**
 * Immutable account screen state. Field errors and failures are transported as
 * [AccountErrorCode] so the UI owns localization and this state stays testable off-device.
 * [ready] stays false until the saved server address and session have been restored.
 */
data class AccountUiState(
    val screen: AccountScreen = AccountScreen.SIGN_IN,
    val ready: Boolean = false,
    val signedIn: Boolean = false,
    val serverAddress: String? = null,
    /** Promotional cards for the purchase and account screens, filtered by placement in the UI. */
    val ads: List<AppAd> = emptyList(),
    val identifier: String = "",
    val username: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val newPassword: String = "",
    val code: String = "",
    /** Delivery apps the panel offers for a reset code; empty until the customer asks for one. */
    val resetChannels: List<AccountResetChannel> = emptyList(),
    /** App the customer picked; null until channels are loaded. */
    val resetChannel: String? = null,
    /** Where a chat app should send the code; typed on the reset screen and never stored. */
    val resetDestination: String = "",
    /** Delivery state of the live reset code; the code fields wait for [AccountResetDelivery.isSent]. */
    val resetDelivery: AccountResetDelivery? = null,
    /** True while the panel's channel list is loading. */
    val resetChannelsLoading: Boolean = false,
    /** Optional invite code typed on the success screen, uppercase like the server stores it. */
    val inviteCode: String = "",
    /** Failure of the last invite-code submission; kept apart from [error]. */
    val inviteError: AccountErrorCode? = null,
    val isLoading: Boolean = false,
    val user: AccountUser? = null,
    val plans: List<AccountPlan> = emptyList(),
    /** What the customer typed in the discount field, kept uppercase like the server stores it. */
    val discountDraft: String = "",
    /** Code the server accepted; attached to the next order and previewed on every plan price. */
    val discount: AccountDiscount? = null,
    /** Result of the last code check, kept apart from [error] so the plan list stays usable. */
    val discountError: AccountErrorCode? = null,
    /** True while `POST /discounts/check` is in flight. */
    val discountChecking: Boolean = false,
    val error: AccountErrorCode? = null,
    val notice: AccountNotice? = null,
    val paymentUrl: String? = null,
    val resendRemaining: Int = 0,
    /** Order being paid or reviewed on [AccountScreen.PAYMENT]. */
    val activeOrder: AccountOrder? = null,
    /** Owner card and notes; null until `GET /payment/info` succeeds. */
    val payment: PaymentInfo? = null,
    /** False until the user confirms the notes; the card number is not rendered before that. */
    val paymentCardRevealed: Boolean = false,
    /** Seconds left before the server-configured notes count as read; the button waits for 0. */
    val paymentReadSecondsRemaining: Int = 0,
    /** True once the notes dialog was ticked and confirmed; the dialog never reopens by itself. */
    val paymentNotesAccepted: Boolean = false,
    /** True while the notes dialog covers the checkout, before the card number may be shown. */
    val paymentNotesDialog: Boolean = false,
    /** Seconds left before the panel closes the unpaid order; drives the checkout time bar. */
    val paymentSecondsRemaining: Int = 0,
    /**
     * Usage the installed subscription link reports. It is the source of the traffic figures, since
     * the panel does not count traffic; null until a link has been pulled at least once.
     */
    val subscriptionUsage: com.v2ray.ang.dto.entities.SubscriptionUsageInfo? = null,
    /** Subscriptions on this device, each one a service the customer can switch to. */
    val services: List<AccountService> = emptyList(),
    /** Support chat, oldest message first; empty until the support screen has loaded it. */
    val supportMessages: List<SupportMessage> = emptyList(),
    /** Message the customer is writing in the support chat. */
    val supportDraft: String = "",
    /** Message the next chat send quotes, or null for a normal message. */
    val supportReplyToId: String? = null,
    /** True while `POST /support` is in flight. */
    val supportSending: Boolean = false,
    /** True while support is writing in the open chat; refreshed with the conversation. */
    val supportTyping: Boolean = false,
    /** Pictures of the chat, decoded off the main thread and keyed by message id. */
    val supportImages: Map<String, ImageBitmap> = emptyMap(),
    /** True while a picture is being prepared and sent. */
    val supportUploading: Boolean = false,
    /**
     * True when the last refresh failed and the page shows the cached account instead. The mark
     * clears as soon as a refresh reaches the panel again.
     */
    val offline: Boolean = false,
    /** Broadcasts the panel sent this account, newest first; loaded by the inbox screen. */
    val notifications: List<PanelNotification> = emptyList(),
    val notificationsLoading: Boolean = false,
    /** Every order of this account, newest first. */
    val orders: List<AccountOrder> = emptyList(),
    val ordersLoading: Boolean = false,
    /** Devices signed in to this account. */
    val sessions: List<AccountSession> = emptyList(),
    val sessionsLoading: Boolean = false,
    val currentPasswordDraft: String = "",
    val newPasswordDraft: String = "",
    val confirmNewPasswordDraft: String = "",
    val passwordChanging: Boolean = false,
    /** Update card the panel publishes; null until it has been read. */
    val appRelease: AppRelease? = null,
    val isUploading: Boolean = false
) {
    val hasSession: Boolean get() = user != null
}

/** Everything the account screen can be asked to do. */
sealed interface AccountAction {
    /** An ad on the account or plans screen reached the screen; the panel counts a view. */
    data class AdShown(val adId: String) : AccountAction
    data class UpdateIdentifier(val value: String) : AccountAction
    data class UpdateUsername(val value: String) : AccountAction
    data class UpdatePassword(val value: String) : AccountAction
    data class UpdateConfirmPassword(val value: String) : AccountAction
    data class UpdateNewPassword(val value: String) : AccountAction
    data class UpdateCode(val value: String) : AccountAction
    data class UpdateInviteCode(val value: String) : AccountAction
    data object OpenSignIn : AccountAction
    data object OpenRegister : AccountAction
    data object OpenReset : AccountAction
    data object SignIn : AccountAction
    data object Register : AccountAction
    /** Sends the invite code typed on the "account created" screen. */
    data object ApplyInviteCode : AccountAction
    /** Continues to the account page without an invite code. */
    data object SkipInviteCode : AccountAction
    /** Asks the panel which apps can receive the code, instead of sending it straight away. */
    data object RequestResetCode : AccountAction
    /** Sends the code through the selected app. */
    data object SendResetCode : AccountAction
    data class SelectResetChannel(val channel: String) : AccountAction
    /** Types the Telegram username or WhatsApp number a chat app should send the code to. */
    data class UpdateResetDestination(val destination: String) : AccountAction
    /** Re-reads the delivery state while the code is on its way. */
    data object RefreshResetDelivery : AccountAction
    data object ResetPassword : AccountAction
    data object ResendCode : AccountAction
    data object Refresh : AccountAction
    /** Makes this subscription group the service the main screen connects with. */
    data class SelectService(val id: String) : AccountAction
    data object OpenPlans : AccountAction
    data object RefreshPlans : AccountAction
    data object OpenSupport : AccountAction
    /** Re-reads the support chat while its screen is open. */
    data object RefreshSupport : AccountAction
    data class UpdateSupportDraft(val value: String) : AccountAction
    data object SendSupportMessage : AccountAction
    /** Sends one picture with the current draft as its caption. */
    data class AttachSupportImage(val uri: Uri) : AccountAction
    /** Answers the message with this id; the composer shows it as a quote. */
    data class ReplySupportMessage(val messageId: String) : AccountAction
    data object CancelSupportReply : AccountAction
    /** Toggles this account's own reaction with [emoji] on one message. */
    data class ReactSupportMessage(val messageId: String, val emoji: String) : AccountAction
    /** Opens the invite section: this account's share code and the people it brought in. */
    data object OpenInvite : AccountAction
    data object OpenInbox : AccountAction
    /** Re-reads the inbox. [silent] is the open screen's poll: no spinner and no error banner. */
    data class RefreshNotifications(val silent: Boolean = false) : AccountAction
    data object OpenOrders : AccountAction
    /** Re-reads the order list. [silent] is the open screen's poll: no spinner and no error. */
    data class RefreshOrders(val silent: Boolean = false) : AccountAction
    data object OpenSecurity : AccountAction
    /** Re-reads the device list. [silent] is the open screen's poll: no spinner and no error. */
    data class RefreshSessions(val silent: Boolean = false) : AccountAction
    /** Ends one signed-in device; revoking this one signs the app out. */
    data class RevokeSession(val sessionId: String) : AccountAction
    data class UpdateCurrentPassword(val value: String) : AccountAction
    data class UpdateNewPasswordDraft(val value: String) : AccountAction
    data class UpdateConfirmNewPassword(val value: String) : AccountAction
    data object ChangePassword : AccountAction
    data class Purchase(val planId: String) : AccountAction
    data class UpdateDiscountCode(val value: String) : AccountAction
    /** Asks the server to validate the typed code. */
    data object ApplyDiscount : AccountAction
    /** Forgets the applied code so the next order is priced without it. */
    data object ClearDiscount : AccountAction
    /** Opens the active or open order, or the plan list when there is none. */
    data object OpenPayment : AccountAction
    /** Confirms the ticked notes; only after this is the card number rendered. */
    data object AcceptNotes : AccountAction
    /** Reopens the notes dialog after it was left. */
    data object OpenNotes : AccountAction
    /** Leaves the dialog without confirming; the card stays hidden until it is confirmed. */
    data object CloseNotes : AccountAction
    data object RefreshPaymentInfo : AccountAction
    data class UploadReceipt(val uri: Uri) : AccountAction
    /** Re-reads the order stage. [silent] skips the global progress bar for automatic refresh. */
    data class RefreshOrder(val silent: Boolean = false) : AccountAction
    /** Closes the active purchase so it can no longer be paid. */
    data object CancelOrder : AccountAction
    data object SignOut : AccountAction
    data object ConsumePaymentUrl : AccountAction
    data object DismissError : AccountAction
    data object DismissNotice : AccountAction
    data object Back : AccountAction
}