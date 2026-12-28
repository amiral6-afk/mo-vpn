package com.v2ray.ang.ui.onboarding

import com.v2ray.ang.AppConfig
import com.v2ray.ang.handler.MmkvManager

/**
 * Persisted state of the first-run flow.
 *
 * The welcome screens must be seen before the main screen, so the flag is written only when the
 * user acts there (signs in, registers, or adds a guest subscription). Existing servers,
 * subscriptions or a restored account token never count as a user action: an install that has them
 * still gets the welcome flow once.
 */
object OnboardingState {

    /** True once the user completed the welcome flow on this device. */
    fun isCompleted(): Boolean =
        MmkvManager.decodeSettingsBool(AppConfig.PREF_MO_ONBOARDING_COMPLETED, false)

    /** Records that the user finished sign-in or added a subscription. */
    fun markCompleted() {
        MmkvManager.encodeSettings(AppConfig.PREF_MO_ONBOARDING_COMPLETED, true)
    }
}
