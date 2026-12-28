package com.v2ray.ang.ui.compose

import android.app.Activity
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private val LightColor = lightColorScheme(
    primary = Color(0xFF0E7A82), // Calm Teal
    onPrimary = Color(0xFFFFFFFF), // White, 5.4:1 on primary
    primaryContainer = Color(0xFFD6F0F1), // Pale Teal
    onPrimaryContainer = Color(0xFF06383B), // Near Black, 14.6:1 on container
    secondary = Color(0xFFA65E10), // Warm Amber, 5.1:1 on white
    onSecondary = Color(0xFFFFFFFF), // White
    secondaryContainer = Color(0xFFFBEED3), // Pale Sand
    onSecondaryContainer = Color(0xFF2A1B00), // Dark Brown
    tertiary = Color(0xFF4358C8), // Indigo accent for links and support
    onTertiary = Color(0xFFFFFFFF), // White
    tertiaryContainer = Color(0xFFE4E8FB), // Pale Indigo
    onTertiaryContainer = Color(0xFF101B4A), // Dark Indigo
    error = Color(0xFFB3261E), // Red
    errorContainer = Color(0xFFFFDAD6), // Light Red
    onError = Color(0xFFFFFFFF), // White
    onErrorContainer = Color(0xFF410002), // Dark Red
    background = Color(0xFFEDF1F6), // Page: one step below the cards so they read as raised
    onBackground = Color(0xFF101828), // Ink, 15.9:1 on background
    surface = Color(0xFFF7F9FC), // Sheet
    onSurface = Color(0xFF101828), // Ink
    surfaceVariant = Color(0xFFE6EAF0), // Track / chip fill
    onSurfaceVariant = Color(0xFF465468), // Muted Ink, 7.4:1
    outline = Color(0xFF78879B), // Control border, 3.4:1
    outlineVariant = Color(0xFFD3DAE3), // Divider / card border
    inverseSurface = Color(0xFF101828), // Ink
    inverseOnSurface = Color(0xFFF3F5F9), // Near White
    inversePrimary = Color(0xFF6FD9DD), // Light Teal
    scrim = Color(0xFF000000), // Black
    surfaceTint = Color(0xFF0E7A82), // Calm Teal
    surfaceContainerLowest = Color(0xFFFFFFFF), // White
    surfaceContainerLow = Color(0xFFFFFFFF), // White
    surfaceContainer = Color(0xFFFFFFFF), // Cards: the lightest plane
    surfaceContainerHigh = Color(0xFFF5F8FC), // Pressed / grouped card
    surfaceContainerHighest = Color(0xFFEAF0F7), // Fields and chips
)

private val DarkColor = darkColorScheme(
    primary = Color(0xFF5FD4D0), // Soft Teal, 10.6:1 on background
    onPrimary = Color(0xFF04282A), // Near Black, 8.6:1 on primary
    primaryContainer = Color(0xFF123B3D), // Selected surface
    onPrimaryContainer = Color(0xFFE6F7F6), // Near White, 12.4:1 on container
    secondary = Color(0xFFF2C063), // Warm Amber, 11.2:1 on background
    onSecondary = Color(0xFF2A1B00), // Dark Brown
    secondaryContainer = Color(0xFF3A2C0C), // Dark Amber
    onSecondaryContainer = Color(0xFFFBEED3), // Pale Sand
    tertiary = Color(0xFF9AAAEA), // Soft Indigo
    onTertiary = Color(0xFF101B4A), // Dark Indigo
    tertiaryContainer = Color(0xFF1A2452), // Deep Indigo
    onTertiaryContainer = Color(0xFFDDE3FB), // Pale Indigo
    error = Color(0xFFF87171), // Red, 6.6:1 on background
    errorContainer = Color(0xFF3A1620), // Dark Red
    onError = Color(0xFF2A0606), // Deep Red
    onErrorContainer = Color(0xFFFFD9D6), // Light Red
    background = Color(0xFF0B1120), // Midnight
    onBackground = Color(0xFFF3F5F9), // Near White, 17.1:1
    surface = Color(0xFF0B1120), // Midnight
    onSurface = Color(0xFFF3F5F9), // Near White
    surfaceVariant = Color(0xFF232D42), // Track / chip fill
    onSurfaceVariant = Color(0xFFA6B2C6), // Muted, 8.1:1
    outline = Color(0xFF586580), // Control border, 3.2:1
    outlineVariant = Color(0xFF232C40), // Divider / card border
    inverseSurface = Color(0xFFF3F5F9), // Near White
    inverseOnSurface = Color(0xFF0B1120), // Midnight
    inversePrimary = Color(0xFF0E7A82), // Calm Teal
    scrim = Color(0xFF000000), // Black
    surfaceTint = Color(0xFF5FD4D0), // Soft Teal
    surfaceContainerLowest = Color(0xFF080D18), // Below background
    surfaceContainerLow = Color(0xFF101827), // Raised
    surfaceContainer = Color(0xFF16202F), // Cards: one clear step above the page
    surfaceContainerHigh = Color(0xFF1C2839), // Prominent cards
    surfaceContainerHighest = Color(0xFF233044), // Menus / sheets
)

