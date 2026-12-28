package com.v2ray.ang.dto.account

/**
 * Account payloads returned by the MO VPN account API (`/api/v1`).
 *
 * Every field is nullable with a default because the values come from a remote service that may
 * be older than the app. Missing data renders as "unavailable" instead of crashing.
 */
data class AccountUser(
    val id: String? = null,
    val identifierMasked: String? = null,
    val kind: String? = null,
    val status: String? = null,
    val createdAt: Long = 0,
    val plan: AccountPlanState? = null,
    val subscriptionUrl: String? = null,
    /** The panel saved a link for this account but cannot read it back: nothing will arrive. */
    val linkBroken: Boolean = false,
    /** Latest order that still needs the user: pending, awaiting review or rejected. */
    val openOrder: AccountOrder? = null,
    val support: AccountSupport? = null,
    /** Owner's working hours, shown while an order waits for its subscription link. */
    val workingHours: String? = null,
    /** Free gigabytes the server grants for each hour of delay; 0 disables the promise. */
    val delayBonusGbPerHour: Int = 0,
    /** This account's own share code and the rewards its invites earned. */
    val invite: AccountInvite? = null,
    /** Support replies the customer has not opened yet; badges the support entry. */
    val supportUnread: Int = 0
) {
    val isActive: Boolean get() = status == STATUS_ACTIVE

    companion object {
        const val STATUS_ACTIVE = "active"
        const val STATUS_BLOCKED = "blocked"
    }
}

/**
 * Invite code of the signed-in account plus what it produced. Each successful invite (an invited
 * friend who paid at least once) earns one coupon of [percent] off a single purchase, and an
 * invited account gets [firstOrderPercent] off its first purchase.
 */
data class AccountInvite(
    val code: String = "",
    /** Accounts that registered with this code. */
    val invited: Int = 0,
    /** Those of them that already paid at least one order. */
    val successful: Int = 0,
    /** Coupons ready to use, one per successful invite not spent yet. */
    val rewards: Int = 0,
    /** Percent one earned coupon takes off a single order. */
    val percent: Int = 0,
    /** Percent off this account's first order; 0 once that order is paid or reserved. */
    val firstOrderPercent: Int = 0,
    /** Masked account that invited this user, or null for an account registered without a code. */
    val invitedBy: String? = null,
    /** Accounts this code brought in, oldest first; the invite screen lists them by name. */
    val users: List<AccountInviteMember> = emptyList()
) {
    /**
     * Best discount the server applies without a typed code. It picks the largest single
     * percentage, because discounts never stack.
     */
    val bestAutomaticPercent: Int
        get() = maxOf(firstOrderPercent, if (rewards > 0) percent else 0)
}

/**
 * One account that registered with an invite code. [paid] marks the invites that already counted
 * as successful, because a reward is earned only after the invited friend pays once.
 */
data class AccountInviteMember(
    val username: String? = null,
    val paid: Boolean = false,
    val joinedAt: Long = 0
)

/** Current plan and traffic counters of the signed-in user. */
data class AccountPlanState(
    val id: String? = null,
    val name: String? = null,
    val expiresAt: Long = 0,
    val trafficTotalBytes: Long = 0,
    val trafficUsedBytes: Long = 0,
    val active: Boolean = false,
    /** `active`, `no_plan`, `expired`, `traffic_exhausted` or `blocked`. */
    val reason: String? = null
)

/** Support channels published by the account server; either field may be absent. */
data class AccountSupport(
    val telegram: String? = null,
    val email: String? = null
)

/**
 * One message of the support chat. [from] says who wrote it, so the bubble can sit on the customer
 * or the support side without the app trusting its own copy of the history.
 */
data class SupportMessage(
    val id: String? = null,
    /** `user` for the customer's own message, `owner` for a reply from support. */
    val from: String? = null,
    val text: String = "",
    /** Unix seconds the message was written. */
    val at: Long = 0,
    /** Message this one quotes, as the server snapshotted it; null for a normal message. */
    val replyTo: SupportReply? = null,
    /** Emoji reactions on this message, with counts and whether this account reacted. */
    val reactions: List<SupportReaction> = emptyList(),
    /** Set when the message carries a picture; the bytes are fetched separately. */
    val image: SupportImage? = null
) {
    val fromOwner: Boolean get() = from == FROM_OWNER
    val hasImage: Boolean get() = image != null

    companion object {
        const val FROM_OWNER = "owner"
        const val FROM_USER = "user"
    }
}

/** Marker of a chat picture; the mime type tells the decoder what it receives. */
data class SupportImage(val mime: String = "")

