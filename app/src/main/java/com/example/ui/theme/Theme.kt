package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.models.ThemeMode

@Immutable
data class DoodhDiaryExtendedColors(
    val paid: Color,
    val paidContainer: Color,
    val partial: Color,
    val partialContainer: Color,
    val pending: Color,
    val pendingContainer: Color,
    val advance: Color,
    val advanceContainer: Color,
    val gold: Color,
    val goldContainer: Color,
    val subtleBorder: Color,
    val cardElevated: Color
)

val LightExtendedColors = DoodhDiaryExtendedColors(
    paid = StatusPaidGreen,
    paidContainer = StatusPaidContainer,
    partial = StatusPartialAmber,
    partialContainer = StatusPartialContainer,
    pending = StatusPendingRed,
    pendingContainer = StatusPendingContainer,
    advance = StatusAdvanceBlue,
    advanceContainer = StatusAdvanceContainer,
    gold = SubtleGold,
    goldContainer = SoftGoldContainer,
    subtleBorder = SubtleBorderLight,
    cardElevated = CardCream
)

val DarkExtendedColors = DoodhDiaryExtendedColors(
    paid = StatusPaidGreenDark,
    paidContainer = StatusPaidContainerDark,
    partial = StatusPartialAmberDark,
    partialContainer = StatusPartialContainerDark,
    pending = StatusPendingRedDark,
    pendingContainer = StatusPendingContainerDark,
    advance = StatusAdvanceBlueDark,
    advanceContainer = StatusAdvanceContainerDark,
    gold = BrushedGoldDark,
    goldContainer = DarkGoldContainer,
    subtleBorder = SubtleBorderDark,
    cardElevated = CharcoalPineElevated
)

val LocalExtendedColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColorScheme = lightColorScheme(
    primary = DeepForestGreen,
    onPrimary = Color.White,
    primaryContainer = SoftSageSurface,
    onPrimaryContainer = DeepForestGreen,
    secondary = MutedGreen,
    onSecondary = Color.White,
    secondaryContainer = SoftCream,
    onSecondaryContainer = DeepForestGreen,
    tertiary = SubtleGold,
    onTertiary = Color.White,
    tertiaryContainer = SoftGoldContainer,
    onTertiaryContainer = DarkGoldText,
    background = WarmWhite,
    onBackground = DarkCharcoal,
    surface = CardCream,
    onSurface = DarkCharcoal,
    surfaceVariant = SoftCream,
    onSurfaceVariant = CharcoalMuted,
    outline = SubtleBorderLight,
    outlineVariant = Color(0xFFECE6DA),
    error = StatusPendingRed,
    onError = Color.White,
    errorContainer = StatusPendingContainer,
    onErrorContainer = StatusPendingRed
)

private val DarkColorScheme = darkColorScheme(
    primary = LuminousMintPrimary,
    onPrimary = DeepOnPrimaryDark,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = Color(0xFFC8F3DF),
    secondary = Color(0xFF8CC5A9),
    onSecondary = DeepOnPrimaryDark,
    secondaryContainer = CharcoalPineElevated,
    onSecondaryContainer = WarmIvoryText,
    tertiary = BrushedGoldDark,
    onTertiary = Color(0xFF2E2208),
    tertiaryContainer = DarkGoldContainer,
    onTertiaryContainer = Color(0xFFFBE2A2),
    background = ObsidianBackground,
    onBackground = WarmIvoryText,
    surface = CharcoalPineSurface,
    onSurface = WarmIvoryText,
    surfaceVariant = CharcoalPineElevated,
    onSurfaceVariant = MutedIvoryText,
    outline = SubtleBorderDark,
    outlineVariant = Color(0xFF1F2D26),
    error = StatusPendingRedDark,
    onError = Color(0xFF3E1008),
    errorContainer = StatusPendingContainerDark,
    onErrorContainer = StatusPendingRedDark
)

val DoodhDiaryShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun DoodhDiaryTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalExtendedColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DoodhDiaryTypography,
            shapes = DoodhDiaryShapes,
            content = content
        )
    }
}
