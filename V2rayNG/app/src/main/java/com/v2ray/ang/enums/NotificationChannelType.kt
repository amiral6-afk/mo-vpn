package com.v2ray.ang.enums

import android.app.NotificationManager
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import com.v2ray.ang.R

/**
 * Enum defining different notification channels.
 * Each channel has a unique channelId, notificationId, and display name.
 */
enum class NotificationChannelType(
    val channelId: String,
    @StringRes val channelNameRes: Int,
    val notificationId: Int,
    val importance: Int = NotificationManager.IMPORTANCE_LOW,
    val category: String = NotificationCompat.CATEGORY_SERVICE
) {
    SUBSCRIPTION_UPDATE(
        channelId = "subscription_update_channel",
        channelNameRes = R.string.notification_channel_subscription_updates,
        notificationId = 13
    ),
    CORE_TEST(
        channelId = "core_test_channel",
        channelNameRes = R.string.notification_channel_connection_checks,
        notificationId = 12
    ),
    /** Broadcasts the owner sends from the MO VPN panel; they alert, unlike the progress channels. */
    PANEL_MESSAGE(
        channelId = "panel_message_channel",
        channelNameRes = R.string.notification_channel_panel_messages,
        notificationId = 14,
        importance = NotificationManager.IMPORTANCE_DEFAULT,
        category = NotificationCompat.CATEGORY_MESSAGE
    )
}
