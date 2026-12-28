package com.v2ray.ang.ui.main

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.dto.entities.SubscriptionItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class VisibleGroupTabsTest {

    private fun group(guid: String, remarks: String) =
        SubscriptionCache(guid = guid, subscription = SubscriptionItem(remarks = remarks))

    private val all = group("", "All")
    private val defaultGroup = group(AppConfig.DEFAULT_SUBSCRIPTION_ID, "Default")
    private val panelGroup = group("mo-vpn-sub", "MO VPN")

    @Test
    fun defaultTabStaysWhenTheUserHasNoSubscription() {
        val visible = listOf(all, defaultGroup).withoutDefaultGroupWhenSubscribed()

        assertEquals(listOf("", AppConfig.DEFAULT_SUBSCRIPTION_ID), visible.map { it.guid })
    }

    @Test
    fun defaultTabStaysAloneWhenAllGroupDisplayIsOff() {
        val visible = listOf(defaultGroup).withoutDefaultGroupWhenSubscribed()

        assertEquals(listOf(AppConfig.DEFAULT_SUBSCRIPTION_ID), visible.map { it.guid })
    }

    @Test
    fun defaultTabIsDroppedOnceASubscriptionExists() {
        val visible = listOf(all, defaultGroup, panelGroup).withoutDefaultGroupWhenSubscribed()

        assertEquals(listOf("", "mo-vpn-sub"), visible.map { it.guid })
        assertEquals(listOf("All", "MO VPN"), visible.map { it.subscription.remarks })
    }

    @Test
    fun listWithoutDefaultGroupIsLeftUntouched() {
        val subscriptions = listOf(all, panelGroup)

        assertEquals(subscriptions, subscriptions.withoutDefaultGroupWhenSubscribed())
    }
}
