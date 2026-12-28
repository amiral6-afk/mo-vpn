package com.v2ray.ang

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.work.Configuration
import androidx.work.WorkManager
import com.v2ray.ang.AppConfig.ANG_PACKAGE
import com.v2ray.ang.handler.AppLocaleManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.PanelNotifier
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.ui.compose.ThemeManager
import java.util.concurrent.atomic.AtomicInteger

class AngApplication : Application() {
    companion object {
        lateinit var application: AngApplication

        /** Activities currently on screen; see [isInForeground]. */
        private val startedActivities = AtomicInteger(0)

        /**
         * True while any screen is visible. The live panel check reads it so a process that stays
         * alive in the background (a running tunnel) stops spending panel requests on a poll
         * nobody can see; the 15-minute worker covers that case.
         */
        val isInForeground: Boolean
            get() = startedActivities.get() > 0
    }

    /**
     * Attaches the base context to the application.
     * @param base The base context.
     */
    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base?.let(ContextCompat::getContextForLanguage))
        application = this
    }

    private val workManagerConfiguration: Configuration = Configuration.Builder()
        .setDefaultProcessName("${ANG_PACKAGE}:bg")
        .build()

    /**
     * Initializes the application.
     */
    override fun onCreate() {
        super.onCreate()

        MmkvManager.initialize(this)

        // A started-activity count is the cheapest foreground signal that needs no extra
        // dependency, and the live panel poll uses it to stay quiet while the app is hidden.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivities.incrementAndGet()
            }

            override fun onActivityStopped(activity: Activity) {
                // A clamp keeps a stopped-without-started callback from making the count negative.
                startedActivities.updateAndGet { value -> if (value > 0) value - 1 else 0 }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        AppLocaleManager.initialize(this)

        // Initialize WorkManager with the custom configuration
        WorkManager.initialize(this, workManagerConfiguration)

        // Ensure critical preference defaults are present in MMKV early
        SettingsManager.initApp(this)

        // Ask the panel for new broadcasts: once now, then about every 15 minutes. While a screen
        // is visible a check also runs every minute, so a support reply shows up quickly.
        PanelNotifier.sync(this)
        PanelNotifier.startLivePolling(this)

        // Initialize theme state from MMKV
        ThemeManager.refresh()
    }
}
