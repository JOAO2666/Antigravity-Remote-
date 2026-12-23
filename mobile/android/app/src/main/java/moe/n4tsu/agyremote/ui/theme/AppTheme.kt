package moe.n4tsu.agyremote.ui.theme

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.androidworkspace.ui.i18n.AppLanguage
import com.androidworkspace.ui.i18n.AppLocalization
import com.androidworkspace.ui.i18n.LocalAppLanguage
import com.androidworkspace.ui.theme.AppThemePalette
import com.androidworkspace.ui.theme.ExpressiveShapes
import com.androidworkspace.ui.theme.LocalIsDarkTheme
import com.androidworkspace.ui.theme.LocalReducedMotion
import kotlin.math.PI

/** Design tokens, spec section 1. */
@Immutable
data class AppColors(
    val isDark: Boolean,
    val surface: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val sidebarActivePill: Color,
    val userBubble: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val onSurfaceMuted: Color,
    val outlineVariant: Color,
    val primary: Color,
    val accentFill: Color,
    val onAccentFill: Color,
    val accentFillMuted: Color,
    val stopButtonFill: Color,
    val accentRing: Color,
    val connectedGreen: Color,
    val warningAmber: Color,
    val errorRed: Color,
) {
    /** Brand ramp; washed 30 % toward white in light mode. */
    val ramp: List<Color> = Brand.ramp.map { if (isDark) it else lerp(it, Color.White, 0.30f) }
}

object Brand {
    val mint = Color(0xFF1AD1B8)
    val sky = Color(0xFF38A8FA)
    val violet = Color(0xFF8F6BFF)
    val rose = Color(0xFFFF709E)
    val ramp = listOf(mint, sky, violet, rose)
}

val LightColors = AppColors(
    isDark = false,
    surface = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F9F9),
    surfaceContainer = Color(0xFFEEF3F3),
    surfaceContainerHigh = Color(0xFFE6EDED),
    surfaceContainerHighest = Color(0xFFD9E2E2),
    sidebarActivePill = Color(0xFFE3ECEC),
    userBubble = Color(0xFFE6EDED),
    onSurface = Color(0xFF1A1F20),
    onSurfaceVariant = Color(0xFF5A6668),
    onSurfaceMuted = Color(0xFF6F7A7C),
    outlineVariant = Color(0xFFC2CBCB),
    primary = Color(0xFF15803D),
    accentFill = Color(0xFF111111),
    onAccentFill = Color(0xFFFFFFFF),
    accentFillMuted = Color(0xFFC9CDD1),
    stopButtonFill = Color(0xFFDDE5E5),
    accentRing = Color(0xFF9AA0A6),
    connectedGreen = Color(0xFF15803D),
    warningAmber = Color(0xFFB45309),
    errorRed = Color(0xFFB42318),
)

val DarkColors = AppColors(
    isDark = true,
    surface = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0B0E0F),
    surfaceContainer = Color(0xFF14181A),
    surfaceContainerHigh = Color(0xFF1B2023),
    surfaceContainerHighest = Color(0xFF262C30),
    sidebarActivePill = Color(0xFF12171A),
    userBubble = Color(0xFF182024),
    onSurface = Color(0xFFEEF2F1),
    onSurfaceVariant = Color(0xFF98A3A6),
    onSurfaceMuted = Color(0xFF6F7A7D),
    outlineVariant = Color(0xFF343C40),
    primary = Color(0xFF6EE7A0),
    accentFill = Color(0xFFF2F2F2),
    onAccentFill = Color(0xFF0B0B0C),
    accentFillMuted = Color(0xFF3A3D42),
    stopButtonFill = Color(0xFF262C30),
    accentRing = Color(0xFF5F6368),
    connectedGreen = Color(0xFF6EE7A0),
    warningAmber = Color(0xFFFBBF4A),
    errorRed = Color(0xFFFDA29B),
)

val LocalAppColors = staticCompositionLocalOf { LightColors }

/** Theme palette options unifying AGY Remote Glass, Material You, and Android WorkSpace pale presets. */
enum class ThemePaletteOption(val id: String, val labelEn: String, val labelPt: String) {
    DEFAULT_GLASS("default_glass", "AGY Glass", "AGY Glass"),
    DYNAMIC_YOU("dynamic_you", "Material You", "Material You"),
    PALE_MIST("pale_mist", "Mist", "Névoa"),
    PALE_SAGE("pale_sage", "Sage", "Sálvia"),
    PALE_LAVENDER("pale_lavender", "Lavender", "Lavanda"),
    PALE_ROSE("pale_rose", "Rose", "Rosa"),
    PALE_SAND("pale_sand", "Sand", "Areia");

