package com.v2ray.ang.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.ui.compose.MoPrimaryButton
import com.v2ray.ang.ui.compose.MoSecondaryButton
import com.v2ray.ang.ui.compose.ThemePalette
import com.v2ray.ang.ui.compose.darkScheme
import com.v2ray.ang.ui.compose.lightScheme

/**
 * First-launch step that asks for the accent palette and the light/dark mode.
 *
 * Both choices are applied as soon as the user taps, so the whole screen is the preview; "Continue"
 * only leaves the step. The picker is also reachable from settings through the same palette values.
 */
@Composable
internal fun ThemePickerContent(
    selectedPalette: ThemePalette,
    darkMode: Boolean,
    onSelectPalette: (ThemePalette) -> Unit,
    onSelectDarkMode: (Boolean) -> Unit,
    onContinue: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(top = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.theme_picker_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onSurface,
        )
        Text(
            text = stringResource(R.string.theme_picker_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))

        ThemePalette.entries.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row.forEach { palette ->
                    PaletteSwatch(
                        palette = palette,
                        selected = palette == selectedPalette,
                        onClick = { onSelectPalette(palette) },
                        modifier = Modifier.weight(1f),
                    )
                }
                // Keeps the last odd card half-width instead of stretching it across the row.
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val lightLabel = stringResource(R.string.theme_mode_light)
            val darkLabel = stringResource(R.string.theme_mode_dark)
            if (darkMode) {
                MoSecondaryButton(
                    text = lightLabel,
                    onClick = { onSelectDarkMode(false) },
                    modifier = Modifier.weight(1f),
                )
            } else {
                MoPrimaryButton(
                    text = lightLabel,
                    onClick = { onSelectDarkMode(false) },
                    modifier = Modifier.weight(1f),
                )
            }
            if (darkMode) {
                MoPrimaryButton(
                    text = darkLabel,
                    onClick = { onSelectDarkMode(true) },
                    modifier = Modifier.weight(1f),
                )
            } else {
                MoSecondaryButton(
                    text = darkLabel,
                    onClick = { onSelectDarkMode(true) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.weight(1f))
        MoPrimaryButton(
            text = stringResource(R.string.theme_picker_continue),
            onClick = onContinue,
        )
    }
}

/** One palette tile: the colour itself, its name, and a marker for the active choice. */
@Composable
private fun PaletteSwatch(
    palette: ThemePalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val scheme = palette.lightScheme
    Column(
        modifier = modifier.selectable(
            selected = selected,
            role = Role.RadioButton,
            onClick = onClick,
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = scheme.primary,
            border = BorderStroke(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) colors.onSurface else colors.outlineVariant,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (selected) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(scheme.onPrimary)
                    )
                }
            }
        }
        Text(
            text = stringResource(palette.labelRes),
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.onSurface else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
