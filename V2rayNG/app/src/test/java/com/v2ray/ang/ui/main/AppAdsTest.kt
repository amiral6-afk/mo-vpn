package com.v2ray.ang.ui.main

import com.v2ray.ang.dto.AppAd
import com.v2ray.ang.ui.compose.adsForPlacement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AppAdsTest {

    private fun ad(
        id: String,
        placement: String,
        title: String = "تبلیغ",
        link: String? = "https://example.com"
    ) = AppAd(id = id, title = title, linkUrl = link, placement = placement)

    @Test
    fun `each screen shows only its own placement`() {
        val ads = listOf(ad("h", "home"), ad("p", "plans"), ad("a", "account"))
        assertEquals(listOf("h"), adsForPlacement(ads, "home").map { it.id })
        assertEquals(listOf("p"), adsForPlacement(ads, "plans").map { it.id })
        assertEquals(listOf("a"), adsForPlacement(ads, "account").map { it.id })
    }

    @Test
    fun `an ad without a title or link never takes a slot`() {
        val ads = listOf(
            ad("ok", "home"),
            ad("no-link", "home", link = null),
            ad("no-title", "home", title = " ")
        )
        assertEquals(listOf("ok"), adsForPlacement(ads, "home").map { it.id })
    }

    @Test
    fun `an ad without a picture is still shown`() {
        val ads = listOf(AppAd(id = "a", title = "تبلیغ", linkUrl = "https://example.com", imageUrl = null))
        assertEquals(listOf("a"), adsForPlacement(ads, "home").map { it.id })
    }
}