/**
 * The support chat as the server returns it: the whole conversation plus what the customer's entry
 * point needs before opening it (unread replies) and while it is open (support typing).
 */
data class SupportThread(
    val messages: List<SupportMessage> = emptyList(),
    val unread: Int = 0,
    val ownerTyping: Boolean = false
)

/** One device signed in to this account, with the session the security screen can end. */
data class AccountSession(
    val id: String = "",
    val device: String = "",
    val createdAt: Long = 0,
    val lastSeenAt: Long = 0,
    /** True for the session this app is using. */
    val current: Boolean = false
)

/**
 * Release card the panel publishes. [versionCode] 0 means no update is offered, so an older panel
 * or an installation without a release never shows the card.
 */
data class AppRelease(
    val versionCode: Int = 0,
    val versionName: String = "",
    val notes: String = "",
    val url: String = ""
) {
    fun isNewerThan(installedVersionCode: Int): Boolean =
        versionCode > installedVersionCode && url.isNotBlank()
}

/** Quoted text a reply points at; the server keeps a snapshot so it outlives the original row. */
data class SupportReply(
    val id: String? = null,
    val from: String? = null,
    val text: String = ""
) {
    val fromOwner: Boolean get() = from == SupportMessage.FROM_OWNER
}

/** One emoji reaction on a chat message. */
data class SupportReaction(
    val emoji: String = "",
    val count: Int = 0,
    /** True when this account's own reaction is part of [count]. */
    val mine: Boolean = false
)

/** One app the panel can deliver a password-reset code through, with its masked address. */
data class AccountResetChannel(
    val id: String = "",
    val destination: String = "",
    /** Chat apps have no stored address, so the customer types one on the reset screen. */
    val needsDestination: Boolean = false
)

/**
 * Delivery state of the live reset code. The app shows the code fields only when [isSent], so a
 * failed mail or SMS never looks like a code the customer simply has not received yet.
 */
data class AccountResetDelivery(
    /** `sending`, `sent` or `failed`. */
    val status: String = "",
    val channel: String? = null,
    val destination: String? = null,
    val sentAt: Long = 0,
    val expiresAt: Long = 0,
    val failed: Boolean = false
) {
    val isSent: Boolean get() = status == STATUS_SENT
    val isSending: Boolean get() = status == STATUS_SENDING

    companion object {
        const val STATUS_SENDING = "sending"
        const val STATUS_SENT = "sent"
        const val STATUS_FAILED = "failed"
    }
}

/** A purchasable plan from `GET /plans`. */
data class AccountPlan(
    val id: String? = null,
    val name: String? = null,
    val durationDays: Int = 0,
    val trafficGb: Int = 0,
    val price: Long = 0,
    val currency: String? = null,
    val popular: Boolean = false
)

/**
 * A code the server accepted for a plan. The percent is enough to preview every plan price, and
 * the order is always priced again by the server when it is created.
 */
data class AccountDiscount(
    val code: String = "",
    val percent: Int = 0
)

/** A created or existing order from `/orders`. */
data class AccountOrder(
    val id: String? = null,
    val planId: String? = null,
    val planName: String? = null,
    val amount: Long = 0,
    /**
     * Exact amount the customer transfers: [amount] plus a small unique tail the panel matches
     * the bank SMS on. Zero for an order created before this field existed.
     */
    val payableAmount: Long = 0,
    /** Price before the discount code; equal to [amount] when no code was used. */
    val originalAmount: Long = 0,
    /** Code applied to this order, or null. */
    val discountCode: String? = null,
    val discountPercent: Int = 0,
    val discountAmount: Long = 0,
    /** `code`, `invite` or `referral`; null when the order pays in full. */
    val discountSource: String? = null,
    val currency: String? = null,
    val status: String? = null,
    val paymentUrl: String? = null,
    val createdAt: Long = 0,
    /**
     * Unix seconds after which the panel closes an unpaid order; 0 on payloads from an older
     * server, where the created time plus the panel's window is used instead.
     */
    val payableUntil: Long = 0,
    val paidAt: Long? = null,
    val reviewedAt: Long? = null,
    /** Reason shown to the user after a rejected receipt. */
    val reviewNote: String? = null,
    val hasReceipt: Boolean = false,
    /** The owner's panel confirmed the transfer from a bank SMS, without a receipt photo. */
    val autoPaid: Boolean = false,
    /** Free traffic this order has earned so far while waiting for its link. */
    val bonusGb: Int = 0,
    /** Set by the server when the owner delivered the subscription link. */
    val deliveredAt: Long? = null,
    /** Why the order was closed: `user_cancelled` or `receipt_timeout`. */
    val cancelReason: String? = null
) {
    /** Amount the customer must transfer; older server payloads only carry the price. */
    val payable: Long get() = if (payableAmount > 0) payableAmount else amount

    companion object {
        /** The customer pressed "close purchase" instead of waiting for the deadline. */
        const val CANCEL_REASON_USER = "user_cancelled"
        const val STATUS_PENDING = "pending"
        const val STATUS_AWAITING_REVIEW = "awaiting_review"
        const val STATUS_PAID = "paid"
        const val STATUS_REJECTED = "rejected"
        const val STATUS_CANCELLED = "cancelled"

        /** Where the order's single discount came from. */
        const val DISCOUNT_SOURCE_CODE = "code"
        const val DISCOUNT_SOURCE_INVITE = "invite"
        const val DISCOUNT_SOURCE_REFERRAL = "referral"
    }
}

