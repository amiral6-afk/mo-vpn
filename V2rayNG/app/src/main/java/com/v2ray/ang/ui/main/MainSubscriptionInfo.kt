package com.v2ray.ang.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.SubscriptionUsageInfo
import com.v2ray.ang.extension.toTrafficString
import com.v2ray.ang.ui.compose.MoMotion
import com.v2ray.ang.ui.compose.MoProgressBar
import com.v2ray.ang.util.Utils

private const val MILLIS_PER_SECOND = 1000L
private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
private const val EXPIRY_DATE_PATTERN = "yyyy-MM-dd"
private const val NO_EXPIRY_SYMBOL = "\u221E"

/**
 * Small tinted pill for the plan state (days left, today, expired). It keeps the state on the card
 * without spending the accent colour on a whole row of text.
 */
@Composable
private fun ExpiryPill(text: String, expired: Boolean) {
    Surface(
        shape = CircleShape,
        color = if (expired) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        contentColor = if (expired) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        },
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
        )
    }
}

/** Locale-neutral values the subscription information card renders. */
internal data class SubscriptionInfoUiModel(
    val title: String?,
    val usedBytes: Long,
    /** Traffic quota in bytes; 0 means unlimited. */
    val totalBytes: Long,
    /** Used share of the quota in 0..1; null when the quota is unlimited. */
    val trafficFraction: Float?,
    /** Expiry in epoch milliseconds; null when the subscription never expires. */
    val expireMillis: Long?,
    /** Whole days left until expiry, rounded up; null when the subscription never expires. */
    val daysLeft: Int?,
    val expired: Boolean,
    val supportUrl: String?,
    val webPageUrl: String?,
) {
    val trafficLow: Boolean get() = trafficFraction != null && trafficFraction >= TRAFFIC_WARNING_FRACTION

    companion object {
        const val TRAFFIC_WARNING_FRACTION = 0.9f
    }
}

internal fun buildSubscriptionInfoUiModel(
    info: SubscriptionUsageInfo,
    nowMillis: Long,
): SubscriptionInfoUiModel {
    val unlimited = info.total <= 0L
    val expireMillis = info.expire.takeIf { it > 0L }?.let { it * MILLIS_PER_SECOND }
    val remaining = expireMillis?.minus(nowMillis)
    return SubscriptionInfoUiModel(
        title = info.title,
        usedBytes = info.used,
        totalBytes = if (unlimited) 0L else info.total,
        trafficFraction = if (unlimited) null else (info.used.toDouble() / info.total).toFloat().coerceIn(0f, 1f),
        expireMillis = expireMillis,
        daysLeft = remaining?.let { ((it + MILLIS_PER_DAY - 1) / MILLIS_PER_DAY).toInt().coerceAtLeast(0) },
        expired = remaining != null && remaining <= 0L,
        supportUrl = info.supportUrl,
        webPageUrl = info.webPageUrl,
    )
}

/**
 * Card on top of a subscription group showing the account information published by the
 * subscription panel: traffic, expiry, and the two shortcuts users actually need — share the
 * feed and show its QR code.
 */
