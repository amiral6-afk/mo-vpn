package com.v2ray.ang.ui.compose

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R

/** Corner radius of the square header/menu buttons in the minimal MO design. */
private val IconButtonShape = RoundedCornerShape(10.dp)
/** Corner radius of the primary/secondary action buttons in the minimal MO design. */
private val ActionButtonShape = RoundedCornerShape(12.dp)
private const val PRIMARY_BUTTON_HEIGHT = 48
private const val SECONDARY_BUTTON_HEIGHT = 48
private const val ICON_BUTTON_SIZE = 40

/**
 * Square bordered icon button used in top bars and card headers.
 *
 * The icon carries [contentDescription] because this whole surface is the single activation
 * target; decorative icons elsewhere must pass null.
 */
@Composable
fun MoIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .size(ICON_BUTTON_SIZE.dp)
            .moPressScale(interaction),
        interactionSource = interaction,
        shape = IconButtonShape,
        // Ghost button: a bare icon marks the target, so no tile fill and no hairline outline
        // compete with the title next to it.
        color = Color.Transparent,
        contentColor = tint,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp),
                tint = if (enabled) tint else tint.copy(alpha = 0.45f),
            )
        }
    }
}

/** Screen header used by secondary screens: a square back button followed by the page title. */
@Composable
fun MoScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MoIconButton(
            iconRes = R.drawable.ic_arrow_back_24dp,
            contentDescription = stringResource(R.string.acc_back),
            onClick = onBack,
        )
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

/** Flat card surface with the design's 12dp radius; the fill alone separates it. */
@Composable
fun MoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val interaction = remember { MutableInteractionSource() }
    // Pressed state lifts the fill one step: a card reacts to the finger instead of staying flat.
    val pressed by interaction.collectIsPressedAsState()
    val container by animateColorAsState(
        targetValue = if (pressed && onClick != null) MaterialTheme.colorScheme.surfaceContainerHigh
        else MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = MoMotion.settle(),
        label = "mo-card-container",
    )
    val contentModifier = if (onClick == null) {
        modifier
    } else {
        modifier
            .moPressScale(interaction, MoMotion.PRESS_SCALE_SURFACE)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
    }
    Surface(
        modifier = contentModifier,
        shape = shape,
        color = container,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

/** Filled accent action button, 52dp tall. */
@Composable
fun MoPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(PRIMARY_BUTTON_HEIGHT.dp)
            .moPressScale(interaction),
        enabled = enabled,
        interactionSource = interaction,
        shape = ActionButtonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Outlined accent action button, 52dp tall, with an optional leading icon. */
@Composable
fun MoSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes iconRes: Int? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(SECONDARY_BUTTON_HEIGHT.dp)
            .moPressScale(interaction),
        enabled = enabled,
        interactionSource = interaction,
        shape = ActionButtonShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.primary,
        ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 6dp rounded progress track used by subscription and traffic cards. */
@Composable
fun MoProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp)),
        color = color,
        trackColor = MaterialTheme.colorScheme.surface,
        // The stock indicator ends with a small stop dot and a gap before it; on a 6dp bar that
        // reads as a second mark, so both are removed and the fill ends in its rounded cap.
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/** Muted section label above a list, such as "Servers". */
@Composable
fun MoSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * 52dp drawer/menu row: leading icon, label, and one shared activation node. The row is neutral at
 * rest and fills with the container highlight while the finger is down, like a UIKit table cell.
 */
@Composable
fun MoMenuRow(
    @DrawableRes iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val background by animateColorAsState(
        targetValue = if (pressed) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
        animationSpec = MoMotion.settle(),
        label = "mo-menu-row-background",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .moPressScale(interaction, MoMotion.PRESS_SCALE_SURFACE)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = tint,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Circular avatar carrying an initial; the caller supplies the localized description elsewhere. */
@Composable
fun MoAvatar(
    text: String,
    modifier: Modifier = Modifier,
    sizeDp: Int = 56,
) {
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = if (sizeDp >= 52) MaterialTheme.typography.titleLarge
            else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** Spacer that keeps the design's 12dp rhythm between stacked action buttons. */
@Composable
fun MoActionSpacer() {
    Spacer(Modifier.height(12.dp))
}

/** Width of the drawer sheet: 78% of the window, capped by the design's 300dp on wider screens. */
val DrawerSheetFraction = 0.78f

/** Height of the MO design input rows. */
private const val FIELD_HEIGHT = 52

/**
 * Brand badge of the design: the MO app icon in a rounded tile.
 *
 * The same artwork is the launcher and notification icon, so the drawer and the welcome screen
 * show exactly the mark the user sees outside the app.
 *
 * The badge is decorative; the nearby text carries the app name for accessibility.
 */
@Composable
fun MoLogoBadge(
    modifier: Modifier = Modifier,
    sizeDp: Int = 44,
    iconSizeDp: Int = 24,
) {
    val shape = RoundedCornerShape(if (sizeDp >= 80) 28.dp else 14.dp)
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(shape),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.mo_logo),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}

/**
 * Single-line input of the MO design: surface fill, hairline border, 56dp height and an optional
 * leading icon. [textDirectionLtr] keeps URLs and identifiers in reading order while the text stays
 * aligned to the start edge of the RTL layout, and [trailing] holds inline actions such as the
 * password reveal button.
 */
@Composable
fun MoTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    @DrawableRes leadingIconRes: Int? = null,
    trailing: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    textDirectionLtr: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(12.dp)
    // Alignment follows the *screen* direction, not the direction of the typed run: forcing
    // TextDirection.Ltr made an email start at the far left of an RTL field, so typing looked like
    // it filled the field from the middle and left a gap next to the leading icon.
    val layoutDirection = LocalLayoutDirection.current
    val alignment = when {
        !textDirectionLtr -> TextAlign.Start
        layoutDirection == LayoutDirection.Rtl -> TextAlign.Right
        else -> TextAlign.Left
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        textStyle = textStyle.copy(
            color = MaterialTheme.colorScheme.onSurface,
            textDirection = if (textDirectionLtr) TextDirection.Ltr else TextDirection.Content,
            textAlign = alignment,
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = FIELD_HEIGHT.dp)
                    .clip(shape)
                    // Flat field: the raised fill separates it from the page without an outline.
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (leadingIconRes != null) {
                    Icon(
                        painter = painterResource(leadingIconRes),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            // The hint spans the whole writing area and sits on the same edge the
                            // typed text will use; without fillMaxWidth a wrapped hint collapsed to
                            // a sliver of its box and showed up as "رم...".
                            modifier = Modifier.fillMaxWidth(),
                            style = textStyle.copy(textAlign = alignment),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
                trailing?.invoke()
            }
        },
    )
}
