package com.v2ray.ang.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.v2ray.ang.R
import com.v2ray.ang.dto.AppMessage

/**
 * Banners the panel asked the app to show, stacked above the subscription details card.
 *
 * A dismissible banner carries a close button; a pinned one has none, so it stays on screen until
 * the owner edits or deletes it in the panel. A message with a link shows the button under its text
 * and opens the address in the browser.
 */
@Composable
internal fun InAppMessageBanners(
    messages: List<AppMessage>,
    onDismiss: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Called when a banner is laid out; the panel counts one "seen" per message per app run. */
    onShown: (AppMessage) -> Unit = {}
) {
    if (messages.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        messages.forEach { message ->
            // Only a banner that reached composition counts as seen.
            LaunchedEffect(message.id) { onShown(message) }
            InAppMessageCard(message = message, onDismiss = onDismiss, onOpenLink = onOpenLink)
        }
    }
}

/**
 * A panel message placed as a pop-up: it covers the main screen until it is closed or the owner
 * removes it. A pinned pop-up suppresses the close action entirely, including the back gesture.
 */
@Composable
internal fun InAppMessageDialogs(
    messages: List<AppMessage>,
    onDismiss: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    /** Called once when the pop-up is on screen; the panel counts it as a view. */
    onShown: (AppMessage) -> Unit = {}
) {
    val message = messages.firstOrNull() ?: return
    val link = message.linkUrl
    LaunchedEffect(message.id) { onShown(message) }
    Dialog(
        onDismissRequest = { if (message.dismissible) onDismiss(message.id) },
        properties = DialogProperties(
            dismissOnBackPress = message.dismissible,
            dismissOnClickOutside = message.dismissible,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 400.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                shadowElevation = 10.dp
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    MessageBadge()
                    Spacer(Modifier.height(16.dp))
                    if (message.title.isNotBlank()) {
                        Text(
                            text = message.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(
                        text = message.body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 22.sp
                    )
                    Spacer(Modifier.height(20.dp))
                    if (!link.isNullOrBlank()) {
                        Button(
                            onClick = { onOpenLink(link) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = message.linkLabel?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.mo_message_open_link),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    if (message.dismissible) {
                        if (!link.isNullOrBlank()) Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = { onDismiss(message.id) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.mo_message_close),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InAppMessageCard(
    message: AppMessage,
    onDismiss: (String) -> Unit,
    onOpenLink: (String) -> Unit
) {
    val link = message.linkUrl
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        tonalElevation = 2.dp,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(
                start = 14.dp,
                top = 12.dp,
                bottom = 12.dp,
                end = if (message.dismissible) 4.dp else 14.dp
            ),
            verticalAlignment = Alignment.Top
        ) {
            // The badge sits on the title line; a 2dp nudge centres it against the text.
            Spacer(Modifier.height(2.dp))
            MessageBadge()
            Spacer(Modifier.size(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (message.title.isNotBlank()) {
                    Text(
                        text = message.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    text = message.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 21.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
                if (!link.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { onOpenLink(link) },
                        modifier = Modifier.heightIn(min = 38.dp),
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = message.linkLabel?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.mo_message_open_link),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
            if (message.dismissible) {
                IconButton(onClick = { onDismiss(message.id) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close_24dp),
                        contentDescription = stringResource(R.string.mo_message_dismiss),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/** Small tinted mark that labels a card as a message from the panel, not a system alert. */
@Composable
private fun MessageBadge() {
    Icon(
        painter = painterResource(R.drawable.ic_info_24dp),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp)
    )
}