    companion object {
        fun fromId(id: String?): ThemePaletteOption =
            entries.firstOrNull { it.id == id } ?: DEFAULT_GLASS
    }
}

object AppType {
    fun sans(size: Float, weight: FontWeight = FontWeight.Normal, color: Color = Color.Unspecified) =
        TextStyle(fontSize = size.sp, fontWeight = weight, color = color, fontFamily = FontFamily.Default)

    fun mono(size: Float, weight: FontWeight = FontWeight.Normal, color: Color = Color.Unspecified) =
        TextStyle(fontSize = size.sp, fontWeight = weight, color = color, fontFamily = FontFamily.Monospace)

    val sidebarTitle = sans(22f)
    val sidebarItem = sans(16.5f)
    val headerBrand = sans(17.5f, FontWeight.Medium)
    val headerModel = sans(17.5f)
    val body = sans(16.5f)
    val secondaryBody = sans(14.5f)
    val label = sans(14f, FontWeight.Medium)
    val smallLabel = sans(12.5f)
    val code = mono(13f)
}

/** Metrics, spec section 1. */
object Metrics {
    const val HEADER_HEIGHT = 46f
    const val HEADER_BUTTON = 42f
    const val SIDEBAR_BUTTON = 44f
    const val COMPOSER_HEIGHT = 58f
    const val COMPOSER_MARGIN_IDLE = 24f
    const val COMPOSER_MARGIN_FOCUSED = 14f
    const val COMPOSER_BOTTOM = 10f
    const val COMPOSER_MAX_WIDTH = 660f
    const val BUBBLE_RADIUS = 24f
    const val MESSAGE_SPACING = 22f
    const val USER_SIDE_PADDING = 16f
    const val AGENT_SIDE_PADDING = 20f
}

/**
 * SwiftUI-style springs (response, damping fraction) mapped to Compose springs:
 * stiffness = (2π / response)², dampingRatio = dampingFraction.
 */
object Motion {
    fun <T> spring(response: Float, damping: Float, visibilityThreshold: T? = null): FiniteAnimationSpec<T> {
        val omega = 2 * PI.toFloat() / response
        return spring(dampingRatio = damping, stiffness = omega * omega, visibilityThreshold = visibilityThreshold)
    }

    fun <T> drawerOpen() = spring<T>(0.34f, 0.92f)
    fun <T> drawerClose() = spring<T>(0.26f, Spring.DampingRatioNoBouncy)
    fun <T> segmented() = spring<T>(0.28f, 0.84f)
    fun <T> inputMorph() = spring<T>(0.30f, 0.86f)
    fun <T> listPress() = spring<T>(0.22f, 0.88f)

    /** Duration of the melt transition (seconds → ms). */
    const val MELT_MS = 500
}

enum class ThemeSetting { SYSTEM, DARK, LIGHT }

private fun readReducedMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

private fun appColorsFromScheme(dark: Boolean, s: ColorScheme): AppColors {
    val base = if (dark) DarkColors else LightColors
    return base.copy(
        isDark = dark,
        surface = s.surface,
        surfaceContainerLow = s.surfaceContainerLow,
        surfaceContainer = s.surfaceContainer,
        surfaceContainerHigh = s.surfaceContainerHigh,
        surfaceContainerHighest = s.surfaceContainerHighest,
        sidebarActivePill = if (dark) s.surfaceContainerHigh else s.secondaryContainer.copy(alpha = 0.65f),
        userBubble = s.secondaryContainer,
        onSurface = s.onSurface,
        onSurfaceVariant = s.onSurfaceVariant,
        onSurfaceMuted = s.onSurfaceVariant.copy(alpha = 0.72f),
        outlineVariant = s.outlineVariant,
        primary = s.primary,
        accentFill = s.primary,
        onAccentFill = s.onPrimary,
        accentFillMuted = s.primary.copy(alpha = 0.35f),
        stopButtonFill = s.surfaceContainerHighest,
        accentRing = s.outline,
        errorRed = s.error,
    )
}

