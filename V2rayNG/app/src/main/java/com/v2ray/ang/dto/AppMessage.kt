package com.v2ray.ang.dto

/**
 * One banner the panel sends to the app's main screen.
 *
 * The panel owns every field: the text, the optional link button and whether the banner can be
 * closed at all. A non-dismissible banner has no close button, so only the panel can remove it.
 */
data class AppMessage(
    val id: String = "",
    val title: String = "",
    val body: String = "",
    /** http(s) address the optional button opens; null when the message has no button. */
    val linkUrl: String? = null,
    val linkLabel: String? = null,
    /** False means there is no close button and the banner stays until the panel removes it. */
    val dismissible: Boolean = true,
    /** "banner" is the bar above the details card; "dialog" is a pop-up over the main screen. */
    val placement: String = "banner",
    /** Bumped when the owner edits the message, so a closed old copy stops hiding the new one. */
    val updatedAt: Long = 0
)
