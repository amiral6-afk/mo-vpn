package com.v2ray.ang.dto

/**
 * One promotional card the panel publishes for the app's main screen.
 *
 * The picture is optional: without it the card is drawn with the theme's gradient, so an ad never
 * leaves an empty box. Opening the card goes to [linkUrl] in the browser and never imports a
 * subscription.
 */
data class AppAd(
    val id: String = "",
    val title: String = "",
    val body: String = "",
    val imageUrl: String? = null,
    val linkUrl: String? = null,
    val linkLabel: String? = null,
    /** Bumped when the owner edits the ad; kept for a stable diff-friendly identity. */
    val updatedAt: Long = 0,
    /** Screen the owner picked in the panel: "home", "plans" or "account". */
    val placement: String = "home"
)