@Composable
internal fun SubscriptionInfoCard(
    info: SubscriptionUsageInfo,
    subscriptionUrl: String?,
    onShare: (String) -> Unit,
    onShowQr: (String, String) -> Unit,
    /** True while a delay run started from this card is still going; the button waits for it. */
    pinging: Boolean,
    onPing: () -> Unit,
    /** True when a finished run leaves the group sorted by its delays. */
    autoSortAfterTest: Boolean,
    onToggleAutoSort: (Boolean) -> Unit,
    /** Reads the traffic and expiry again from the subscription link. */
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val model = remember(info) { buildSubscriptionInfoUiModel(info, System.currentTimeMillis()) }
    // Rises into place once, the way a UIKit card is revealed instead of popping in.
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val cardAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = MoMotion.fade(),
        label = "sub-card-alpha",
    )
    val cardRise by animateFloatAsState(
        targetValue = if (appeared) 0f else 14f,
        animationSpec = MoMotion.settle(),
        label = "sub-card-rise",
    )
    val figuresStyle = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr)
    val totalText = if (model.totalBytes > 0L) {
        model.totalBytes.toTrafficString()
    } else {
        stringResource(R.string.sub_info_unlimited)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = cardAlpha
                translationY = cardRise
            },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Eyebrow: what the card is, then the state of the plan as a small tinted pill.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = model.title ?: stringResource(R.string.mo_premium),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(8.dp))
                ExpiryPill(
                    text = when {
                        model.expireMillis == null -> NO_EXPIRY_SYMBOL
                        model.expired -> stringResource(R.string.account_plan_expired)
                        model.daysLeft == 0 -> stringResource(R.string.account_expiry_today)
                        else -> stringResource(R.string.account_expiry_days, model.daysLeft ?: 0)
                    },
                    expired = model.expired,
                )
            }

            // The focal point of the screen: one large, tabular figure for the traffic used. The
            // quota and the expiry date sit beside it as quiet supporting data.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = model.usedBytes.toTrafficString(),
                    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                    color = if (model.trafficLow) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = stringResource(R.string.mo_traffic_total, totalText),
                    modifier = Modifier.weight(1f).padding(bottom = 5.dp),
                    style = figuresStyle.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                model.expireMillis?.let { millis ->
                    Text(
                        text = Utils.formatTimestamp(millis, EXPIRY_DATE_PATTERN),
                        modifier = Modifier.padding(bottom = 5.dp),
                        style = figuresStyle.copy(fontFeatureSettings = "tnum"),
                        color = if (model.expired) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }
            }

            model.trafficFraction?.let { fraction ->
                MoProgressBar(
                    progress = fraction,
                    modifier = Modifier.clearAndSetSemantics {},
                    color = if (model.trafficLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }

            // Share, QR and the ping shortcut sit together; a group added by hand has no feed
            // URL, so only the ping action is offered there instead of an empty one.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                subscriptionUrl?.let { url ->
                    val qrLabel = model.title ?: stringResource(R.string.account_subscription_qr_title)
                    CardActionButton(
                        iconRes = R.drawable.ic_share_24dp,
                        contentDescription = stringResource(R.string.acc_share_subscription),
                        onClick = { onShare(url) },
                    )
                    Spacer(Modifier.size(8.dp))
                    CardActionButton(
                        iconRes = R.drawable.ic_qr_code_24dp,
                        contentDescription = stringResource(R.string.account_subscription_qr),
                        onClick = { onShowQr(url, qrLabel) },
                    )
                }
                Spacer(Modifier.size(8.dp))
                CardActionButton(
                    iconRes = R.drawable.ic_refresh_24dp,
                    contentDescription = stringResource(R.string.title_sub_update),
                    onClick = onRefresh,
                )
                Spacer(Modifier.weight(1f))
                AutoSortToggle(enabled = autoSortAfterTest, onToggle = onToggleAutoSort)
                Spacer(Modifier.size(8.dp))
                PingActionButton(pinging = pinging, onPing = onPing)
            }
        }
    }
}

/**
 * Switch that stores the same auto-sort preference the subscription settings screen exposes. The
 * test service reads it when a run ends and reorders the group by the measured delays.
 */
@Composable
private fun AutoSortToggle(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val container = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
    val content = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .clip(shape)
            .background(container, shape)
            .border(
                width = 1.dp,
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = shape,
            )
            .toggleable(value = enabled, role = Role.Switch, onValueChange = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (enabled) {
            Icon(
                painterResource(R.drawable.ic_action_done),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = content,
            )
        }
        Text(
            text = stringResource(R.string.mo_auto_sort),
            style = MaterialTheme.typography.labelLarge,
            color = content,
            maxLines = 1,
        )
    }
}

/** Refresh-shaped shortcut on the traffic card that measures the delays of every server again. */
@Composable
private fun PingActionButton(pinging: Boolean, onPing: () -> Unit) {
    Surface(
        onClick = onPing,
        enabled = !pinging,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_refresh_24dp),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.mo_ping),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CardActionButton(iconRes: Int, contentDescription: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(40.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(iconRes), contentDescription, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}
