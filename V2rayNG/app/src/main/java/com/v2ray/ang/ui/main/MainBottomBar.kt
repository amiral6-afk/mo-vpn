package com.v2ray.ang.ui.main

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import android.net.TrafficStats
import android.os.Process
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.extension.toTrafficString
import com.v2ray.ang.ui.compose.ConnectControl
import com.v2ray.ang.ui.compose.MoMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val CONNECT_BUTTON_SIZE = 52
/** Height of the drag bar and of its knob, in dp. */
private val SLIDE_HEIGHT = 64.dp
private val SLIDE_KNOB = 52.dp
/** Share of the travel that confirms a start or a stop. */
private const val SLIDE_CONFIRM = 0.72f
private const val TRAFFIC_SAMPLE_MILLIS = 2_000L

/** The two top-level sections of the main screen, chosen from the bar under the connect button. */
enum class MainSection(
    @param:DrawableRes val iconRes: Int,
    @param:StringRes val labelRes: Int,
) {
    Home(R.drawable.ic_home_24dp, R.string.mo_section_home),
    Servers(R.drawable.ic_server_24dp, R.string.mo_section_servers),
}

/**
 * Two-item section bar under the connect card. The selected item is a tinted pill; the other stays
 * muted, so the section the user is in is clear without a full navigation bar.
 */
