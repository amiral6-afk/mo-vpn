package com.v2ray.ang.dto

import com.v2ray.ang.dto.entities.SubscriptionUsageInfo

data class GroupMapItem(
    var id: String,
    var remarks: String,
    val usageInfo: SubscriptionUsageInfo? = null,
    /** Feed URL of this group, used by the share and QR shortcuts; null for hand-made groups. */
    val subscriptionUrl: String? = null,
)