/** Card that receives a card-to-card transfer, as published by `GET /payment/info`. */
data class PaymentCard(
    val number: String? = null,
    val holder: String? = null,
    val bank: String? = null
)

/** Owner card plus the server-configured notes shown before the card number is revealed. */
data class PaymentInfo(
    val available: Boolean = false,
    val card: PaymentCard? = null,
    val notes: List<String> = emptyList(),
    /** Seconds the notes must stay on screen before the card may be revealed; 0 disables it. */
    val readSeconds: Int = 0
)

/** Result of a sign-in, registration or OTP verification. */
data class AccountAuth(
    val token: String? = null,
    val expiresAt: Long = 0,
    val user: AccountUser? = null
)

/**
 * One broadcast written by the owner in the panel. [seq] grows on the server, so the app can ask
 * for "everything after the last one I showed" and never repeat a message.
 */
data class PanelNotification(
    val id: String? = null,
    val title: String = "",
    val body: String = "",
    val seq: Long = 0,
    /** Unix seconds the owner sent it. */
    val at: Long = 0,
    /**
     * Where a tap goes: `support` for a reply in the chat, otherwise the notification inbox.
     * An older panel sends none, which opens the inbox.
     */
    val kind: String = ""
)

/** New notifications plus the panel's newest sequence, used when older rows were trimmed. */
data class NotificationPage(
    val notifications: List<PanelNotification> = emptyList(),
    val latestSeq: Long = 0
)

/** Stable failure reasons surfaced by the account API, mapped to localized messages in the UI. */
enum class AccountErrorCode {
    NETWORK,
    GENERIC,
    INVALID_SERVER_ADDRESS,
    INVALID_IDENTIFIER,
    INVALID_USERNAME,
    USERNAME_TAKEN,
    WEAK_PASSWORD,
    /** The current password typed on the security screen does not match. */
    WRONG_PASSWORD,
    PASSWORD_MISMATCH,
    INVALID_CODE,
    INVALID_CREDENTIALS,
    RATE_LIMITED,
    ALREADY_REGISTERED,
    /** The typed invite code is malformed or no account shares it. */
    INVITE_CODE_INVALID,
    /** This account is already linked to an invite code. */
    INVITE_ALREADY_APPLIED,
    /** The account already paid an order, so an invite code can no longer be added. */
    INVITE_TOO_LATE,
    ACCOUNT_NOT_FOUND,
    ACCOUNT_BLOCKED,
    SESSION_EXPIRED,
    /** The panel has no configured email/SMS app for this account's reset code. */
    RESET_CHANNEL_UNAVAILABLE,
    /** A chat app was picked but the customer did not say where the code should go. */
    RESET_DESTINATION_REQUIRED,
    /** The typed Telegram username or WhatsApp number cannot be used. */
    RESET_DESTINATION_INVALID,
    PAYMENT_UNAVAILABLE,
    INVALID_IMAGE,
    RECEIPT_TOO_LARGE,
    ORDER_NOT_FOUND,
    ORDER_STATE_CHANGED,
    /** The typed value cannot be a code (wrong length or characters). */
    INVALID_DISCOUNT_CODE,
    /** No active code matches the typed value. */
    DISCOUNT_INVALID,
    DISCOUNT_EXPIRED,
    DISCOUNT_EXHAUSTED
}

/** Outcome of one account API call. */
sealed interface AccountResult<out T> {
    data class Success<T>(val data: T) : AccountResult<T>
    data class Failure(val code: AccountErrorCode) : AccountResult<Nothing>
}
