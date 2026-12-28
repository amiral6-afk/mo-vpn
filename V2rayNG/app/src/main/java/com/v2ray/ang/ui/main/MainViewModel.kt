package com.v2ray.ang.ui.main

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.AppAd
import com.v2ray.ang.dto.AppMessage
import com.v2ray.ang.dto.ConnectionTestResult
import com.v2ray.ang.dto.GroupMapItem
import com.v2ray.ang.dto.LocateTarget
import com.v2ray.ang.dto.RealPingResult
import com.v2ray.ang.dto.TestServiceMessage
import com.v2ray.ang.dto.account.AccountOrder
import com.v2ray.ang.dto.account.AccountResult
import com.v2ray.ang.dto.account.AccountUser
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.ServersCache
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.extension.delay
import com.v2ray.ang.extension.isComplexType
import com.v2ray.ang.handler.AccountManager
import com.v2ray.ang.handler.AccountSubscriptionSync
import com.v2ray.ang.extension.matchesPattern
import com.v2ray.ang.extension.moveItem
import com.v2ray.ang.handler.SubscriptionInfoParser
import com.v2ray.ang.ui.base.BaseViewModel
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.PatternSyntaxException

/**
 * Card shown above the server list while a purchase is still being handled.
 *
 * The owner enters the customer's subscription link from the panel; until that happens the order
 * stays in progress and the app repeats the delay promise together with the owner's working hours.
 */
data class AccountWaitingUi(
    /** True once the receipt reached the owner: the order only waits for its link. */
    val awaitingDelivery: Boolean,
    val bonusGb: Int,
    val bonusGbPerHour: Int,
    val workingHours: String?
)

/** Builds the main-screen card from the account payload; null when no order needs attention. */
internal fun waitingFrom(user: AccountUser?): AccountWaitingUi? {
    val order = user?.openOrder ?: return null
    // A delivered or cancelled order is no longer in progress; its own screen shows the result.
    if (order.status != AccountOrder.STATUS_PENDING &&
        order.status != AccountOrder.STATUS_AWAITING_REVIEW &&
        order.status != AccountOrder.STATUS_REJECTED
    ) return null
    val awaitingDelivery = order.status == AccountOrder.STATUS_AWAITING_REVIEW
    return AccountWaitingUi(
        awaitingDelivery = awaitingDelivery,
        bonusGb = order.bonusGb.coerceAtLeast(0),
        // The delay promise starts when the receipt is sent, so it is not shown while the order
        // still waits for a receipt.
        bonusGbPerHour = if (awaitingDelivery) user.delayBonusGbPerHour.coerceAtLeast(0) else 0,
        workingHours = user.workingHours?.trim()?.takeIf { it.isNotEmpty() }
    )
}

/**
 * Identity of one revision of a message. The panel bumps `updatedAt` when the owner edits it, so a
 * closed old copy no longer hides the new text.
 */
internal fun inAppMessageKey(message: AppMessage): String = "${message.id}@${message.updatedAt}"

/** Banners to show: complete ones the panel sent, minus the dismissible ones this device closed. */
internal fun visibleInAppMessages(
    messages: List<AppMessage>,
    dismissedKeys: Set<String>
): List<AppMessage> = messages.filter { message ->
    message.id.isNotBlank() && message.body.isNotBlank() &&
        (!message.dismissible || inAppMessageKey(message) !in dismissedKeys)
}

/** Banners that sit above the details card; a pop-up message is drawn by its own dialog. */
internal fun bannerMessages(messages: List<AppMessage>): List<AppMessage> =
    messages.filter { it.placement != "dialog" }

internal fun dialogMessages(messages: List<AppMessage>): List<AppMessage> =
    messages.filter { it.placement == "dialog" }

/**
 * How long an already loaded banner/ad set is reused before the panel is asked again. Both calls
 * run together on every screen return, so the window is the main lever on panel requests; a new
 * banner still lands immediately on the next cold start, which always forces a load.
 */
internal const val IN_APP_REFRESH_MIN_INTERVAL_MS = 300_000L

/**
 * True when the panel banners and ads must be fetched again. A screen that is left and returned to
 * moments later would otherwise repeat both calls, and many devices doing that is traffic the panel
 * has to answer for no new content.
 */
internal fun shouldRefreshInAppContent(
    lastLoadAtMs: Long,
    nowMs: Long,
    force: Boolean = false
): Boolean = force || lastLoadAtMs <= 0L || nowMs - lastLoadAtMs >= IN_APP_REFRESH_MIN_INTERVAL_MS

/** How long a signed-in account payload from `/me` is reused before another request. */
internal const val ACCOUNT_SESSION_MIN_INTERVAL_MS = 60_000L

/**
 * True when `/me` must be called again. The screen returns from a dialog or the account page many
 * times a minute, and every return used to repeat the call; one check a minute keeps the open
 * order and subscription link current without asking the panel on each pause and resume.
 */
internal fun shouldRefreshAccountSession(
    lastLoadAtMs: Long,
    nowMs: Long,
    force: Boolean = false
): Boolean = force || lastLoadAtMs <= 0L || nowMs - lastLoadAtMs >= ACCOUNT_SESSION_MIN_INTERVAL_MS

private fun applyTestDelayResults(
    servers: List<ServersCache>,
    updates: Map<String, Long>,
): List<ServersCache> = servers.map { server ->
    val delayMillis = updates[server.guid]
    if (delayMillis == null || delayMillis == server.testDelayMillis) {
        server
    } else {
        server.copy(testDelayMillis = delayMillis)
    }
}

private fun applyTestDelayResultsToRows(
    rows: List<ServerRowUiModel>,
    updates: Map<String, Long>,
): List<ServerRowUiModel> = rows.map { row ->
    val delayMillis = updates[row.guid]
    if (delayMillis == null || delayMillis == row.testDelayMillis) {
        row
    } else {
        row.copy(testDelayMillis = delayMillis)
    }
}

