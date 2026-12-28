package com.v2ray.ang.handler

import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.dto.entities.SubscriptionItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SubscriptionReplacementTest {

    private fun link(guid: String, url: String = "https://panel.example/sub/$guid") =
        SubscriptionCache(guid, SubscriptionItem(remarks = guid, url = url))

    @Test
    fun everyOtherLinkIsReplaced() {
        val existing = listOf(link("old-1"), link("old-2"))

        assertEquals(listOf("old-1", "old-2"), replaceableSubscriptionIds(existing, "new"))
    }

    @Test
    fun theStoredLinkIsNotRemovedWhenItIsReused() {
        val existing = listOf(link("old-1"), link("old-2"))

        assertEquals(listOf("old-2"), replaceableSubscriptionIds(existing, "old-1"))
    }

    @Test
    fun theUngroupedDefaultGroupWithItsHandAddedConfigsSurvives() {
        val existing = listOf(
            link("old-1"),
            SubscriptionCache("default", SubscriptionItem(remarks = "Default")),
        )

        assertEquals(listOf("old-1"), replaceableSubscriptionIds(existing, "new"))
    }

    @Test
    fun nothingToReplaceKeepsEverything() {
        assertTrue(replaceableSubscriptionIds(emptyList(), "new").isEmpty())
    }
}
