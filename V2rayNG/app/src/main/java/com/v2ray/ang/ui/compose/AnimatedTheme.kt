package com.v2ray.ang.ui.compose

import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.v2ray.ang.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Animated themes: each one slowly floats a few soft colour blobs behind the screen content.
 *
 * They sit on top of the chosen [ThemePalette] rather than replacing it, so the accents, cards and
 * text keep their contrast and only the empty background moves. [OFF] draws nothing at all, which
 * is the default and costs no frames.
 */
enum class AnimatedTheme(val key: String) {
    OFF("off"),
    AURORA("aurora"),
    SUNSET("sunset"),
    OCEAN("ocean");

    /** Name of this theme, shared by every picker that lists the choices. */
    @get:StringRes
    val labelRes: Int
        get() = when (this) {
            OFF -> R.string.theme_animated_off
            AURORA -> R.string.theme_animated_aurora
            SUNSET -> R.string.theme_animated_sunset
            OCEAN -> R.string.theme_animated_ocean
        }

    companion object {
        fun fromKey(raw: String?): AnimatedTheme =
            entries.firstOrNull { it.key == raw } ?: OFF
    }
}

/** How far one full drift of the blobs takes; slow enough to read as ambient, not as a spinner. */
private const val DRIFT_MILLIS = 18_000

/** Peak opacity of a blob; enough to see on a flat background, far from washing out the text. */
private const val BLOB_ALPHA_DARK = 0.22f
private const val BLOB_ALPHA_LIGHT = 0.13f

/**
 * Colours of [this] theme. The dark set is lighter so the wash survives a near-black background,
 * and the light set is deeper so it does not disappear on white.
 */
internal fun AnimatedTheme.blobColors(dark: Boolean): List<Color> = when (this) {
    AnimatedTheme.OFF -> emptyList()
    AnimatedTheme.AURORA -> if (dark) {
        listOf(Color(0xFF2DD4BF), Color(0xFF60A5FA), Color(0xFFA78BFA))
    } else {
        listOf(Color(0xFF0E7A82), Color(0xFF1D4ED8), Color(0xFF7C3AED))
    }

    AnimatedTheme.SUNSET -> if (dark) {
        listOf(Color(0xFFFB923C), Color(0xFFF472B6), Color(0xFFFBBF24))
    } else {
        listOf(Color(0xFFEA580C), Color(0xFFDB2777), Color(0xFFD97706))
    }

    AnimatedTheme.OCEAN -> if (dark) {
        listOf(Color(0xFF38BDF8), Color(0xFF2DD4BF), Color(0xFF818CF8))
    } else {
        listOf(Color(0xFF0369A1), Color(0xFF0F766E), Color(0xFF4338CA))
    }
}

/**
 * Draws the animated wash of [animatedTheme] over the whole modifier area. It must stay behind the
 * screen content, and screens that fill their own background simply hide it.
 *
 * Nothing is drawn and no animation runs while [AnimatedTheme.OFF] is selected.
 */
@Composable
fun MoAnimatedBackdrop(
    animatedTheme: AnimatedTheme,
    modifier: Modifier = Modifier,
) {
    val colors = animatedTheme.blobColors(LocalDarkTheme.current)
    if (colors.isEmpty()) return

    val alpha = if (LocalDarkTheme.current) BLOB_ALPHA_DARK else BLOB_ALPHA_LIGHT
    val phase by rememberInfiniteTransition(label = "mo-backdrop").animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = DRIFT_MILLIS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "mo-backdrop-phase",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val radius = max(size.width, size.height) * 0.6f
        val step = (2f * PI).toFloat() / colors.size
        colors.forEachIndexed { index, color ->
            val angle = phase + index * step
            // Each blob orbits the middle of the screen on its own circle, so the three never line
            // up and the movement stays visible without ever sweeping the whole page.
            val center = Offset(
                x = size.width * (0.5f + 0.32f * cos(angle)),
                y = size.height * (0.42f + 0.24f * sin(angle + index)),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = alpha), Color.Transparent),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
    }
}
