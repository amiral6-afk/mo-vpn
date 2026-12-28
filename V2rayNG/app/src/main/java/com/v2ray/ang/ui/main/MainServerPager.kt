package com.v2ray.ang.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.dto.AppAd
import com.v2ray.ang.dto.AppMessage
import com.v2ray.ang.ui.compose.InAppAdCards
import com.v2ray.ang.dto.LocateTarget
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.SubscriptionUsageInfo
import com.v2ray.ang.ui.compose.MoCard
import com.v2ray.ang.ui.compose.MoPrimaryButton
import com.v2ray.ang.ui.compose.MoSecondaryButton
import com.v2ray.ang.ui.compose.MoSectionLabel
import com.v2ray.ang.ui.compose.ReorderableGridItem
import com.v2ray.ang.ui.compose.ReorderableListItem
import com.v2ray.ang.ui.compose.pingColor
import com.v2ray.ang.ui.compose.verticalScrollbar
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.math.abs

private const val SERVER_ROW_MIN_HEIGHT = 58

@Composable
fun GroupPagerPage(
    groupId: String,
    mainViewModel: MainViewModel,
    selectedGuid: String?,
    locateTarget: LocateTarget?,
    doubleColumnDisplay: Boolean,
    searchQuery: String,
    lazyListStates: MutableMap<String, LazyListState>,
    lazyGridStates: MutableMap<String, LazyGridState>,
    onSelectServer: (String) -> Unit,
    onEditServer: (String, ProfileItem) -> Unit,
    onShareServer: (String, ProfileItem) -> Unit,
    onMoreServer: (String, ProfileItem) -> Unit,
    onRemoveServer: (String, String) -> Unit,
    signedIn: Boolean,
    onBuySubscription: () -> Unit,
    /** Guest path: the only way in without an account is scanning a QR code. */
    onScanSubscription: () -> Unit,
    /** True while a delay run is going; the section's test action waits for it. */
    isTesting: Boolean,
    /** Measures the delays of every server in this group. */
    onTestAll: () -> Unit,
) {
    val groupStateFlow = remember(groupId) {
        mainViewModel.serverGroupState(groupId)
    }
    val groupState by groupStateFlow.collectAsStateWithLifecycle()
    val canReorder = groupId.isNotEmpty() && searchQuery.isEmpty()
    val actions = remember(
        onSelectServer,
        onEditServer,
        onShareServer,
        onMoreServer,
        onRemoveServer,
    ) {
        ServerRowActions(
            select = onSelectServer,
            edit = onEditServer,
            share = onShareServer,
            more = onMoreServer,
            remove = onRemoveServer,
        )
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        // Section header: the title and the number of servers on one line, instead of a label
        // plus a badge in every tab.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MoSectionLabel(stringResource(R.string.mo_servers))
            Text(
                text = groupState.rows.size.toString(),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            // The delay test belongs with the servers it measures, not in the connection bar.
            Surface(
                onClick = onTestAll,
                enabled = !isTesting,
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = stringResource(R.string.mo_test),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = if (isTesting) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                )
            }
        }

        if (groupState.rows.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.mo_empty_servers),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Signed-in users buy from their account; a guest adds only by scanning a QR.
                    if (signedIn) {
                        MoPrimaryButton(
                            text = stringResource(R.string.account_plan_buy),
                            onClick = onBuySubscription,
                            modifier = Modifier.widthIn(max = 260.dp),
                        )
                    } else {
                        MoPrimaryButton(
                            text = stringResource(R.string.menu_item_scan_qrcode),
                            onClick = onScanSubscription,
                            modifier = Modifier.widthIn(max = 260.dp),
                        )
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxSize()) {
                ServerListPage(
                    rows = groupState.rows,
                    selectedGuid = selectedGuid,
                    locateTarget = locateTarget?.takeIf { it.groupId == groupId },
                    canReorder = canReorder,
                    doubleColumnDisplay = doubleColumnDisplay,
                    groupId = groupId,
                    lazyListStates = lazyListStates,
                    lazyGridStates = lazyGridStates,
                    actions = actions,
                    onLocateHandled = { mainViewModel.onAction(MainAction.LocateHandled) },
                    onMoveServer = { fromIndex, toIndex ->
                        mainViewModel.moveServer(groupId, fromIndex, toIndex)
                    },
                )
            }
        }
    }
}