@Composable
fun MainSectionTabs(
    section: MainSection,
    onSelect: (MainSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MainSection.values().forEach { item ->
                val selected = item == section
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            else Color.Transparent
                        )
                        .selectable(selected = selected, role = Role.Tab) { onSelect(item) },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(item.iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(item.labelRes),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Connection card at the bottom of the main screen. The user picks the control in the theme
 * settings: a round button or a bar that must be dragged. Both send the same service action.
 */
@Composable
fun MainBottomBar(
    displayText: String,
    serverName: String? = null,
    isRunning: Boolean,
    /** Start of the live session; null when the service is not running. */
    connectedSinceMillis: Long? = null,
    /** Which control starts and stops the service. */
    control: ConnectControl = ConnectControl.BUTTON,
    onAction: (MainAction) -> Unit
) {
    when (control) {
        ConnectControl.BUTTON -> ConnectButtonBar(
            displayText = displayText,
            serverName = serverName,
            isRunning = isRunning,
            connectedSinceMillis = connectedSinceMillis,
            onAction = onAction,
        )

        ConnectControl.SLIDE -> ConnectSliderBar(
            displayText = displayText,
            serverName = serverName,
            isRunning = isRunning,
            connectedSinceMillis = connectedSinceMillis,
            onAction = onAction,
        )
    }
}

/** Session length, computed from the real service start. */
@Composable
private fun rememberSessionMillis(connectedSinceMillis: Long?): Long {
    var elapsedMillis by remember { mutableLongStateOf(0L) }
    LaunchedEffect(connectedSinceMillis) {
        val startedAt = connectedSinceMillis
        if (startedAt == null) {
            elapsedMillis = 0L
            return@LaunchedEffect
        }
        while (true) {
            elapsedMillis = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            delay(1_000L)
        }
    }
    return elapsedMillis
}

/** Bytes this app moved since the session started; null when the device does not report them. */
private data class SessionTraffic(val down: Long, val up: Long)

@Composable
private fun rememberSessionTraffic(isRunning: Boolean): SessionTraffic? {
    var traffic by remember { mutableStateOf<SessionTraffic?>(null) }
    LaunchedEffect(isRunning) {
        traffic = null
        if (!isRunning) return@LaunchedEffect
        val uid = Process.myUid()
        val startDown = TrafficStats.getUidRxBytes(uid)
        val startUp = TrafficStats.getUidTxBytes(uid)
        if (startDown == TrafficStats.UNSUPPORTED.toLong() ||
            startUp == TrafficStats.UNSUPPORTED.toLong()
        ) return@LaunchedEffect
        while (true) {
            delay(TRAFFIC_SAMPLE_MILLIS)
            val down = TrafficStats.getUidRxBytes(uid)
            val up = TrafficStats.getUidTxBytes(uid)
            if (down == TrafficStats.UNSUPPORTED.toLong() ||
                up == TrafficStats.UNSUPPORTED.toLong()
            ) break
            traffic = SessionTraffic(
                down = (down - startDown).coerceAtLeast(0L),
                up = (up - startUp).coerceAtLeast(0L),
            )
        }
    }
    return traffic
}

/** Round-button connection card: one tap starts or stops the service. */
@Composable
private fun ConnectButtonBar(
    displayText: String,
    serverName: String?,
    isRunning: Boolean,
    connectedSinceMillis: Long?,
    onAction: (MainAction) -> Unit
) {
    val scope = rememberCoroutineScope()
    val elapsedMillis = rememberSessionMillis(connectedSinceMillis)
    val traffic = rememberSessionTraffic(isRunning)
    val rotationAnim = remember { Animatable(0f) }
    val actionLabel = stringResource(if (isRunning) R.string.acc_stop else R.string.acc_start)
    // Colour eases between the idle and connected states instead of snapping.
    val connectColor by animateColorAsState(
        targetValue = if (isRunning) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        animationSpec = MoMotion.settle(),
        label = "connect-circle"
    )
    val statusColor by animateColorAsState(
        targetValue = if (isRunning) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MoMotion.fade(),
        label = "connect-status"
    )

    LaunchedEffect(isRunning) {
        if (!isRunning) {
            rotationAnim.snapTo(0f)
        }
    }

    // Hero control of the screen: while connected the whole bar takes the tinted container, so the
    // state reads from across the room without changing the layout.
    val barColor by animateColorAsState(
        targetValue = if (isRunning) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = MoMotion.settle(),
        label = "connect-bar"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(22.dp),
        color = barColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(CONNECT_BUTTON_SIZE.dp)
                    .clip(CircleShape)
                    .background(connectColor)
                    .clickable(onClickLabel = actionLabel) {
                        if (!isRunning) {
                            scope.launch {
                                rotationAnim.animateTo(
                                    targetValue = 720f,
                                    // Glides for the whole handshake instead of spinning at a
                                    // constant rate and stopping abruptly.
                                    animationSpec = tween(
                                        durationMillis = 3000,
                                        easing = MoMotion.EaseInOut
                                    )
                                )
                            }
                        }
                        onAction(MainAction.ToggleService)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = if (isRunning) {
                        painterResource(R.drawable.ic_stop_24dp)
                    } else {
                        painterResource(R.drawable.ic_play_24dp)
                    },
                    contentDescription = actionLabel,
                    tint = if (isRunning) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier
                        .size(26.dp)
                        .graphicsLayer { rotationZ = rotationAnim.value }
                )
            }

            Column(Modifier.weight(1f)) {
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = statusColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                // Second line: where the traffic goes and, while connected, how long it has run.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = serverName.orEmpty(),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (traffic != null) {
                        Text(
                            text = stringResource(
                                R.string.mo_traffic_session,
                                traffic.down.toTrafficString(),
                                traffic.up.toTrafficString(),
                            ),
                            modifier = Modifier.padding(start = 6.dp),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    if (isRunning && connectedSinceMillis != null) {
                        Text(
                            text = formatSessionTime(elapsedMillis),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.Medium,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

        }
    }
}

/**
 * Drag-bar connection card. The knob sits at the start edge and the user drags it to the other
 * end to start the service; while connected it waits at the end and a drag back stops it. A tap
 * on the bar does the same, so TalkBack and switch access keep one activation action.
 */
@Composable
private fun ConnectSliderBar(
    displayText: String,
    serverName: String?,
    isRunning: Boolean,
    connectedSinceMillis: Long?,
    onAction: (MainAction) -> Unit
) {
    val scope = rememberCoroutineScope()
    val elapsedMillis = rememberSessionMillis(connectedSinceMillis)
    val traffic = rememberSessionTraffic(isRunning)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val progress = remember { Animatable(if (isRunning) 1f else 0f) }
    val hint = stringResource(if (isRunning) R.string.mo_slide_disconnect else R.string.mo_slide_connect)
    val stateLabel = stringResource(if (isRunning) R.string.acc_stop else R.string.acc_start)

    LaunchedEffect(isRunning) {
        progress.animateTo(if (isRunning) 1f else 0f, MoMotion.settle())
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(22.dp),
        color = if (isRunning) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = displayText,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isRunning) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isRunning && connectedSinceMillis != null) {
                    Text(
                        text = formatSessionTime(elapsedMillis),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SLIDE_HEIGHT)
                    .clip(RoundedCornerShape(SLIDE_HEIGHT / 2))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .semantics(mergeDescendants = true) {
                        role = Role.Switch
                        stateDescription = displayText
                        onClick(label = stateLabel) {
                            onAction(MainAction.ToggleService)
                            true
                        }
                    }
                    .pointerInput(isRunning) {
                        val travel = (size.width - SLIDE_KNOB.toPx()).coerceAtLeast(1f)
                        detectDragGestures(
                            onDragEnd = {
                                val value = progress.value
                                val confirmed = when {
                                    !isRunning && value >= SLIDE_CONFIRM -> true
                                    isRunning && value <= 1f - SLIDE_CONFIRM -> true
                                    else -> false
                                }
                                if (confirmed) {
                                    onAction(MainAction.ToggleService)
                                }
                                // Starting is only shown once isRunning turns true (the LaunchedEffect
                                // above moves the knob); if the start is refused the knob returns to
                                // the start edge instead of staying at the far end.
                                scope.launch {
                                    progress.animateTo(
                                        if (!confirmed && isRunning) 1f else 0f,
                                        MoMotion.settle()
                                    )
                                }
                            },
                        ) { change, drag ->
                            change.consume()
                            val delta = (if (rtl) -drag.x else drag.x) / travel
                            val next = (progress.value + delta).coerceIn(0f, 1f)
                            scope.launch { progress.snapTo(next) }
                        }
                    }
            ) {
                val knobPx = with(density) { SLIDE_KNOB.roundToPx() }
                val travelPx = (constraints.maxWidth - knobPx).coerceAtLeast(1)
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.value.coerceIn(0.001f, 1f))
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                )
                Text(
                    text = hint,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = SLIDE_KNOB + 12.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        // absoluteOffset: the RTL direction is applied below, so the modifier itself
                        // must not mirror the knob a second time.
                        .absoluteOffset {
                            IntOffset(
                                (travelPx * progress.value * (if (rtl) -1 else 1)).roundToInt(),
                                0,
                            )
                        }
                        .size(SLIDE_KNOB)
                        .clip(CircleShape)
                        .background(
                            if (isRunning) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surface
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(
                            if (isRunning) R.drawable.ic_stop_24dp else R.drawable.ic_play_24dp
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = if (isRunning) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = serverName.orEmpty(),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (traffic != null) {
                    Text(
                        text = stringResource(
                            R.string.mo_traffic_session,
                            traffic.down.toTrafficString(),
                            traffic.up.toTrafficString(),
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
