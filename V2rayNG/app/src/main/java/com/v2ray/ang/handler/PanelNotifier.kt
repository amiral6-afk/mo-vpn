package com.v2ray.ang.handler

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.multiprocess.RemoteWorkManager
import com.v2ray.ang.AngApplication
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.account.AccountResult
import com.v2ray.ang.enums.NotificationChannelType
import com.v2ray.ang.helper.NotificationHelper
import com.v2ray.ang.ui.account.AccountActivity
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Asks the account panel for messages the owner sent there and posts each unseen one as a system
 * notification.
 *
 * The panel is plain HTTP with no push service, so the phone polls. Two checks run: a live one while
 * a screen is visible, starting at [LIVE_INTERVAL_MILLIS] and slowing to
 * [LIVE_IDLE_INTERVAL_MILLIS] while the outbox stays empty, so a support reply reaches the phone
 * within a minute; and a WorkManager check every 15 minutes (plus one right after the app starts)
 * for when the process is gone or hidden. Delivery therefore needs a signed-in account, a reachable panel and up to one
 * polling window of delay; nothing arrives while the app is installed but not signed in.
 */
object PanelNotifier {

    private const val INTERVAL_MINUTES = 15L
    /**
     * WorkManager cannot repeat faster than 15 minutes, so a visible app checks on its own. Every
     * check is one request the panel answers, so the fast path is once a minute.
     */
    private const val LIVE_INTERVAL_MILLIS = 60_000L
    /** A quiet outbox stretches to this, keeping a phone left open cheap for the panel. */
    internal const val LIVE_IDLE_INTERVAL_MILLIS = 300_000L
    private const val TASK_NOW_SUFFIX = "_now"
    /** Notification kind the panel writes for an owner reply in the support chat. */
    private const val KIND_SUPPORT = "support"
    /**
     * Slots a panel message may use above [AppConfig.PANEL_NOTIFICATION_ID_BASE]. Only a slot used
     * by a message still on screen matters, so the band is far wider than any live outbox.
     */
    private const val NOTIFICATION_SLOTS = 100_000L

    private val liveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val liveStarted = AtomicBoolean(false)