/**
 * Home section: the subscription details, the panel banners and ads, and the purchase status.
 * The server list lives in its own section, so this page holds only account information.
 */
@Composable
internal fun HomeSection(
    usageInfo: SubscriptionUsageInfo?,
    /** Feed link of this group; the card only offers share and QR when it exists. */
    subscriptionUrl: String?,
    onShareSubscription: (String) -> Unit,
    onOpenSubscriptionQr: (String, String) -> Unit,
    /** True while a delay run is going; the traffic card's ping shortcut waits for it. */
    isTesting: Boolean,
    /** Measures every server of this group again, from the traffic card's ping shortcut. */
    onPing: () -> Unit,
    autoSortAfterTest: Boolean,
    onToggleAutoSort: (Boolean) -> Unit,
    /** Order still waiting for the owner's subscription link; null when there is none. */
    waiting: AccountWaitingUi?,
    onOpenOrder: () -> Unit,
    inAppMessages: List<AppMessage>,
    onDismissMessage: (String) -> Unit,
    onOpenMessageLink: (String) -> Unit,
    ads: List<AppAd>,
    onOpenAdLink: (String) -> Unit,
    /** Reports a banner or card that reached the screen, for the panel's "seen" counters. */
    onMessageShown: (AppMessage) -> Unit,
    onAdShown: (AppAd) -> Unit,
    /** Reason the last connection attempt failed; null when there is nothing to report. */
    lastError: String?,
    onRetryConnect: () -> Unit,
    onDismissError: () -> Unit,
    /** Reads the traffic and expiry again from the subscription link. */
    onRefreshSubscription: () -> Unit,
    onOpenPlans: () -> Unit,
    signedIn: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // A failed connection is the first thing the user must see: the cause and the way out.
        if (!lastError.isNullOrBlank()) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.mo_connect_failed),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = lastError,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MoSecondaryButton(
                            text = stringResource(R.string.mo_retry),
                            onClick = onRetryConnect,
                            modifier = Modifier.weight(1f),
                        )
                        MoSecondaryButton(
                            text = stringResource(R.string.mo_message_close),
                            onClick = onDismissError,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (inAppMessages.isNotEmpty()) {
            InAppMessageBanners(
                messages = inAppMessages,
                onDismiss = onDismissMessage,
                onOpenLink = onOpenMessageLink,
                onShown = onMessageShown
            )
        }

        if (ads.isNotEmpty()) {
            InAppAdCards(ads = ads, onOpenLink = onOpenAdLink, onShown = onAdShown)
        }

        if (usageInfo != null) {
            SubscriptionInfoCard(
                info = usageInfo,
                subscriptionUrl = subscriptionUrl,
                onShare = onShareSubscription,
                onShowQr = onOpenSubscriptionQr,
                pinging = isTesting,
                onPing = onPing,
                autoSortAfterTest = autoSortAfterTest,
                onToggleAutoSort = onToggleAutoSort,
                onRefresh = onRefreshSubscription,
            )
        }

        if (waiting != null) {
            OrderWaitingCard(waiting = waiting, onOpenOrder = onOpenOrder)
        }

        // Nothing published yet: explain the state and offer both ways forward instead of
        // leaving an empty page.
        if (usageInfo == null && waiting == null && inAppMessages.isEmpty() && ads.isEmpty()) {
            Text(
                text = stringResource(R.string.mo_home_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            MoPrimaryButton(
                text = stringResource(R.string.mo_read_subscription),
                onClick = onRefreshSubscription,
                modifier = Modifier.widthIn(max = 320.dp),
            )
            MoSecondaryButton(
                text = stringResource(if (signedIn) R.string.account_plan_renew else R.string.account_plan_buy),
                onClick = onOpenPlans,
                modifier = Modifier.widthIn(max = 320.dp),
            )
        }
    }
}

/**
 * Purchase status on the main pages. Until the owner enters the customer's subscription link the
 * order stays in progress, so the card repeats the delay promise and the owner's working hours.
 */
@Composable
private fun OrderWaitingCard(waiting: AccountWaitingUi, onOpenOrder: () -> Unit) {
    MoCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (waiting.awaitingDelivery) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                // A receipt already sent is being checked, so the card says so instead of
                // repeating "payment incomplete" while the owner works on the link.
                text = stringResource(
                    if (waiting.awaitingDelivery) R.string.account_order_reviewing_title
                    else R.string.account_home_open_order
                ),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (waiting.awaitingDelivery) {
            Text(
                text = stringResource(R.string.account_order_waiting_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (waiting.bonusGbPerHour > 0) {
            Text(
                text = stringResource(R.string.account_order_bonus_note, waiting.bonusGbPerHour),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (waiting.bonusGb > 0) {
            Text(
                text = stringResource(R.string.account_order_bonus_earned, waiting.bonusGb),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        waiting.workingHours?.let { hours ->
            Text(
                text = stringResource(R.string.account_order_working_hours, hours),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MoSecondaryButton(
            text = stringResource(
                if (waiting.awaitingDelivery) R.string.account_order_open_status
                else R.string.account_payment_continue
            ),
            onClick = onOpenOrder,
        )
    }
}

private class ServerRowActions(
    val select: (String) -> Unit,
    val edit: (String, ProfileItem) -> Unit,
    val share: (String, ProfileItem) -> Unit,
    val more: (String, ProfileItem) -> Unit,
    val remove: (String, String) -> Unit,
)

@Composable
private fun ServerListPage(
    rows: List<ServerRowUiModel>,
    selectedGuid: String?,
    locateTarget: LocateTarget?,
    canReorder: Boolean,
    doubleColumnDisplay: Boolean,
    groupId: String,
    lazyListStates: MutableMap<String, LazyListState>,
    lazyGridStates: MutableMap<String, LazyGridState>,
    actions: ServerRowActions,
    onLocateHandled: () -> Unit,
    onMoveServer: (Int, Int) -> Unit,
) {
    if (doubleColumnDisplay) {
        val gridState = remember(groupId) {
            lazyGridStates.getOrPut(groupId) { LazyGridState() }
        }
        val reorderableGridState = if (canReorder) {
            rememberReorderableLazyGridState(gridState) { from, to ->
                onMoveServer(from.index, to.index)
            }
        } else null

        LocateTargetEffect(locateTarget, rows, gridState, onLocateHandled)

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .verticalScrollbar(gridState),
            contentPadding = PaddingValues(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(items = rows, key = { _, item -> item.guid }) { _, row ->
                val content: @Composable () -> Unit = {
                    ServerListItem(
                        row = row,
                        isSelected = row.guid == selectedGuid,
                        doubleColumnDisplay = true,
                        actions = actions
                    )
                }
                if (canReorder && reorderableGridState != null) {
                    ReorderableItem(
                        reorderableGridState,
                        key = row.guid
                    ) { isDragging ->
                        ReorderableGridItem(
                            scope = this,
                            isDragging = isDragging
                        ) { content() }
                    }
                } else {
                    content()
                }
            }
        }
    } else {
        val listState = remember(groupId) {
            lazyListStates.getOrPut(groupId) { LazyListState() }
        }
        val reorderableState = if (canReorder) {
            rememberReorderableLazyListState(listState) { from, to ->
                onMoveServer(from.index, to.index)
            }
        } else null

        LocateTargetEffect(locateTarget, rows, listState, onLocateHandled)

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .verticalScrollbar(listState),
            contentPadding = PaddingValues(bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(items = rows, key = { _, item -> item.guid }) { _, row ->
                if (canReorder && reorderableState != null) {
                    ReorderableItem(
                        reorderableState,
                        key = row.guid
                    ) { isDragging ->
                        ReorderableListItem(
                            scope = this,
                            isDragging = isDragging
                        ) {
                            ServerItemRow(
                                row = row,
                                isSelected = row.guid == selectedGuid,
                                actions = actions
                            )
                        }
                    }
                } else {
                    ServerItemRow(
                        row = row,
                        isSelected = row.guid == selectedGuid,
                        actions = actions
                    )
                }
            }
        }
    }
}

@Composable
private fun LocateTargetEffect(
    target: LocateTarget?,
    rows: List<ServerRowUiModel>,
    state: LazyListState,
    onHandled: () -> Unit,
) {
    if (target == null) return
    LaunchedEffect(target, rows) {
        val index = rows.indexOfFirst { it.guid == target.serverGuid }
        if (index < 0) return@LaunchedEffect
        state.scrollToItem(index, -state.layoutInfo.viewportSize.height / 3)
        onHandled()
    }
}

@Composable
private fun LocateTargetEffect(
    target: LocateTarget?,
    rows: List<ServerRowUiModel>,
    state: LazyGridState,
    onHandled: () -> Unit,
) {
    if (target == null) return
    LaunchedEffect(target, rows) {
        val index = rows.indexOfFirst { it.guid == target.serverGuid }
        if (index < 0) return@LaunchedEffect
        state.scrollToItem(index, -state.layoutInfo.viewportSize.height / 3)
        onHandled()
    }
}

@Composable
private fun ServerItemRow(
    row: ServerRowUiModel,
    isSelected: Boolean,
    actions: ServerRowActions
) {
    ServerListItem(
        row = row,
        isSelected = isSelected,
        doubleColumnDisplay = false,
        actions = actions
    )
}

@Composable
private fun ServerListItem(
    row: ServerRowUiModel,
    isSelected: Boolean,
    doubleColumnDisplay: Boolean,
    actions: ServerRowActions
) {
    val testResult = if (row.testDelayMillis == 0L) {
        ""
    } else {
        stringResource(R.string.server_test_delay_value, row.testDelayMillis)
    }
    val selectedStateDescription = if (isSelected) {
        stringResource(R.string.acc_selected_server)
    } else {
        null
    }
    val shape = RoundedCornerShape(16.dp)
    val meta = if (row.address.isBlank()) row.typeDescription else "${row.typeDescription} · ${row.address}"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SERVER_ROW_MIN_HEIGHT.dp)
            .clip(shape)
            .background(
                if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                }
            )
            // No hairline: the fill alone separates the row, and the selected state already
            // changes that fill.
            .semantics {
                if (selectedStateDescription != null) {
                    stateDescription = selectedStateDescription
                }
            }
            .clickable { actions.select(row.guid) }
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = row.remarks,
                style = MaterialTheme.typography.titleMedium.copy(lineBreak = LineBreak.Paragraph),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (doubleColumnDisplay) 2 else 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!doubleColumnDisplay) {
            Text(
                text = testResult,
                modifier = Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = pingColor(row.testDelayMillis),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = { actions.more(row.guid, row.profile) },
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_more_vert_24dp),
                stringResource(R.string.acc_more),
                Modifier.size(20.dp)
            )
        }
    }
}

internal suspend fun PagerState.navigateToPageOptimized(
    targetPage: Int,
    animateAdjacentPage: Boolean = true
) {
    if (pageCount <= 0) return
    val target = targetPage.coerceIn(0, pageCount - 1)
    val current = settledPage.coerceIn(0, pageCount - 1)
    if (target == current) return

    if (abs(target - current) == 1 && animateAdjacentPage) {
        animateScrollToPage(target)
    } else {
        scrollToPage(target)
    }
}
