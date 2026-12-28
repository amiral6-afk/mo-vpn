package com.v2ray.ang.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.ui.compose.AnimatedTheme
import com.v2ray.ang.ui.compose.ConnectControl
import com.v2ray.ang.ui.compose.ThemeManager
import com.v2ray.ang.ui.compose.ThemePalette
import com.v2ray.ang.ui.compose.lightScheme

/**
 * Theme picker opened from the drawer: the accent palette and the animated theme in one place.
 *
 * A choice is applied the moment it is tapped, so the dialog itself is the preview and closing it
 * needs no confirmation. Both values belong to [ThemeManager], the same owner settings uses.
 */
@Composable
fun MainThemeDialog(onDismiss: () -> Unit) {
    val selectedPalette by ThemeManager.palette.collectAsState()
    val selectedAnimatedTheme by ThemeManager.animatedTheme.collectAsState()
    val selectedConnectControl by ThemeManager.connectControl.collectAsState()
    val animationsEnabled by ThemeManager.animationsEnabled.collectAsState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.theme_picker_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel(stringResource(R.string.theme_palette_title))
                ThemePalette.entries.chunked(2).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        row.forEach { palette ->
                            PaletteTile(
                                palette = palette,
                                selected = palette == selectedPalette,
                                onClick = { ThemeManager.setPalette(palette) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        // Keeps the last odd tile half-width instead of stretching it.
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }

                Spacer(Modifier.height(2.dp))
                SectionLabel(stringResource(R.string.theme_animated_title))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnimatedTheme.entries.forEach { theme ->
                        AnimatedTile(
                            theme = theme,
                            selected = theme == selectedAnimatedTheme,
                            onClick = { ThemeManager.setAnimatedTheme(theme) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))
                SectionLabel(stringResource(R.string.theme_motion_title))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Off is the default: the screens stay still until the user asks for motion.
                    listOf(false, true).forEach { enabled ->
                        ChoiceTile(
                            label = stringResource(
                                if (enabled) R.string.theme_motion_on else R.string.theme_motion_off
                            ),
                            selected = enabled == animationsEnabled,
                            onClick = { ThemeManager.setAnimationsEnabled(enabled) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))
                SectionLabel(stringResource(R.string.theme_connect_control_title))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ConnectControl.entries.forEach { control ->
                        ChoiceTile(
                            label = stringResource(control.labelRes),
                            selected = control == selectedConnectControl,
                            onClick = { ThemeManager.setConnectControl(control) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

/** Small header above each group of choices. */
@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** One accent palette: its own colour, its name and the active marker. */
@Composable
private fun PaletteTile(
    palette: ThemePalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val scheme = palette.lightScheme
    Surface(
        modifier = modifier
            .heightIn(min = 44.dp)
            .semantics(mergeDescendants = true) {}
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.small,
        color = scheme.primary,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) colors.onSurface else colors.outlineVariant
        ),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(palette.labelRes),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** One animated theme: its name on the neutral surface, filled while it is the active choice. */
@Composable
private fun AnimatedTile(
    theme: AnimatedTheme,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = ChoiceTile(
    label = stringResource(theme.labelRes),
    selected = selected,
    onClick = onClick,
    modifier = modifier,
)

/** One plain choice of a two-option group, such as motion on or off. */
@Composable
private fun ChoiceTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .heightIn(min = 44.dp)
            .semantics(mergeDescendants = true) {}
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.small,
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHighest,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) colors.primary else colors.outlineVariant
        ),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
