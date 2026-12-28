package com.v2ray.ang.ui.main

import com.v2ray.ang.dto.AppAd
import com.v2ray.ang.dto.AppMessage
import com.v2ray.ang.dto.ConnectionTestResult
import com.v2ray.ang.dto.GroupMapItem
import com.v2ray.ang.dto.LocateTarget

/** Locale-neutral state formatted only when it reaches the main UI. */
sealed interface MainStatus {
    data object Disconnected : MainStatus
    data object Connected : MainStatus
    data object Testing : MainStatus
    data class TestProgress(val progress: String) : MainStatus
    data class ConnectionTest(val result: ConnectionTestResult) : MainStatus
}

/**
 * Main UI state
 */
data class MainUiState(
    val groups: List<GroupMapItem> = emptyList(),
    val selectedGroupId: String = "",
    val selectedGuid: String? = null,
    val isRunning: Boolean = false,
    val isTesting: Boolean = false,
    val status: MainStatus = MainStatus.Disconnected,
    /** Wall-clock start of the current session; null while the service is not running. */
    val connectedSinceMillis: Long? = null,
    /** Reason the last connection attempt failed, shown on the home section until retried. */
    val lastError: String? = null,
    val locateTarget: LocateTarget? = null,
    val confirmRemove: Boolean = false,
    val doubleColumnDisplay: Boolean = false,
    /** Sorts the group by the delays the traffic card's ping shortcut measures. */
    val autoSortAfterTest: Boolean = false,
    val shareQRCodeBitmap: android.graphics.Bitmap? = null,
    /** Panel banners shown above the subscription details card, already filtered by version. */
    val inAppMessages: List<AppMessage> = emptyList(),
    /** Promotional cards from the panel, shown with the banners. */
    val ads: List<AppAd> = emptyList()
)

private const val SECONDS_PER_HOUR = 3600L
private const val SECONDS_PER_MINUTE = 60L

/**
 * Running-state transition of the main screen.
 *
 * The session clock starts on the first running update and is kept on later ones, so a polling
 * update cannot push the start time forward; it clears when the service stops. A live connection
 * clears the last error, while a stop keeps it so the cause stays on screen.
 */
internal fun MainUiState.withRunningState(running: Boolean, nowMillis: Long): MainUiState = copy(
    isRunning = running,
    connectedSinceMillis = when {
        !running -> null
        connectedSinceMillis != null -> connectedSinceMillis
        else -> nowMillis
    },
    lastError = if (running) null else lastError,
)

/** Session length as `mm:ss`, or `h:mm:ss` after the first hour. */
internal fun formatSessionTime(millis: Long): String {
    val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / SECONDS_PER_HOUR
    val minutes = (totalSeconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
    val seconds = totalSeconds % SECONDS_PER_MINUTE
    return if (hours > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }
}

/**
 * All possible user interaction intents
 */
sealed interface MainAction {
    data object Initialize : MainAction
    /** The screen became visible again: refresh the delays of the group that is on screen. */
    data object AutoRefresh : MainAction
    data object RefreshGroups : MainAction
    data object ToggleService : MainAction
    data object TestCurrentServer : MainAction
    data object TestAllServers : MainAction
    data object TestRealAllServers : MainAction
    data object CancelTesting : MainAction
    data object RemoveAllServers : MainAction
    data object RemoveDuplicateServers : MainAction
    data object RemoveInvalidServers : MainAction
    data object SortByTestResults : MainAction

    /** Turns automatic sorting after a ping run on or off, from the traffic card. */
    data class SetAutoSortAfterTest(val enabled: Boolean) : MainAction
    data object UpdateSubscriptions : MainAction
    data class UpdateGroupSubscription(val groupId: String) : MainAction
    data object ExportAll : MainAction

    data object ImportQRcode : MainAction
    data object ImportClipboard : MainAction
    data object ImportConfigLocal : MainAction
    data class ImportManually(val type: Int) : MainAction
    data object RestartService : MainAction
    data object LocateSelectedServer : MainAction

    data class SelectGroup(val groupId: String) : MainAction
    data class SelectServer(val guid: String) : MainAction
    data class RemoveServer(val guid: String) : MainAction
    data class EditServer(val guid: String, val profile: com.v2ray.ang.dto.entities.ProfileItem) : MainAction
    data class Search(val query: String) : MainAction
    data class ShareQRCode(val guid: String) : MainAction
    data class ShareClipboard(val guid: String) : MainAction
    data class ShareFullContent(val guid: String) : MainAction
    data object DismissQRCodeDialog : MainAction
    data class OpenSubscriptionLink(val url: String) : MainAction

    /** Opens a panel banner link in the browser instead of importing it as a subscription. */
    data class OpenExternalLink(val url: String) : MainAction
    data class DismissInAppMessage(val id: String) : MainAction

    /** Hides the connection error card on the home section. */
    data object DismissConnectError : MainAction
    data object RefreshInAppMessages : MainAction

    data class ImportBatchConfig(val configText: String) : MainAction

    data object LocateHandled : MainAction
}
