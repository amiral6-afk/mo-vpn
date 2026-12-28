package com.v2ray.ang.handler

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.SubscriptionUpdateResult
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.dto.entities.SubscriptionUsageInfo
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Installs the subscription link the owner issued for this account as a v2rayNG subscription.
 *
 * The link arrives with the account payload once the panel delivers the order. Importing it turns
 * "your subscription is ready" into servers on the main screen instead of a string the customer
 * has to copy by hand. The imported link is remembered, so a resume or a poll only refreshes the
 * existing subscription instead of adding a second one.
 */
object AccountSubscriptionSync {

    private val mutex = Mutex()

    /** What [sync] did, so the caller can report a link that arrived without any server. */
    enum class Result {
        /** Nothing new to install, or the same link is already installed. */
        Nothing,

        /** A new link was installed and its servers are on the device. */
        Installed,

        /** The link was fetched but produced no server, so nothing can connect. */
        Empty
    }

    /**
     * @return [Result.Installed] when a new link arrived with servers, [Result.Empty] when it was
     * fetched but carried none, and [Result.Nothing] when there was nothing new to install.
     */
    suspend fun sync(context: Context, link: String?, remarks: String): Result =
        withContext(Dispatchers.IO) {
            val url = link?.trim().orEmpty()
            if (url.isEmpty()) return@withContext Result.Nothing
            mutex.withLock {
                val previousId = MmkvManager.decodeSettingsString(AppConfig.PREF_ACCOUNT_SUB_ID)
                val previousUrl = MmkvManager.decodeSettingsString(AppConfig.PREF_ACCOUNT_SUB_URL)
                // Reuse the group this account already owns, so a renewal keeps its server order.
                val reusableId = previousId?.takeIf { MmkvManager.decodeSubscription(it) != null }
                if (reusableId != null && previousUrl == url) {
                    // The same link is already installed: just pull the latest configuration.
                    SubscriptionUpdater.syncOne(context, reusableId)
                    return@withContext Result.Nothing
                }
                val subId = reusableId ?: Utils.getUuid()
                MmkvManager.encodeSubscription(subId, SubscriptionItem(remarks = remarks, url = url))
                MmkvManager.encodeSettings(AppConfig.PREF_ACCOUNT_SUB_ID, subId)
                MmkvManager.encodeSettings(AppConfig.PREF_ACCOUNT_SUB_URL, url)
                // Download it here and now: the scheduled worker only runs at its next window, so a
                // customer who just paid used to stare at an empty group until then.
                val servers = fetchNow(subId)
                SettingsChangeManager.makeSetupGroupTab()
                SubscriptionUpdater.syncOne(context, subId)
                if (servers > 0) Result.Installed else Result.Empty
            }
        }

    /**
     * Downloads the link once, now, and returns how many servers it produced. A dead link or a
     * panel with no configuration yields 0, which the caller reports instead of staying silent.
     */
    private fun fetchNow(subId: String): Int {
        val cache = MmkvManager.decodeSubscriptions().find { it.guid == subId } ?: return 0
        val result = runCatching { AngConfigManager.updateConfigViaSub(cache) }.getOrElse { error ->
            LogUtil.w(AppConfig.TAG, "AccountSubscriptionSync: first download failed", error)
            SubscriptionUpdateResult()
        }
        return result.successCount
    }

    /**
     * Remembers the group the guest flow created from a QR code, so the first sign-in can drop it.
     * A guest link is a stand-in until the customer has an account; it is not a second group.
     */
    fun rememberGuestSubscription(subId: String) {
        if (subId.isNotBlank()) {
            MmkvManager.encodeSettings(AppConfig.PREF_GUEST_SUB_ID, subId)
        }
    }

    /**
     * Removes the subscription the guest flow installed before the user had an account, together
     * with the servers it downloaded. Called once per sign-in, sign-up or password reset: after it
     * the account's own link is what the app shows, and the guest link never comes back because
     * the remembered id is cleared even when the group is already gone.
     *
     * @return true when a group was actually removed.
     */
    suspend fun clearGuestSubscription(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val guestId = MmkvManager.decodeSettingsString(AppConfig.PREF_GUEST_SUB_ID)
            if (guestId.isNullOrBlank()) return@withContext false
            MmkvManager.encodeSettings(AppConfig.PREF_GUEST_SUB_ID, "")
            if (MmkvManager.decodeSubscription(guestId) == null) return@withContext false
            SubscriptionUpdater.cancelOne(subId = guestId)
            MmkvManager.removeSubscription(guestId)
            SettingsChangeManager.makeSetupGroupTab()
            true
        }
    }

    /** A usage report older than this is refreshed before the account card shows it. */
    private const val USAGE_MAX_AGE_MILLIS = 10 * 60 * 1000L

    /**
     * Usage published by the installed link in its `Subscription-Userinfo` header. The panel's own
     * counters say nothing about traffic, so this is the only figure the account card may show.
     *
     * @return null when no link is installed or the link has not reported usage yet.
     */
    suspend fun usage(): SubscriptionUsageInfo? = withContext(Dispatchers.IO) {
        mutex.withLock {
            accountSubscriptionId()?.let { MmkvManager.decodeSubscription(it)?.usageInfo }
        }
    }

    /**
     * The group the account card reads from: the link the panel delivered for this account, or, while
     * it has not delivered one, the only subscription the device has.
     *
     * Without the second case a customer who pasted the same link by hand would be told the figures
     * are unavailable while the very same link answers with them.
     */
    private fun accountSubscriptionId(): String? {
        val accountId = MmkvManager.decodeSettingsString(AppConfig.PREF_ACCOUNT_SUB_ID)
        if (!accountId.isNullOrBlank() && MmkvManager.decodeSubscription(accountId) != null) {
            return accountId
        }
        return MmkvManager.decodeSubscriptions()
            .filter { it.subscription.url.isNotBlank() }
            .singleOrNull()
            ?.guid
    }

    /**
     * The stored usage figures, or a fresh download of the link when they are older than
     * [USAGE_MAX_AGE_MILLIS]. Traffic and expiry exist only in that header, so a card built from a
     * week-old report would show a countdown and a remaining volume that are simply wrong.
     */
    suspend fun refreshUsage(maxAgeMillis: Long = USAGE_MAX_AGE_MILLIS): SubscriptionUsageInfo? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val subId = accountSubscriptionId() ?: return@withContext null
                val item = MmkvManager.decodeSubscription(subId) ?: return@withContext null
                val reportedAt = item.lastUpdated.takeIf { it > 0L } ?: 0L
                if (System.currentTimeMillis() - reportedAt < maxAgeMillis) {
                    return@withContext item.usageInfo
                }
                val cache = MmkvManager.decodeSubscriptions().find { it.guid == subId }
                    ?: return@withContext item.usageInfo
                runCatching { AngConfigManager.updateConfigViaSub(cache) }.onFailure { error ->
                    LogUtil.w(AppConfig.TAG, "AccountSubscriptionSync: usage refresh failed", error)
                }
                // Read it back: the update writes the parsed header into the stored item.
                MmkvManager.decodeSubscription(subId)?.usageInfo
            }
        }
}