/**
 * The connection control of the main screen. Both connect in one tap; the bar also needs a drag,
 * which makes an accidental start or stop less likely in a pocket.
 */
enum class ConnectControl(val key: String) {
    BUTTON("button"),
    SLIDE("slide");

    /** Name of this control, shared by every picker that lists the choices. */
    @get:StringRes
    val labelRes: Int
        get() = when (this) {
            BUTTON -> R.string.theme_connect_control_button
            SLIDE -> R.string.theme_connect_control_slide
        }

    companion object {
        fun fromKey(raw: String?): ConnectControl =
            entries.firstOrNull { it.key == raw } ?: BUTTON
    }
}

/**
 * Accent palettes the user picks between at first launch and in settings.
 *
 * Every palette keeps the shared neutral structure and swaps only the accent roles, except [MONO],
 * which is a neutral black-and-white scheme of its own so it never inherits a coloured tint.
 */
enum class ThemePalette(val key: String) {
    TEAL("teal"),
    PINK("pink"),
    BLUE("blue"),
    MONO("mono"),
    GREEN("green");

    /** Name of this palette, shared by every picker that lists the choices. */
    @get:StringRes
    val labelRes: Int
        get() = when (this) {
            TEAL -> R.string.theme_palette_teal
            PINK -> R.string.theme_palette_pink
            BLUE -> R.string.theme_palette_blue
            MONO -> R.string.theme_palette_mono
            GREEN -> R.string.theme_palette_green
        }

    companion object {
        fun fromKey(raw: String?): ThemePalette =
            entries.firstOrNull { it.key == raw } ?: TEAL
    }
}

private fun ColorScheme.withAccent(
    primary: Color,
    onPrimary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    inversePrimary: Color,
): ColorScheme = copy(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    inversePrimary = inversePrimary,
    surfaceTint = primary,
)

private val PinkLight = LightColor.withAccent(
    primary = Color(0xFFC2185B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFBD8E5),
    onPrimaryContainer = Color(0xFF3D0021),
    inversePrimary = Color(0xFFFFB1CD),
)

private val PinkDark = DarkColor.withAccent(
    primary = Color(0xFFF48FB1),
    onPrimary = Color(0xFF3A0021),
    primaryContainer = Color(0xFF5A1136),
    onPrimaryContainer = Color(0xFFFFD9E5),
    inversePrimary = Color(0xFFC2185B),
)

private val BlueLight = LightColor.withAccent(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDE4FF),
    onPrimaryContainer = Color(0xFF0A1E4A),
    inversePrimary = Color(0xFF9DB6FF),
)

private val BlueDark = DarkColor.withAccent(
    primary = Color(0xFF9DB6FF),
    onPrimary = Color(0xFF0A1E4A),
    primaryContainer = Color(0xFF16234C),
    onPrimaryContainer = Color(0xFFDDE4FF),
    inversePrimary = Color(0xFF1D4ED8),
)

private val GreenLight = LightColor.withAccent(
    primary = Color(0xFF15803D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8F3DF),
    onPrimaryContainer = Color(0xFF06331A),
    inversePrimary = Color(0xFF7BE0A3),
)

private val GreenDark = DarkColor.withAccent(
    primary = Color(0xFF7BE0A3),
    onPrimary = Color(0xFF05301B),
    primaryContainer = Color(0xFF11402A),
    onPrimaryContainer = Color(0xFFD8F3DF),
    inversePrimary = Color(0xFF15803D),
)

/** Paper-white scheme: black type and borders, no accent colour at all. */
private val MonoLight = LightColor.copy(
    primary = Color(0xFF0A0A0A),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE6E6E6),
    onPrimaryContainer = Color(0xFF0A0A0A),
    secondary = Color(0xFF3D3D3D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEFEFEF),
    onSecondaryContainer = Color(0xFF0A0A0A),
    tertiary = Color(0xFF3D3D3D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEFEFEF),
    onTertiaryContainer = Color(0xFF0A0A0A),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF0A0A0A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0A0A0A),
    surfaceVariant = Color(0xFFE6E6E6),
    onSurfaceVariant = Color(0xFF454545),
    outline = Color(0xFF767676),
    outlineVariant = Color(0xFFD9D9D9),
    inverseSurface = Color(0xFF0A0A0A),
    inverseOnSurface = Color(0xFFF5F5F5),
    inversePrimary = Color(0xFFF5F5F5),
    surfaceTint = Color(0xFF0A0A0A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFF2F2F2),
)