private fun defaultGlassScheme(dark: Boolean, colors: AppColors): ColorScheme = if (dark) {
    darkColorScheme(
        primary = colors.primary,
        onPrimary = Color(0xFF042614),
        primaryContainer = Color(0xFF123B26),
        onPrimaryContainer = Color(0xFFC2FAD8),
        secondary = Color(0xFF98A3A6),
        onSecondary = Color(0xFF14181A),
        secondaryContainer = Color(0xFF1E262B),
        onSecondaryContainer = Color(0xFFEEF2F1),
        tertiary = Brand.violet,
        onTertiary = Color(0xFF1B0B47),
        tertiaryContainer = Color(0xFF2E2252),
        onTertiaryContainer = Color(0xFFE7DEFF),
        background = colors.surface,
        surface = colors.surface,
        onSurface = colors.onSurface,
        onBackground = colors.onSurface,
        surfaceVariant = colors.surfaceContainerHigh,
        onSurfaceVariant = colors.onSurfaceVariant,
        inverseSurface = colors.onSurface,
        inverseOnSurface = colors.surfaceContainer,
        surfaceContainerLowest = Color(0xFF060809),
        surfaceContainerLow = colors.surfaceContainerLow,
        surfaceContainer = colors.surfaceContainer,
        surfaceContainerHigh = colors.surfaceContainerHigh,
        surfaceContainerHighest = colors.surfaceContainerHighest,
        outline = Color(0xFF5F6368),
        outlineVariant = colors.outlineVariant,
        error = colors.errorRed,
        onError = Color(0xFF470804),
        errorContainer = Color(0xFF5E1B16),
        onErrorContainer = Color(0xFFFFDAD6),
    )
} else {
    lightColorScheme(
        primary = colors.primary,
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD6F5E0),
        onPrimaryContainer = Color(0xFF073619),
        secondary = Color(0xFF5A6668),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFE3ECEC),
        onSecondaryContainer = Color(0xFF1A1F20),
        tertiary = Color(0xFF6747D8),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFEAE2FF),
        onTertiaryContainer = Color(0xFF200A5E),
        background = colors.surface,
        surface = colors.surface,
        onSurface = colors.onSurface,
        onBackground = colors.onSurface,
        surfaceVariant = colors.surfaceContainerHigh,
        onSurfaceVariant = colors.onSurfaceVariant,
        inverseSurface = Color(0xFF1E2426),
        inverseOnSurface = Color(0xFFF2F5F5),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = colors.surfaceContainerLow,
        surfaceContainer = colors.surfaceContainer,
        surfaceContainerHigh = colors.surfaceContainerHigh,
        surfaceContainerHighest = colors.surfaceContainerHighest,
        outline = Color(0xFF7B8789),
        outlineVariant = colors.outlineVariant,
        error = colors.errorRed,
        onError = Color.White,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )
}

@Composable
fun AppTheme(
    setting: ThemeSetting,
    paletteId: String = "default_glass",
    languageCode: String = "system",
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dark = when (setting) {
        ThemeSetting.SYSTEM -> isSystemInDarkTheme()
        ThemeSetting.DARK -> true
        ThemeSetting.LIGHT -> false
    }
    val palette = ThemePaletteOption.fromId(paletteId)
    val scheme = remember(dark, palette, context) {
        when (palette) {
            ThemePaletteOption.DEFAULT_GLASS -> defaultGlassScheme(dark, if (dark) DarkColors else LightColors)
            ThemePaletteOption.DYNAMIC_YOU -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                } else {
                    defaultGlassScheme(dark, if (dark) DarkColors else LightColors)
                }
            }
            else -> {
                val p = AppThemePalette.fromId(palette.id)
                if (dark) p.darkScheme else p.lightScheme
            }
        }
    }
    val colors = remember(dark, palette, scheme) {
        if (palette == ThemePaletteOption.DEFAULT_GLASS) {
            if (dark) DarkColors else LightColors
        } else {
            appColorsFromScheme(dark, scheme)
        }
    }
    val reducedMotion = remember(context) { readReducedMotion(context) }
    val appLanguage: AppLanguage = remember(languageCode) { AppLocalization.resolve(languageCode) }
    CompositionLocalProvider(
        LocalAppColors provides colors,
        LocalIsDarkTheme provides dark,
        LocalReducedMotion provides reducedMotion,
        LocalAppLanguage provides appLanguage,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = ExpressiveShapes,
            content = content,
        )
    }
}

val C: AppColors
    @Composable get() = LocalAppColors.current
