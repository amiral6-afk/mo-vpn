package com.v2ray.ang.ui.main

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.ui.compose.AD_PLACEMENT_HOME
import com.v2ray.ang.ui.compose.QRCodeDialog
import com.v2ray.ang.ui.compose.ThemeManager
import com.v2ray.ang.ui.compose.adsForPlacement
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Width from which the server list switches to its two-column layout on its own. */
private const val WIDE_SCREEN_DP = 600

@Composable
fun MainScreen(
    mainViewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    onNavigate: (MainDestination) -> Unit,
    onShareSubscription: (String) -> Unit,
    onOpenSubscriptionQr: (String, String) -> Unit,
    onScanSubscription: () -> Unit,
) {
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val signedIn by mainViewModel.signedIn.collectAsStateWithLifecycle()
    val accountWaiting by mainViewModel.accountWaiting.collectAsStateWithLifecycle()
    val inAppMessages = uiState.inAppMessages
    val homeBanners = remember(inAppMessages) { bannerMessages(inAppMessages) }
    val popupMessages = remember(inAppMessages) { dialogMessages(inAppMessages) }
    val groups = uiState.groups
    val isLoading by mainViewModel.isLoading.collectAsStateWithLifecycle()
    val isRunning = uiState.isRunning
    val displayText = mainViewModel.formatStatus(uiState.status)
    val selectedGuid = uiState.selectedGuid
    val doubleColumnDisplay = uiState.doubleColumnDisplay
    val wideScreen = LocalConfiguration.current.screenWidthDp >= WIDE_SCREEN_DP
    val confirmRemove = uiState.confirmRemove
    val shareQRCodeBitmap = uiState.shareQRCodeBitmap
    // Name of the selected server for the connection bar, read from the same rows the list shows.
    val selectedGroupState by mainViewModel.serverGroupState(uiState.selectedGroupId)
        .collectAsStateWithLifecycle()
    val selectedServerName = remember(selectedGroupState.rows, selectedGuid) {
        selectedGroupState.rows.firstOrNull { it.guid == selectedGuid }?.remarks
    }
    // Which control the user picked for starting and stopping the service.
    val connectControl by ThemeManager.connectControl.collectAsStateWithLifecycle()

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var section by rememberSaveable { mutableStateOf(MainSection.Home) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showThemePicker by remember { mutableStateOf(false) }
    var showDelAllConfirm by remember { mutableStateOf(false) }
    var showDelDuplicateConfirm by remember { mutableStateOf(false) }
    var showDelInvalidConfirm by remember { mutableStateOf(false) }
    var showRemoveConfirm by rememberSaveable(stateSaver = ServerDeleteTarget.Saver) {
        mutableStateOf<ServerDeleteTarget?>(null)
    }

    var shareTarget by remember { mutableStateOf<Triple<String, ProfileItem, Boolean>?>(null) }
    val removeServer: (String, String) -> Unit = { guid, profileName ->
        if (confirmRemove) {
            showRemoveConfirm = ServerDeleteTarget(guid, profileName)
        } else {
            onAction(MainAction.RemoveServer(guid))
        }
    }

    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { groups.size.coerceAtLeast(1) }
    )

    val lazyListStates = remember { mutableStateMapOf<String, LazyListState>() }
    val lazyGridStates = remember { mutableStateMapOf<String, LazyGridState>() }

    LaunchedEffect(groups) {
        val validGroupIds = groups.map { it.id }.toSet()
        lazyListStates.keys.retainAll(validGroupIds)
        lazyGridStates.keys.retainAll(validGroupIds)
    }

    LaunchedEffect(groups, uiState.selectedGroupId) {
        if (groups.isEmpty()) return@LaunchedEffect
        val selectedIndex = groups.indexOfFirst { it.id == uiState.selectedGroupId }
            .takeIf { it >= 0 } ?: 0
        if (!pagerState.isScrollInProgress && pagerState.settledPage != selectedIndex) {
            pagerState.scrollToPage(selectedIndex)
        }
    }

    val latestGroups by rememberUpdatedState(groups)

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val currentGroups = latestGroups
                if (page in currentGroups.indices) {
                    onAction(MainAction.SelectGroup(currentGroups[page].id))
                }
            }
    }

    InAppMessageDialogs(
        messages = popupMessages,
        onDismiss = { id -> onAction(MainAction.DismissInAppMessage(id)) },
        onOpenLink = { url -> onAction(MainAction.OpenExternalLink(url)) },
        onShown = { message -> mainViewModel.reportMessageShown(message.id) }
    )

    MainDialogs(
        showDelAllConfirm = showDelAllConfirm,
        onDismissDelAll = { showDelAllConfirm = false },
        onConfirmDelAll = { showDelAllConfirm = false; onAction(MainAction.RemoveAllServers) },
        showDelDuplicateConfirm = showDelDuplicateConfirm,
        onDismissDelDuplicate = { showDelDuplicateConfirm = false },
        onConfirmDelDuplicate = { showDelDuplicateConfirm = false; onAction(MainAction.RemoveDuplicateServers) },
        showDelInvalidConfirm = showDelInvalidConfirm,
        onDismissDelInvalid = { showDelInvalidConfirm = false },
        onConfirmDelInvalid = { showDelInvalidConfirm = false; onAction(MainAction.RemoveInvalidServers) },
        showRemoveConfirm = showRemoveConfirm,
        onDismissRemove = { showRemoveConfirm = null },
        onConfirmRemove = { guid -> showRemoveConfirm = null; onAction(MainAction.RemoveServer(guid)) }
    )

    if (shareTarget != null) {
        val (guid, profile, more) = shareTarget!!
        ShareMethodDialog(
            guid = guid,
            profile = profile,
            more = more,
            onDismiss = { shareTarget = null },
            onAction = onAction,
            onRemove = removeServer,
        )
    }
    if (shareQRCodeBitmap != null) {
        QRCodeDialog(bitmap = shareQRCodeBitmap, onDismiss = { onAction(MainAction.DismissQRCodeDialog) })
    }
    if (showThemePicker) {
        MainThemeDialog(onDismiss = { showThemePicker = false })
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            MainDrawerContent(
                drawerState = drawerState,
                onNavigate = { route ->
                    scope.launch { drawerState.close() }
                    onNavigate(route)
                },
                onThemePicker = {
                    scope.launch { drawerState.close() }
                    showThemePicker = true
                }
            )
        }
    ) {
        Scaffold(
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
            // Transparent so the app background, and the animated theme on it, stays visible
            // behind the server list.
            containerColor = Color.Transparent,
            topBar = {
                MainTopBar(
                    isLoading = isLoading,
                    isSearchActive = showSearch,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { query: String ->
                        searchQuery = query
                        onAction(MainAction.Search(query))
                    },
                    onSearchClose = {
                        searchQuery = ""
                        onAction(MainAction.Search(""))
                        showSearch = false
                    },
                    onMenuClick = { scope.launch { drawerState.open() } },
                    onAccountClick = { onNavigate(MainDestination.Account) },
                    onBuyClick = { onNavigate(MainDestination.AccountPlans) }
                )
            },
            bottomBar = {
                // The connect card stays above the two section tabs, so the user can switch
                // between the home page and the server list without opening the drawer.
                Column {
                    MainBottomBar(
                        displayText = displayText,
                        serverName = selectedServerName,
                        isRunning = isRunning,
                        connectedSinceMillis = uiState.connectedSinceMillis,
                        control = connectControl,
                        onAction = onAction
                    )
                    MainSectionTabs(
                        section = section,
                        onSelect = { section = it },
                    )
                }
            },
            floatingActionButton = {},
        ) { innerPadding ->
            val selectedGroup = groups.firstOrNull { it.id == uiState.selectedGroupId }
                ?: groups.firstOrNull()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (section == MainSection.Home) {
                    HomeSection(
                        usageInfo = selectedGroup?.usageInfo,
                        subscriptionUrl = selectedGroup?.subscriptionUrl,
                        onShareSubscription = onShareSubscription,
                        onOpenSubscriptionQr = onOpenSubscriptionQr,
                        isTesting = uiState.isTesting,
                        onPing = { onAction(MainAction.TestAllServers) },
                        autoSortAfterTest = uiState.autoSortAfterTest,
                        onToggleAutoSort = { enabled ->
                            onAction(MainAction.SetAutoSortAfterTest(enabled))
                        },
                        waiting = accountWaiting,
                        onOpenOrder = { onNavigate(MainDestination.AccountOrder) },
                        inAppMessages = homeBanners,
                        onDismissMessage = { id -> onAction(MainAction.DismissInAppMessage(id)) },
                        onOpenMessageLink = { url -> onAction(MainAction.OpenExternalLink(url)) },
                        ads = adsForPlacement(uiState.ads, AD_PLACEMENT_HOME),
                        onOpenAdLink = { url -> onAction(MainAction.OpenExternalLink(url)) },
                        onMessageShown = { message -> mainViewModel.reportMessageShown(message.id) },
                        onAdShown = { ad -> mainViewModel.reportAdShown(ad.id) },
                        lastError = uiState.lastError,
                        onRetryConnect = { onAction(MainAction.ToggleService) },
                        onDismissError = { onAction(MainAction.DismissConnectError) },
                        onRefreshSubscription = { onAction(MainAction.UpdateSubscriptions) },
                        onOpenPlans = { onNavigate(MainDestination.AccountPlans) },
                        signedIn = signedIn,
                    )
                } else if (groups.isNotEmpty()) {
                    if (groups.size > 1) {
                        GroupTabBar(
                            groups = groups,
                            selectedTabIndex = pagerState.currentPage.coerceIn(0, groups.lastIndex),
                            mainViewModel = mainViewModel,
                            onTabClick = { targetIndex ->
                                scope.launch {
                                    pagerState.navigateToPageOptimized(
                                        targetPage = targetIndex,
                                        animateAdjacentPage = true
                                    )
                                }
                            }
                        )
                    }

                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        userScrollEnabled = true,
                        beyondViewportPageCount = 1,
                        key = { page -> groups.getOrNull(page)?.id ?: "group-page-$page" }
                    ) { page ->
                        val group = groups.getOrNull(page) ?: return@HorizontalPager

                        GroupPagerPage(
                            groupId = group.id,
                            mainViewModel = mainViewModel,
                            selectedGuid = selectedGuid,
                            locateTarget = uiState.locateTarget,
                            // A tablet or a landscape phone fits two server cards by itself.
                            doubleColumnDisplay = doubleColumnDisplay || wideScreen,
                            searchQuery = searchQuery,
                            lazyListStates = lazyListStates,
                            lazyGridStates = lazyGridStates,
                            onSelectServer = { guid -> onAction(MainAction.SelectServer(guid)) },
                            onEditServer = { guid, profile -> onAction(MainAction.EditServer(guid, profile)) },
                            onShareServer = { guid, profile ->
                                shareTarget = Triple(guid, profile, false)
                            },
                            onMoreServer = { guid, profile ->
                                shareTarget = Triple(guid, profile, true)
                            },
                            onRemoveServer = removeServer,
                            signedIn = signedIn,
                            onBuySubscription = { onNavigate(MainDestination.AccountPlans) },
                            onScanSubscription = onScanSubscription,
                            isTesting = uiState.isTesting,
                            onTestAll = { onAction(MainAction.TestAllServers) },
                        )
                    }
                }
            }
        }
    }
}