class MainViewModel(
    application: Application,
    private val dataSource: MainDataSource
) : BaseViewModel(application) {

    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default
    private val preloadDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    // ---------- UI state ----------
    private val _uiState = MutableStateFlow(
        MainUiState(
            selectedGroupId = dataSource.getSelectedSubscriptionId(),
            selectedGuid = dataSource.getSelectServer(),
            confirmRemove = dataSource.getConfirmRemove(),
            doubleColumnDisplay = dataSource.getDoubleColumnDisplay(),
            autoSortAfterTest = dataSource.isAutoSortAfterTestEnabled()
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _signedIn = MutableStateFlow(false)

    /** True while the device holds an account session; drives the subscription call to action. */
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    private val _accountWaiting = MutableStateFlow<AccountWaitingUi?>(null)

    /** Purchase card for the main pages; null when nothing is pending or the user is a guest. */
    val accountWaiting: StateFlow<AccountWaitingUi?> = _accountWaiting.asStateFlow()

    /**
     * Re-reads the account session and the open order off the main thread because the token is
     * Keystore-sealed and `/me` is a network call. A failed refresh keeps the card already shown
     * instead of blanking the screen on a transient error.
     */
    fun refreshAccountSession(force: Boolean = false) {
        viewModelScope.launch {
            val hasSession = AccountManager.hasSession()
            // A session that appeared or disappeared elsewhere is checked at once, not in a minute.
            val sessionChanged = hasSession != _signedIn.value
            val now = System.nanoTime() / 1_000_000L
            if (!shouldRefreshAccountSession(lastAccountSessionLoadAtMs, now, force || sessionChanged)) {
                return@launch
            }
            // Stamped before the request so two resumes cannot both start one; a failure clears it.
            lastAccountSessionLoadAtMs = now
            _signedIn.value = hasSession
            if (!hasSession) {
                _accountWaiting.value = null
                return@launch
            }
            when (val result = AccountManager.me()) {
                is AccountResult.Success -> {
                    _accountWaiting.value = waitingFrom(result.data)
                    // Reported once per process: the panel keeps saying it until the owner re-saves
                    // the link, and repeating the toast on every resume would be noise.
                    if (result.data.linkBroken && !linkBrokenReported) {
                        linkBrokenReported = true
                        toastError(R.string.account_subscription_broken)
                    }
                    // The panel hands the customer's subscription link over in this payload, so it
                    // is installed here: the servers exist without anyone pasting the URL.
                    val context = getApplication<Application>()
                    when (
                        AccountSubscriptionSync.sync(
                            context,
                            result.data.subscriptionUrl,
                            context.getString(R.string.mo_app_name)
                        )
                    ) {
                        AccountSubscriptionSync.Result.Installed -> {
                            toastSuccess(R.string.account_subscription_imported)
                            onAction(MainAction.RefreshGroups)
                        }

                        // A link that arrives with no server used to look like nothing happened;
                        // the customer now sees why the list stayed empty.
                        AccountSubscriptionSync.Result.Empty ->
                            toastError(R.string.account_subscription_empty)

                        AccountSubscriptionSync.Result.Nothing -> Unit
                    }
                }

                is AccountResult.Failure -> {
                    // A panel hiccup must not cost a whole minute of stale data on the next resume.
                    lastAccountSessionLoadAtMs = 0L
                }
            }
        }
    }

    /** When `/me` last answered, compared by [shouldRefreshAccountSession]. */
    private var lastAccountSessionLoadAtMs = 0L

    /** True once the broken-link message was shown, so a repeat resume stays quiet. */
    private var linkBrokenReported = false

    // ---------- Keyword filtering ----------
    @Volatile
    private var keywordFilter: String = ""
    private var filterJob: Job? = null

    // ---------- Groups & cache ----------
    private val cacheMutex = Mutex()
    private val groupDataCache = mutableMapOf<String, List<ServersCache>>()
    private val groupUiFlows = ConcurrentHashMap<String, MutableStateFlow<ServerGroupUiState>>()
    private val groupServerFlows = ConcurrentHashMap<String, StateFlow<List<ServersCache>>>()
    private val groupLoadMutexes = ConcurrentHashMap<String, Mutex>()
    private val serverOrderPersistenceJobs = mutableMapOf<String, Job>()

    private var setupGroupJob: Job? = null
    private var preloadJob: Job? = null
    private var selectedGroupLoadJob: Job? = null
    private var reloadJob: Job? = null
    private var testResultFlushJob: Job? = null
    private val pendingTestResults = linkedMapOf<String, Long>()

    private val testRequests = MainTestRequests()
    private var bulkTestJob: Job? = null

    /** Last automatic latency run, so reloading the list cannot start a test over and over. */
    private var lastAutoPingAt = 0L

    /** Last run started without waiting for [AUTO_PING_INTERVAL_MS]. */
    private var lastForcedPingAt = 0L

    private val initialPageReady = CompletableDeferred<Unit>()

    // ---------- Service events ----------
    init {
        collectServiceEvents()
        setupGroupTab()
    }

    private fun collectServiceEvents() {
        viewModelScope.launch {
            dataSource.mainServiceEvent.collect { event ->
                handleServiceEvent(event)
            }
        }
    }

    private fun handleServiceEvent(event: MainServiceEvent) {
        when (event) {
            MainServiceEvent.StateRunning -> updateRunningState(true, clearTestingText = false)
            MainServiceEvent.StateNotRunning -> updateRunningState(false, clearTestingText = false)
            MainServiceEvent.StateStartSuccess -> {
                toastSuccess(R.string.toast_services_success)
                updateRunningState(true)
                reportConnect()
            }

            is MainServiceEvent.StateStartFailure -> {
                // The same reason stays on the home section, so a toast that faded away does not
                // leave the user without a cause or a retry.
                val message = event.message?.takeIf { it.isNotBlank() }
                    ?: dataSource.getString(R.string.toast_services_failure)
                toastError(message)
                updateRunningState(false)
                _uiState.update { it.copy(lastError = message) }
            }

            MainServiceEvent.StateStopSuccess -> updateRunningState(false)
            is MainServiceEvent.MeasureDelayResult -> {
                if (!uiState.value.isRunning || !testRequests.completeCurrent(event.requestId)) return
                _uiState.update { it.copy(isTesting = testRequests.isTesting, status = MainStatus.ConnectionTest(event.result)) }
            }

            is MainServiceEvent.MeasureConfigSuccess -> {
                val request = testRequests.bulk?.takeIf { it.id == event.requestId } ?: return
                queueTestResult(event.result, request)
            }

            is MainServiceEvent.MeasureConfigNotify -> {
                if (event.requestId == testRequests.bulk?.id) {
                    _uiState.update { it.copy(status = MainStatus.TestProgress(event.progress)) }
                }
            }

            is MainServiceEvent.MeasureConfigFinish -> {
                val request = testRequests.bulk?.takeIf { it.id == event.requestId } ?: return
                val scheduledFlush = testResultFlushJob
                testResultFlushJob = viewModelScope.launch {
                    scheduledFlush?.cancelAndJoin()
                    if (testRequests.bulk?.id != request.id) return@launch
                    flushPendingTestResults(request)
                    onTestsFinished(request.id)
                }
            }

            is MainServiceEvent.MeasureDelayCancelled -> {
                if (testRequests.completeCurrent(event.requestId)) resetTestStatus()
            }

            is MainServiceEvent.MeasureConfigCancelled -> {
                if (testRequests.completeBulk(event.requestId) != null) {
                    cancelPendingTestResults()
                    resetTestStatus()
                }
            }
        }
    }

    private fun queueTestResult(result: RealPingResult, request: MainTestRequests.Bulk) {
        pendingTestResults[result.guid] = result.delayMillis
        if (testResultFlushJob?.isActive == true) return

        testResultFlushJob = viewModelScope.launch {
            while (pendingTestResults.isNotEmpty()) {
                delay(TEST_RESULT_FLUSH_INTERVAL_MS)
                flushPendingTestResults(request)
            }
        }
    }

    private suspend fun flushPendingTestResults(request: MainTestRequests.Bulk) {
        if (pendingTestResults.isEmpty()) return
        if (testRequests.bulk?.id != request.id) return

        val updates = cacheMutex.withLock {
            val drained = pendingTestResults.toMap()
            pendingTestResults.clear()
            groupDataCache[request.groupId]?.let { cached ->
                groupDataCache[request.groupId] = applyTestDelayResults(cached, drained)
            }
            drained
        }
        if (updates.isEmpty()) return
        if (testRequests.bulk?.id != request.id) return
        mutableServerGroupState(request.groupId).update { current ->
            current.copy(
                servers = applyTestDelayResults(current.servers, updates),
                rows = applyTestDelayResultsToRows(current.rows, updates),
            )
        }
    }

    internal fun formatStatus(status: MainStatus): String = when (status) {
        MainStatus.Disconnected -> dataSource.getString(R.string.connection_not_connected)
        MainStatus.Connected -> dataSource.getString(R.string.connection_connected)
        MainStatus.Testing -> dataSource.getString(R.string.connection_test_testing)
        is MainStatus.TestProgress -> dataSource.getString(
            R.string.connection_running_task_left,
            status.progress
        )

        is MainStatus.ConnectionTest -> formatConnectionTestResult(status.result)
    }

    private fun formatConnectionTestResult(result: ConnectionTestResult): String {
        val status = if (result.delayMillis >= 0) {
            val delay = dataSource.getString(R.string.server_test_delay_value, result.delayMillis)
            dataSource.getString(R.string.connection_test_available, delay)
        } else {
            val detail = result.errorMessage.ifBlank {
                dataSource.getString(R.string.connection_test_empty_message)
            }
            dataSource.getString(R.string.connection_test_error, detail)
        }

        if (result.delayMillis < 0 || (result.country == null && result.ipAddress == null)) {
            return status
        }

        val unknown = dataSource.getString(R.string.value_unknown)
        return "$status\n(${result.country ?: unknown}) ${result.ipAddress ?: unknown}"
    }

    // ---------- Public state accessors ----------
    fun serversForGroup(groupId: String): StateFlow<List<ServersCache>> =
        groupServerFlows.computeIfAbsent(groupId) {
            val groupState = mutableServerGroupState(groupId)
            groupState
                .map { it.servers }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
                    initialValue = groupState.value.servers,
                )
        }

    internal fun serverGroupState(groupId: String): StateFlow<ServerGroupUiState> =
        mutableServerGroupState(groupId).asStateFlow()

    private fun mutableServerGroupState(groupId: String): MutableStateFlow<ServerGroupUiState> =
        groupUiFlows.computeIfAbsent(groupId) { MutableStateFlow(ServerGroupUiState()) }

    private fun currentServers(): List<ServersCache> =
        mutableServerGroupState(uiState.value.selectedGroupId).value.servers

    // ---------- Action handler ----------
    fun onAction(action: MainAction) {
        when (action) {
            MainAction.Initialize -> initialize()
            MainAction.AutoRefresh -> autoRefreshVisibleGroup()
            MainAction.RefreshGroups -> {
                setupGroupTab(forceRefresh = true)
                loadInAppContent(force = true)
            }
            MainAction.RefreshInAppMessages -> loadInAppContent()
            is MainAction.DismissInAppMessage -> {
                val message = uiState.value.inAppMessages.find { it.id == action.id }
                if (message != null && message.dismissible) {
                    dataSource.dismissInAppMessage(inAppMessageKey(message))
                    _uiState.update { state ->
                        state.copy(inAppMessages = state.inAppMessages.filterNot { it.id == action.id })
                    }
                }
            }
            MainAction.TestAllServers -> testAllRealPing(true)
            MainAction.TestRealAllServers -> testAllRealPing()
            MainAction.CancelTesting -> cancelAllPing()
            MainAction.RemoveAllServers -> removeAllServerAsync()
            MainAction.RemoveDuplicateServers -> removeDuplicateServerAsync()
            MainAction.RemoveInvalidServers -> removeInvalidServerAsync()
            MainAction.SortByTestResults -> sortByTestResultsAsync()
            is MainAction.SetAutoSortAfterTest -> setAutoSortAfterTest(action.enabled)
            MainAction.UpdateSubscriptions -> importConfigViaSub(uiState.value.selectedGroupId)
            is MainAction.UpdateGroupSubscription -> importConfigViaSub(action.groupId)
            MainAction.ExportAll -> exportAllAsync()
            is MainAction.SelectGroup -> subscriptionIdChanged(action.groupId)
            is MainAction.SelectServer -> updateSelectedGuid(action.guid)
            is MainAction.RemoveServer -> removeServerAndRefresh(action.guid)
            is MainAction.Search -> filterConfig(action.query)
            is MainAction.OpenExternalLink -> {
                // Handled by Activity via its onAction lambda
            }

            is MainAction.ImportBatchConfig -> importBatchConfig(action.configText)
            MainAction.LocateHandled -> consumeLocateTarget()
            is MainAction.ShareQRCode -> {
                val bitmap = dataSource.share2QRCode(action.guid)
                _uiState.update { it.copy(shareQRCodeBitmap = bitmap) }
            }

            MainAction.DismissQRCodeDialog -> {
                _uiState.update { it.copy(shareQRCodeBitmap = null) }
            }

            MainAction.DismissConnectError -> {
                _uiState.update { it.copy(lastError = null) }
            }

            MainAction.ToggleService,
            MainAction.TestCurrentServer,
            MainAction.ImportQRcode,
            MainAction.ImportClipboard,
            MainAction.ImportConfigLocal,
            is MainAction.ImportManually,
            MainAction.RestartService,
            MainAction.LocateSelectedServer,
            is MainAction.EditServer,
            is MainAction.ShareClipboard,
            is MainAction.ShareFullContent,
            is MainAction.OpenSubscriptionLink -> {
                // Handled by Activity via its onAction lambda
            }
        }
    }

    // ---------- Initialization ----------
    fun initialize() {
        // Panel banners and ads are public and must not wait behind the asset or subscription work.
        loadInAppContent(force = true)
        refreshSubscriptionLinks()
        viewModelScope.launch(preloadDispatcher) {
            try {
                initialPageReady.await()
                delay(32)
                dataSource.initAssets()
                dataSource.syncSubscriptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.e(AppConfig.TAG, "Main background initialization failed", error)
            }
        }
    }

    /** When the stored feed was last downloaded by opening the app, compared by [AUTO_REFRESH_INTERVAL_MS]. */
    private var lastSubscriptionRefreshAt = 0L

    /**
     * Downloads the stored subscription link when the app is opened, so the list shows what the
     * panel currently serves instead of only the configs cached on the device. The reloaded list is
     * then pinged by [setupGroupTab]. A failed download keeps the configs already on the device.
     */
    private fun refreshSubscriptionLinks() {
        val now = System.currentTimeMillis()
        if (!shouldRefreshSubscriptionOnStart(now, lastSubscriptionRefreshAt)) return
        lastSubscriptionRefreshAt = now
        viewModelScope.launch(ioDispatcher) {
            try {
                val result = dataSource.updateConfigViaSubAll()
                if (result.successCount > 0) setupGroupTab(forceRefresh = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.w(AppConfig.TAG, "Subscription refresh on app start failed", error)
            }
        }
    }

    /** Re-measures the visible group every time the screen comes back, not only on a cold start. */
    private fun autoRefreshVisibleGroup() {
        autoPingIfNeeded(uiState.value.selectedGroupId, force = true)
    }

    /** Marks one ad as seen on screen, for the panel's "seen" counter. */
    fun reportAdShown(id: String) {
        if (id.isBlank()) return
        viewModelScope.launch(ioDispatcher) { dataSource.reportAdView(id) }
    }

    /** Marks one in-app message as seen (banner or pop-up), for the panel's counter. */
    fun reportMessageShown(id: String) {
        if (id.isBlank()) return
        viewModelScope.launch(ioDispatcher) { dataSource.reportMessageView(id) }
    }

    /** Counts this connection in the panel's daily chart; a failure never affects the tunnel. */
    private fun reportConnect() {
        val guid = uiState.value.selectedGuid ?: return
        viewModelScope.launch(ioDispatcher) {
            val name = runCatching { dataSource.decodeServerConfig(guid)?.remarks }.getOrNull()
            dataSource.reportConnect(name)
        }
    }

    /** When the banners and ads were last requested, compared by [shouldRefreshInAppContent]. */
    private var lastInAppContentLoadAtMs = 0L

    /**
     * Loads the panel banners and ads at most once per [IN_APP_REFRESH_MIN_INTERVAL_MS], so a phone
     * that is put down and picked up again does not repeat both calls on every screen return.
     */
    private fun loadInAppContent(force: Boolean = false) {
        val now = System.nanoTime() / 1_000_000L
        if (!shouldRefreshInAppContent(lastInAppContentLoadAtMs, now, force)) return
        lastInAppContentLoadAtMs = now
        loadInAppMessages()
        loadAds()
    }

    /** Reads the panel ads off the main thread; a failure keeps the current cards. */
    private fun loadAds() {
        viewModelScope.launch(ioDispatcher) {
            try {
                val ads = dataSource.ads(BuildConfig.VERSION_CODE)
                _uiState.update { it.copy(ads = ads) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.w(AppConfig.TAG, "Panel ads could not be loaded", error)
            }
        }
    }

    /** Reads the panel banners off the main thread; a failure leaves the screen unchanged. */
    private fun loadInAppMessages() {
        viewModelScope.launch(ioDispatcher) {
            try {
                val messages = dataSource.inAppMessages(BuildConfig.VERSION_CODE)
                val dismissed = dataSource.dismissedInAppMessageIds()
                _uiState.update {
                    it.copy(inAppMessages = visibleInAppMessages(messages, dismissed))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.w(AppConfig.TAG, "In-app messages could not be loaded", error)
            }
        }
    }

    fun refreshUiSettings() {
        _uiState.update {
            it.copy(
                confirmRemove = dataSource.getConfirmRemove(),
                doubleColumnDisplay = dataSource.getDoubleColumnDisplay()
            )
        }
    }

    // ---------- Group & server loading ----------
    private suspend fun buildServersCache(guids: List<String>): List<ServersCache> =
        guids.mapNotNull { guid ->
            currentCoroutineContext().ensureActive()
            val profile = dataSource.decodeServerConfig(guid) ?: return@mapNotNull null
            val affiliation = dataSource.decodeAffiliationInfo(guid)
            ServersCache(
                guid = guid,
                profile = profile.copy(),
                testDelayMillis = affiliation?.testDelayMillis ?: 0L
            )
        }

    private suspend fun loadGroup(
        groupId: String,
        forceRefresh: Boolean = false
    ): List<ServersCache> {
        val loadMutex = groupLoadMutexes.computeIfAbsent(groupId) { Mutex() }
        return loadMutex.withLock {
            if (!forceRefresh) {
                cacheMutex.withLock { groupDataCache[groupId]?.let { return@withLock it } }
            }
            val servers = buildServersCache(dataSource.getServerGuidList(groupId))
            currentCoroutineContext().ensureActive()
            cacheMutex.withLock { groupDataCache[groupId] = servers }
            servers
        }
    }

    private fun applyKeywordFilter(servers: List<ServersCache>): List<ServersCache> {
        val keyword = keywordFilter.trim()
        if (keyword.isEmpty()) return servers
        val regex = try {
            Regex(keyword, RegexOption.IGNORE_CASE)
        } catch (_: PatternSyntaxException) {
            return servers
        }
        return servers.filter { cache ->
            val profile = cache.profile
            profile.remarks.matchesPattern(regex, keyword) ||
                    profile.description.orEmpty().matchesPattern(regex, keyword) ||
                    profile.server.orEmpty().matchesPattern(regex, keyword) ||
                    profile.configType.name.matchesPattern(regex, keyword)
        }
    }

    private fun updateGroupUi(groupId: String, servers: List<ServersCache>) {
        val filteredServers = applyKeywordFilter(servers)
        mutableServerGroupState(groupId).value = ServerGroupUiState(
            servers = filteredServers,
            rows = buildServerRows(groupId, filteredServers)
        )
    }

    private fun buildServerRows(groupId: String, servers: List<ServersCache>): List<ServerRowUiModel> {
        val subscriptionRemarks = if (groupId.isEmpty()) {
            servers.asSequence()
                .map { it.profile.subscriptionId }
                .filter { it.isNotEmpty() }
                .distinct()
                .associateWith { subscriptionId ->
                    dataSource.getSubscriptionItem(subscriptionId)?.remarks.orEmpty()
                }
        } else {
            emptyMap()
        }
        return servers.map { server ->
            buildServerRowUiModel(
                server = server,
                subscriptionRemarks = subscriptionRemarks[server.profile.subscriptionId].orEmpty()
            )
        }
    }

    fun getSubscriptions(): List<SubscriptionCache> = dataSource.getSubscriptions()

    private fun resolveSelectedGroup(groups: List<GroupMapItem>): String {
        val current = uiState.value.selectedGroupId
        val resolved = when {
            groups.isEmpty() -> ""
            groups.any { it.id == current } -> current
            else -> groups.first().id
        }
        if (resolved != current) {
            dataSource.setSelectedSubscriptionId(resolved)
        }
        return resolved
    }

    private fun radialPreloadOrder(groups: List<GroupMapItem>, selectedIndex: Int): List<String> {
        if (groups.isEmpty()) return emptyList()
        val result = ArrayList<String>((groups.size - 1).coerceAtLeast(0))
        for (distance in 1 until groups.size) {
            val right = selectedIndex + distance
            val left = selectedIndex - distance
            if (right in groups.indices) result += groups[right].id
            if (left in groups.indices) result += groups[left].id
        }
        return result
    }

    fun setupGroupTab(forceRefresh: Boolean = false): Job {
        setupGroupJob?.cancel()
        preloadJob?.cancel()
        selectedGroupLoadJob?.cancel()

        return viewModelScope.launch(ioDispatcher) {
            try {
                if (forceRefresh) {
                    cacheMutex.withLock { groupDataCache.clear() }
                }
                val groups = dataSource.getSubscriptions().withoutDefaultGroupWhenSubscribed().map {
                    GroupMapItem(
                        id = it.guid,
                        remarks = it.subscription.remarks,
                        usageInfo = it.subscription.usageInfo?.let { info ->
                            SubscriptionInfoParser.withWebPageFallback(info, it.subscription.url)
                        },
                        subscriptionUrl = it.subscription.url.takeIf { url -> url.isNotBlank() },
                    )
                }
                val selectedGroup = resolveSelectedGroup(groups)
                val validIds = groups.mapTo(HashSet()) { it.id }
                groupUiFlows.keys.removeAll { it !in validIds }
                groupServerFlows.keys.removeAll { it !in validIds }
                groupLoadMutexes.keys.removeAll { it !in validIds }

                _uiState.update {
                    it.copy(
                        groups = groups,
                        selectedGroupId = selectedGroup,
                        selectedGuid = dataSource.getSelectServer(),
                    )
                }
                groups.forEach { mutableServerGroupState(it.id) }

                if (groups.isEmpty()) {
                    cacheMutex.withLock { groupDataCache.clear() }
                    return@launch
                }

                val selectedServers = loadGroup(selectedGroup, forceRefresh)
                updateGroupUi(selectedGroup, selectedServers)
                // Delays appear by themselves: opening the app or showing freshly downloaded configs
                // starts one quick TCP ping, while a later tab switch respects the interval.
                autoPingIfNeeded(selectedGroup, force = true)

                if (!initialPageReady.isCompleted) {
                    initialPageReady.complete(Unit)
                }

                val selectedIndex =
                    groups.indexOfFirst { it.id == selectedGroup }.coerceAtLeast(0)
                val preloadOrder = radialPreloadOrder(groups, selectedIndex)
                preloadJob = viewModelScope.launch(preloadDispatcher) {
                    preloadOrder.forEach { groupId ->
                        ensureActive()
                        delay(32)
                        val servers = loadGroup(groupId, forceRefresh)
                        updateGroupUi(groupId, servers)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to set up group tabs", error)
            } finally {
                if (!initialPageReady.isCompleted) {
                    initialPageReady.complete(Unit)
                }
            }
        }.also { setupGroupJob = it }
    }

    // ---------- Business actions (coroutine-based) ----------
    private fun importBatchConfig(configText: String) {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    val (count, countSub) = dataSource.importBatchConfig(
                        configText, uiState.value.selectedGroupId, true
                    )
                    when {
                        count > 0 -> {
                            toast(dataSource.getString(R.string.title_import_config_count, count))
                            setupGroupTab(forceRefresh = true)
                        }

                        countSub > 0 -> setupGroupTab(forceRefresh = true)
                        else -> toastError(R.string.toast_failure)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Failed to import batch config", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }

    private fun importConfigViaSub(subId: String) {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    val result = if (subId.isEmpty()) {
                        dataSource.updateConfigViaSubAll()
                    } else {
                        val item = dataSource.getSubscriptionItem(subId) ?: return@withContext
                        dataSource.updateConfigViaSub(SubscriptionCache(subId, item))
                    }
                    when {
                        result.successCount + result.failureCount + result.skipCount == 0 ->
                            toast(R.string.title_update_subscription_no_subscription)

                        result.successCount > 0 && result.failureCount + result.skipCount == 0 ->
                            toast(
                                getQuantityString(
                                    R.plurals.title_update_config_count,
                                    result.configCount,
                                    result.configCount,
                                )
                            )

                        else ->
                            toast(dataSource.getString(R.string.title_update_subscription_result, result.configCount, result.successCount, result.failureCount, result.skipCount))
                    }
                    if (result.configCount > 0) {
                        setupGroupTab(forceRefresh = true)
                        refreshSelectedGuid()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Subscription update failed", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }

    private fun exportAllAsync() {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    val groupId = uiState.value.selectedGroupId
                    val list = if (groupId.isEmpty() && keywordFilter.isEmpty()) {
                        dataSource.getServerGuidList("")
                    } else {
                        currentServers().map { it.guid }
                    }
                    val ret = dataSource.shareNonCustomConfigsToClipboard(list)
                    if (ret > 0) {
                        toast(dataSource.getString(R.string.title_export_config_count, ret))
                    } else {
                        toastError(R.string.toast_failure)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Export failed", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }

    private fun removeAllServerAsync() {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    val count =
                        if (uiState.value.selectedGroupId.isEmpty() && keywordFilter.isEmpty()) {
                            dataSource.removeAllServer()
                        } else {
                            val guids = currentServers().map { it.guid }
                            guids.forEach { dataSource.removeServer(it) }
                            guids.size
                        }
                    viewModelScope.launch(ioDispatcher) {
                        cacheMutex.withLock { groupDataCache.clear() }
                    }
                    setupGroupTab(forceRefresh = true)
                    toast(dataSource.getString(R.string.title_del_config_count, count))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Delete all failed", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }

    private fun removeDuplicateServerAsync() {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    val seen = HashSet<ProfileItem>()
                    val duplicates = ArrayList<String>()
                    currentServers().forEach { server ->
                        val profile = server.profile
                        if (!profile.configType.isComplexType()) {
                            val identity = profile.duplicateIdentity()
                            if (!seen.add(identity)) duplicates += server.guid
                        }
                    }
                    duplicates.forEach { dataSource.removeServer(it) }
                    setupGroupTab(forceRefresh = true)
                    toast(dataSource.getString(R.string.title_del_duplicate_config_count, duplicates.size))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Delete duplicate failed", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }

    private fun removeInvalidServerAsync() {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    val count = removeInvalidServerInternal()
                    viewModelScope.launch(ioDispatcher) {
                        cacheMutex.withLock { groupDataCache.clear() }
                        setupGroupTab(forceRefresh = true)
                    }
                    toast(dataSource.getString(R.string.title_del_config_count, count))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Delete invalid failed", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }

    private fun removeInvalidServerInternal(): Int {
        val visibleServersOnly =
            uiState.value.selectedGroupId.isNotEmpty() || keywordFilter.isNotBlank()
        return if (visibleServersOnly) {
            currentServers().sumOf { server ->
                dataSource.removeInvalidServerByGuid(server.guid)
            }
        } else {
            dataSource.removeInvalidServersInGroup("")
        }
    }

    private fun sortByTestResultsAsync() {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    sortByTestResultsInternal()
                    cacheMutex.withLock { groupDataCache.clear() }
                    setupGroupTab(forceRefresh = true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Sort by test results failed", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }

    /**
     * Stores the auto-sort switch of the traffic card. The test service reads the same preference
     * when a run ends, so the group comes back sorted without another action from the user.
     */
    private fun setAutoSortAfterTest(enabled: Boolean) {
        if (_uiState.value.autoSortAfterTest == enabled) return
        dataSource.setAutoSortAfterTest(enabled)
        _uiState.update { it.copy(autoSortAfterTest = enabled) }
    }

    private fun sortByTestResultsInternal() {
        val subs = if (uiState.value.selectedGroupId.isEmpty()) {
            dataSource.getSubsList()
        } else {
            listOf(uiState.value.selectedGroupId)
        }
        subs.forEach { dataSource.sortByTestResultsForSub(it) }
    }

    fun subscriptionIdChanged(id: String) {
        if (_uiState.value.groups.none { it.id == id }) return
        mutableServerGroupState(id)
        if (uiState.value.selectedGroupId != id) {
            dataSource.setSelectedSubscriptionId(id)
            _uiState.update { it.copy(selectedGroupId = id) }
        }
        selectedGroupLoadJob?.cancel()
        selectedGroupLoadJob = viewModelScope.launch(ioDispatcher) {
            try {
                updateGroupUi(id, loadGroup(id))
                autoPingIfNeeded(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to load selected group: $id", error)
            }
        }
    }

    fun reloadServerList() {
        val groupId = uiState.value.selectedGroupId
        selectedGroupLoadJob?.cancel()
        selectedGroupLoadJob = viewModelScope.launch(ioDispatcher) {
            updateGroupUi(groupId, loadGroup(groupId, forceRefresh = true))
            autoPingIfNeeded(groupId)
        }
    }

    fun reloadAllGroups(groupIds: List<String>) {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch(preloadDispatcher) {
            val selected = uiState.value.selectedGroupId
            val order = buildList {
                if (selected in groupIds) add(selected)
                addAll(groupIds.filter { it != selected })
            }
            order.forEachIndexed { index, groupId ->
                ensureActive()
                if (index > 0) delay(32)
                updateGroupUi(groupId, loadGroup(groupId, forceRefresh = true))
            }
        }
    }

    fun filterConfig(keyword: String) {
        if (keyword == keywordFilter) return
        keywordFilter = keyword
        filterJob?.cancel()
        filterJob = viewModelScope.launch(defaultDispatcher) {
            delay(300)
            val snapshot = cacheMutex.withLock { groupDataCache.toMap() }
            ensureActive()
            snapshot.forEach { (groupId, servers) ->
                ensureActive()
                updateGroupUi(groupId, servers)
            }
        }
    }

    fun updateSelectedGuid(guid: String) {
        dataSource.setSelectServer(guid)
        _uiState.update { it.copy(selectedGuid = guid) }
    }

    fun refreshSelectedGuid() {
        _uiState.update { it.copy(selectedGuid = dataSource.getSelectServer()) }
    }

    fun removeServerAndRefresh(guid: String) {
        if (guid == uiState.value.selectedGuid) {
            toast(R.string.toast_action_not_allowed)
            return
        }
        viewModelScope.launch(ioDispatcher) {
            dataSource.removeServer(guid)
            cacheMutex.withLock { groupDataCache.clear() }
            setupGroupTab(forceRefresh = true).join()
        }
    }

    fun moveServer(groupId: String, fromPosition: Int, toPosition: Int) {
        val groupState = mutableServerGroupState(groupId).value
        val servers = groupState.servers.toMutableList()
        if (!servers.moveItem(fromPosition, toPosition)) return
        val rows = groupState.rows.toMutableList()
        rows.moveItem(fromPosition, toPosition)
        val guids = servers.map { it.guid }
        mutableServerGroupState(groupId).value = ServerGroupUiState(servers, rows)
        // A drag emits several moves; serialize writes so an older order cannot overwrite a newer one.
        val previousPersistenceJob = serverOrderPersistenceJobs[groupId]
        serverOrderPersistenceJobs[groupId] = viewModelScope.launch(ioDispatcher) {
            previousPersistenceJob?.join()
            dataSource.encodeServerList(guids, groupId)
            cacheMutex.withLock { groupDataCache[groupId] = servers }
        }
    }

    // ---------- Testing ----------
    fun cancelAllPing() {
        bulkTestJob?.cancel()
        bulkTestJob = null
        testRequests.cancelBulk()
        testRequests.invalidateCurrent()
        cancelPendingTestResults()
        resetTestStatus()
        dataSource.cancelAllPing()
    }

    private fun resetTestStatus() {
        _uiState.update {
            it.copy(
                isTesting = testRequests.isTesting,
                status = if (testRequests.isTesting) MainStatus.Testing
                else if (it.isRunning) MainStatus.Connected else MainStatus.Disconnected
            )
        }
    }

    /**
     * Runs the TCP latency test by itself when the app opens, when a group's list is loaded again
     * after a subscription refresh, and whenever a shown group's delays are older than
     * [AUTO_PING_INTERVAL_MS]. A test the user started is never interrupted.
     */
    private fun autoPingIfNeeded(groupId: String, force: Boolean = false) {
        if (groupId != _uiState.value.selectedGroupId) return
        val servers = mutableServerGroupState(groupId).value.servers
        val now = System.currentTimeMillis()
        // A forced run happens when the app opens, the feed is refreshed, or the screen returns;
        // the short gap stops a quick screen switch from re-testing everything again.
        val forcedDue = force && now - lastForcedPingAt >= FORCED_PING_MIN_INTERVAL_MS
        if (!shouldAutoPing(servers, testRequests.isTesting, now, lastAutoPingAt, AUTO_PING_INTERVAL_MS, forcedDue)) return
        lastAutoPingAt = now
        if (forcedDue) lastForcedPingAt = now
        testAllRealPing(onlyTcp = true)
    }

    fun testAllRealPing(onlyTcp: Boolean = false) {
        cancelAllPing()
        val groupId = uiState.value.selectedGroupId
        val servers = currentServers()
        if (servers.isEmpty()) {
            return
        }
        val serverGuids = servers.map { it.guid }
        mutableServerGroupState(groupId).update { current ->
            current.copy(
                servers = current.servers.map { server ->
                    if (server.testDelayMillis == 0L) server
                    else server.copy(testDelayMillis = 0L)
                },
                rows = current.rows.map { row ->
                    if (row.testDelayMillis == 0L) row
                    else row.copy(testDelayMillis = 0L)
                }
            )
        }
        val request = testRequests.beginBulk(groupId)
        val message = TestServiceMessage(
            key = AppConfig.MSG_MEASURE_CONFIG_START,
            subscriptionId = groupId,
            serverGuids = if (keywordFilter.isNotEmpty()) serverGuids else emptyList(),
            onlyTcp = onlyTcp
        )
        _uiState.update {
            it.copy(
                isTesting = true,
                status = MainStatus.Testing
            )
        }
        bulkTestJob = viewModelScope.launch {
            withContext(ioDispatcher) {
                dataSource.clearAllTestDelayResults(serverGuids)
                val resetGuids = serverGuids.toHashSet()
                cacheMutex.withLock {
                    groupDataCache[groupId]?.let { cached ->
                        groupDataCache[groupId] = cached.map { server ->
                            if (server.guid !in resetGuids || server.testDelayMillis == 0L) server
                            else server.copy(testDelayMillis = 0L)
                        }
                    }
                }
            }
            dataSource.sendMsg2TestService(message, request.id)
        }
    }

    private fun cancelPendingTestResults() {
        testResultFlushJob?.cancel()
        testResultFlushJob = null
        pendingTestResults.clear()
    }

    fun testCurrentServerRealPing() {
        if (!uiState.value.isRunning) return
        val requestId = testRequests.beginCurrent()
        _uiState.update { it.copy(isTesting = true, status = MainStatus.Testing) }
        dataSource.testCurrentServerRealPing(requestId)
    }

    private fun onTestsFinished(requestId: String) {
        if (testRequests.completeBulk(requestId) == null) return
        resetTestStatus()
        viewModelScope.launch(ioDispatcher) {
            cacheMutex.withLock { groupDataCache.clear() }
            reloadAllGroups(_uiState.value.groups.map { it.id })
        }
    }

    fun triggerLocateSelectedServer() {
        val selected = dataSource.getSelectServer() ?: return
        val profile = dataSource.decodeServerConfig(selected) ?: return
        val groupId = profile.subscriptionId
        if (_uiState.value.groups.none { it.id == groupId }) return
        viewModelScope.launch(ioDispatcher) {
            updateGroupUi(groupId, loadGroup(groupId))
            if (_uiState.value.selectedGroupId != groupId) {
                dataSource.setSelectedSubscriptionId(groupId)
            }
            val target = LocateTarget(groupId, selected)
            _uiState.update {
                it.copy(selectedGroupId = groupId, locateTarget = target)
            }
        }
    }

    private fun consumeLocateTarget() {
        _uiState.update { it.copy(locateTarget = null) }
    }

    // ---------- Running state ----------
    private fun updateRunningState(running: Boolean, clearTestingText: Boolean = true) {
        if (!running || clearTestingText) testRequests.invalidateCurrent()
        _uiState.update { state ->
            state.withRunningState(running, System.currentTimeMillis()).copy(
                isTesting = testRequests.isTesting,
                status = if (!clearTestingText && state.isRunning == running) state.status
                else if (running) MainStatus.Connected else MainStatus.Disconnected,
            )
        }
    }

    override fun onCleared() {
        setupGroupJob?.cancel()
        preloadJob?.cancel()
        selectedGroupLoadJob?.cancel()
        reloadJob?.cancel()
        filterJob?.cancel()
        cancelAllPing()
        dataSource.close()
        super.onCleared()
    }

    // ---------- Factory ----------
    class Factory(private val application: Application, private val dataSource: MainDataSource) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
                return MainViewModel(application, dataSource) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }

    private companion object {
        const val TEST_RESULT_FLUSH_INTERVAL_MS = 500L

        /** Ten minutes: long enough that returning to a tab does not keep re-testing servers. */
        const val AUTO_PING_INTERVAL_MS = 10 * 60 * 1000L

        /** Two seconds: one screen entry after another (rotation, a quick return) reuses its run. */
        const val FORCED_PING_MIN_INTERVAL_MS = 2_000L
    }
}

/** How often opening the app may download the stored subscription link again. */
internal const val AUTO_REFRESH_INTERVAL_MS = 5 * 60 * 1000L

/**
 * True when the stored feed should be downloaded again on app start. The gap keeps a rotation or
 * a quick return from repeating the download while the configs are already fresh.
 */
internal fun shouldRefreshSubscriptionOnStart(nowMillis: Long, lastRefreshMillis: Long): Boolean =
    lastRefreshMillis <= 0L || nowMillis - lastRefreshMillis >= AUTO_REFRESH_INTERVAL_MS

/**
 * True when an automatic latency run should start: the group has servers and no test is already
 * running. [minIntervalMillis] keeps tab switches and list reloads from repeating the run on every
 * screen entry, while still refreshing the numbers each time the app is opened after that gap.
 * [force] starts the run for an app entry or a fresh subscription without waiting for the gap.
 */
internal fun shouldAutoPing(
    servers: List<ServersCache>,
    isTesting: Boolean,
    nowMillis: Long,
    lastAutoPingMillis: Long,
    minIntervalMillis: Long,
    force: Boolean = false,
): Boolean {
    if (isTesting) return false
    if (servers.isEmpty()) return false
    if (force) return true
    return nowMillis - lastAutoPingMillis >= minIntervalMillis
}

/**
 * Drops the built-in default group from the tab list as soon as the user owns a real subscription.
 *
 * That group only exists as the container for servers imported without a subscription. An account
 * user with a delivered subscription saw an extra "Default" tab that held nothing, so it is hidden;
 * its servers (if any) stay reachable through the "All" tab. When no subscription is left it is
 * kept, because it is then the only place ungrouped servers appear.
 */
internal fun List<SubscriptionCache>.withoutDefaultGroupWhenSubscribed(): List<SubscriptionCache> {
    val hasSubscription = any { it.guid.isNotEmpty() && it.guid != AppConfig.DEFAULT_SUBSCRIPTION_ID }
    if (!hasSubscription) return this
    return filterNot { it.guid == AppConfig.DEFAULT_SUBSCRIPTION_ID }
}