/** True-black scheme: white type on pure black, still without an accent colour. */
private val MonoDark = DarkColor.copy(
    primary = Color(0xFFF5F5F5),
    onPrimary = Color(0xFF0A0A0A),
    primaryContainer = Color(0xFF2A2A2A),
    onPrimaryContainer = Color(0xFFF5F5F5),
    secondary = Color(0xFFD0D0D0),
    onSecondary = Color(0xFF0A0A0A),
    secondaryContainer = Color(0xFF262626),
    onSecondaryContainer = Color(0xFFF5F5F5),
    tertiary = Color(0xFFD0D0D0),
    onTertiary = Color(0xFF0A0A0A),
    tertiaryContainer = Color(0xFF262626),
    onTertiaryContainer = Color(0xFFF5F5F5),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F5),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = Color(0xFF1F1F1F),
    onSurfaceVariant = Color(0xFFB5B5B5),
    outline = Color(0xFF6B6B6B),
    outlineVariant = Color(0xFF2A2A2A),
    inverseSurface = Color(0xFFF5F5F5),
    inverseOnSurface = Color(0xFF0A0A0A),
    inversePrimary = Color(0xFF0A0A0A),
    surfaceTint = Color(0xFFF5F5F5),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF111111),
    surfaceContainerHigh = Color(0xFF161616),
    surfaceContainerHighest = Color(0xFF1C1C1C),
)

/** Colour scheme of [this] palette for the current light/dark choice. */
val ThemePalette.lightScheme: ColorScheme
    get() = when (this) {
        ThemePalette.TEAL -> LightColor
        ThemePalette.PINK -> PinkLight
        ThemePalette.BLUE -> BlueLight
        ThemePalette.MONO -> MonoLight
        ThemePalette.GREEN -> GreenLight
    }

val ThemePalette.darkScheme: ColorScheme
    get() = when (this) {
        ThemePalette.TEAL -> DarkColor
        ThemePalette.PINK -> PinkDark
        ThemePalette.BLUE -> BlueDark
        ThemePalette.MONO -> MonoDark
        ThemePalette.GREEN -> GreenDark
    }

// Semantic colors

/** Protocol type label; follows the theme so it stays readable on both backgrounds. */
val colorConfigType: Color
    @Composable get() = MaterialTheme.colorScheme.secondary

/**
 * Latency text color: teal for a fast reply, amber for a slow one, red for a failed test.
 */
@Composable
fun pingColor(delayMillis: Long): Color = when {
    delayMillis < 0L -> MaterialTheme.colorScheme.error
    delayMillis < FAST_DELAY_MILLIS -> MaterialTheme.colorScheme.primary
    delayMillis < SLOW_DELAY_MILLIS -> MaterialTheme.colorScheme.secondary
    else -> MaterialTheme.colorScheme.error
}

private const val FAST_DELAY_MILLIS = 300L
private const val SLOW_DELAY_MILLIS = 800L

// Toast Colors 85%
val toastNormalBgLight = Color(0xD90E1424) // Deep Navy
val toastNormalBgDark = Color(0xD9232F4B) // Raised Navy
val toastSuccessBg = Color(0xD90F766E) // Deep Teal
val toastErrorBg = Color(0xD9B3261E) // Red
val toastInfoBg = Color(0xD91D4ED8) // Blue
val toastIconCircleBg = Color(0x33FFFFFF) // Semi-transparent White
val toastTextColor = Color.White // White

/**
 * Type scale shared by every screen: 12/13/14/16/20/24/32sp.
 * Body text stays at the normal weight so long Persian paragraphs do not look bold.
 */