    /** Schedules the periodic check, plus one immediate check for this launch. */
    fun sync(context: Context = AngApplication.application) {
        val rw = RemoteWorkManager.getInstance(context)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        rw.enqueueUniquePeriodicWork(
            AppConfig.PANEL_NOTIFICATION_TASK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<NotificationTask>(INTERVAL_MINUTES, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .addTag(AppConfig.PANEL_NOTIFICATION_TASK_NAME)
                .build()
        )
        rw.enqueueUniqueWork(
            AppConfig.PANEL_NOTIFICATION_TASK_NAME + TASK_NOW_SUFFIX,
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<NotificationTask>()
                .setConstraints(constraints)
                .build()
        )
    }

    /**
     * Keeps checking the outbox while the app process lives, so an owner reply sent from the panel
     * shows up as a notification in seconds instead of at the next 15-minute window. Called once at
     * startup; the loop ends with the process, and [sync]'s periodic task covers what it missed.
     */
    fun startLivePolling(context: Context = AngApplication.application) {
        if (!liveStarted.compareAndSet(false, true)) return
        liveScope.launch {
            var interval = LIVE_INTERVAL_MILLIS
            while (true) {
                delay(interval)
                // Hidden app: the 15-minute worker already covers it, and a poll nobody can see is
                // a request the panel pays for nothing.
                if (!AngApplication.isInForeground) continue
                // Signed out: nothing can be collected, and a token-less request is a wasted trip.
                if (!AccountManager.hasSession()) continue
                val delivered = runCatching { poll(context) }.getOrElse { error ->
                    LogUtil.d(
                        AppConfig.TAG,
                        "PanelNotifier: live check failed (${error.message})"
                    )
                    0
                }
                interval = nextLiveInterval(interval, delivered)
            }
        }
    }

    /**
     * One outbox poll: posts every unseen message and stores the newest sequence it saw. Returns how
     * many notifications were posted. Shared by the worker and the live loop.
     */
    private suspend fun poll(context: Context): Int {
        // The worker can outlive a sign-out: a token-less check would only earn a 401 from the
        // panel, so every caller waits for a session the same way the live loop does.
        if (!AccountManager.hasSession()) return 0
        val lastSeq = MmkvManager.decodeSettingsLong(AppConfig.PREF_PANEL_NOTIFICATION_SEQ, 0L)
        return when (val result = AccountManager.notifications(lastSeq)) {
            is AccountResult.Success -> {
                val page = result.data
                if (lastSeq <= 0L) {
                    // First check on this device: remember where the outbox is instead of
                    // posting every older message as a burst of notifications.
                    if (page.latestSeq > 0) {
                        MmkvManager.encodeSettings(
                            AppConfig.PREF_PANEL_NOTIFICATION_SEQ,
                            page.latestSeq
                        )
                    }
                    LogUtil.i(
                        AppConfig.TAG,
                        "PanelNotifier: starting from seq=${page.latestSeq}"
                    )
                    return 0
                }
                val fresh = page.notifications
                    .filter { it.seq > lastSeq && it.title.isNotBlank() }
                    .sortedBy { it.seq }
                fresh.forEach { notification ->
                    val slot = notificationIdFor(notification.id, notification.seq)
                    NotificationHelper.notify(
                        channelType = NotificationChannelType.PANEL_MESSAGE,
                        context = context,
                        title = notification.title,
                        content = notification.body,
                        notificationId = slot,
                        // The same slot keys the tap, so two messages cannot share one pending
                        // intent and overwrite each other's destination.
                        contentIntent = openAppIntent(context, slot, notification.kind)
                    )
                }
                // A trimmed history can leave newer rows than the page holds: only the newest
                // returned sequence is stored, so the next poll still fetches the rest.
                val newestReturned = fresh.maxOfOrNull { it.seq } ?: 0L
                val next = when {
                    newestReturned > lastSeq -> newestReturned
                    page.notifications.isEmpty() -> page.latestSeq
                    else -> lastSeq
                }
                if (next > lastSeq) {
                    MmkvManager.encodeSettings(AppConfig.PREF_PANEL_NOTIFICATION_SEQ, next)
                }
                if (fresh.isNotEmpty()) {
                    LogUtil.i(
                        AppConfig.TAG,
                        "PanelNotifier: ${fresh.size} new notification(s), stored seq=$next"
                    )
                }
                fresh.size
            }

            is AccountResult.Failure -> {
                // Signed out, offline or the panel is unreachable: the next check retries.
                LogUtil.d(
                    AppConfig.TAG,
                    "PanelNotifier: check skipped (${result.code})"
                )
                0
            }
        }
    }

    /**
     * The notification slot of one panel message, so two live messages never overwrite each other.
     *
     * Derived from the panel's own message id when it has one, which keeps a re-delivered message
     * in the slot it already occupies; the sequence is the fallback for an older panel.
     */
    internal fun notificationIdFor(id: String?, seq: Long): Int {
        val slot = id?.takeIf { it.isNotBlank() }
            ?.let { (it.hashCode().toLong() and Int.MAX_VALUE.toLong()) % NOTIFICATION_SLOTS }
            ?: (seq.coerceAtLeast(0L) % NOTIFICATION_SLOTS)
        return AppConfig.PANEL_NOTIFICATION_ID_BASE + slot.toInt()
    }

    /**
     * A tap opens the page the message belongs to: the support chat for a reply, the inbox for a
     * broadcast, so the notification never leaves the customer on the main screen to hunt for it.
     */
    private fun openAppIntent(context: Context, requestCode: Int, kind: String): PendingIntent {
        val screen = if (kind == KIND_SUPPORT) {
            AccountActivity.INITIAL_SUPPORT
        } else {
            AccountActivity.INITIAL_INBOX
        }
        val intent = Intent(context, AccountActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AccountActivity.EXTRA_INITIAL_SCREEN, screen)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    /**
     * The wait before the next live check: back to the fast interval as soon as a message arrives,
     * otherwise twice as long up to [LIVE_IDLE_INTERVAL_MILLIS].
     */
    internal fun nextLiveInterval(currentMillis: Long, delivered: Int): Long =
        if (delivered > 0) {
            LIVE_INTERVAL_MILLIS
        } else {
            minOf(currentMillis * 2, LIVE_IDLE_INTERVAL_MILLIS)
        }

    class NotificationTask(context: Context, params: WorkerParameters) :
        CoroutineWorker(context, params) {

        override suspend fun doWork(): Result {
            // A failed check is not a failed job: the next window, or the live loop, retries.
            runCatching { poll(applicationContext) }
            return Result.success()
        }
    }
}