private val AppTypography = Typography(
    // Slightly tightened tracking on the large sizes, the way SF Pro reads on iOS; body text keeps
    // its normal spacing so Persian paragraphs stay comfortable.
    displaySmall = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

/** Corner radii shared by every screen: 8/12/16/20/24dp. */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    // Large is the hero container (subscription card); the list rows stay one step crisper so
    // every surface does not share one radius.
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

object ThemeManager {
    private val _themeMode = MutableStateFlow(
        MmkvManager.decodeSettingsString(AppConfig.PREF_UI_MODE_NIGHT, "0") ?: "0"
    )
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    private val _dynamicColorEnabled = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_DYNAMIC_COLOR, false)
    )
    val dynamicColorEnabled: StateFlow<Boolean> = _dynamicColorEnabled.asStateFlow()

    private val _palette = MutableStateFlow(
        ThemePalette.fromKey(MmkvManager.decodeSettingsString(AppConfig.PREF_THEME_PALETTE))
    )
    val palette: StateFlow<ThemePalette> = _palette.asStateFlow()

    private val _animatedTheme = MutableStateFlow(
        AnimatedTheme.fromKey(MmkvManager.decodeSettingsString(AppConfig.PREF_ANIMATED_THEME))
    )
    val animatedTheme: StateFlow<AnimatedTheme> = _animatedTheme.asStateFlow()

    /** Motion of the whole app; off by default, so the screens are still without a stray frame. */
    private val _animationsEnabled = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_MO_ANIMATIONS, false)
    )
    val animationsEnabled: StateFlow<Boolean> = _animationsEnabled.asStateFlow()

    private val _connectControl = MutableStateFlow(
        ConnectControl.fromKey(MmkvManager.decodeSettingsString(AppConfig.PREF_MO_CONNECT_CONTROL))
    )
    val connectControl: StateFlow<ConnectControl> = _connectControl.asStateFlow()

    /** True until the first-launch picker (or settings) has stored a palette. */
    fun needsPaletteChoice(): Boolean =
        MmkvManager.decodeSettingsString(AppConfig.PREF_THEME_PALETTE).isNullOrBlank()

    fun setPalette(palette: ThemePalette) {
        MmkvManager.encodeSettings(AppConfig.PREF_THEME_PALETTE, palette.key)
        _palette.value = palette
    }

    fun setAnimatedTheme(animatedTheme: AnimatedTheme) {
        MmkvManager.encodeSettings(AppConfig.PREF_ANIMATED_THEME, animatedTheme.key)
        _animatedTheme.value = animatedTheme
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_MO_ANIMATIONS, enabled)
        _animationsEnabled.value = enabled
        MoMotion.enabled = enabled
    }

    fun setConnectControl(control: ConnectControl) {
        MmkvManager.encodeSettings(AppConfig.PREF_MO_CONNECT_CONTROL, control.key)
        _connectControl.value = control
    }

    fun setThemeMode(mode: String) {
        MmkvManager.encodeSettings(AppConfig.PREF_UI_MODE_NIGHT, mode)
        _themeMode.value = mode
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_DYNAMIC_COLOR, enabled)
        _dynamicColorEnabled.value = enabled
    }

    fun refresh() {
        _themeMode.value =
            MmkvManager.decodeSettingsString(AppConfig.PREF_UI_MODE_NIGHT, "0") ?: "0"
        _dynamicColorEnabled.value =
            MmkvManager.decodeSettingsBool(AppConfig.PREF_DYNAMIC_COLOR, false)
        _palette.value =
            ThemePalette.fromKey(MmkvManager.decodeSettingsString(AppConfig.PREF_THEME_PALETTE))
        _animatedTheme.value =
            AnimatedTheme.fromKey(MmkvManager.decodeSettingsString(AppConfig.PREF_ANIMATED_THEME))
        _animationsEnabled.value =
            MmkvManager.decodeSettingsBool(AppConfig.PREF_MO_ANIMATIONS, false)
        MoMotion.enabled = _animationsEnabled.value
        _connectControl.value =
            ConnectControl.fromKey(MmkvManager.decodeSettingsString(AppConfig.PREF_MO_CONNECT_CONTROL))
    }
}

@Composable
fun resolveDarkTheme(): Boolean {
    val mode by ThemeManager.themeMode.collectAsState()
    return when (mode) {
        "1" -> false
        "2" -> true
        else -> isSystemInDarkTheme()
    }
}

val LocalDarkTheme = compositionLocalOf { false }

@Composable
fun AppTheme(
    darkTheme: Boolean = resolveDarkTheme(),
    content: @Composable () -> Unit
) {
    val dynamicColor by ThemeManager.dynamicColorEnabled.collectAsState()
    val palette by ThemeManager.palette.collectAsState()
    val animatedTheme by ThemeManager.animatedTheme.collectAsState()
    val animationsEnabled by ThemeManager.animationsEnabled.collectAsState()
    // The switch is read here, before anything is drawn, so turning motion off takes effect on
    // the next frame and not only after a restart.
    MoMotion.enabled = animationsEnabled
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> palette.darkScheme
        else -> palette.lightScheme
    }
    val snackbarController = rememberAppSnackbarController()

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalDarkTheme provides darkTheme,
        LocalAppSnackbar provides snackbarController
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes
        ) {
            // The page background lives here so the animated theme can wash over it, and a screen
            // that paints its own background simply hides the wash.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorScheme.background)
            ) {
                // A moving backdrop is motion too, so the switch silences it as well.
                MoAnimatedBackdrop(
                    animatedTheme = if (animationsEnabled) animatedTheme else AnimatedTheme.OFF
                )
                AppSnackbarBridge(controller = snackbarController)
                content()
                AppSnackbarHost(hostState = snackbarController.hostState)
            }
        }
    }
}
