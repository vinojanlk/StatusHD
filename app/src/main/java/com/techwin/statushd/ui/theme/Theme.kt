package com.techwin.statushd.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class StudioTokens(
    val hairlineBorder: Color,
    val privacyAccent: Color,
    val privacyContainer: Color,
    val onPrivacyContainer: Color,
    val elevatedSheet: Color,
    val isDark: Boolean
)

private val DarkStudioTokens = StudioTokens(
    hairlineBorder = HairlineDark,
    privacyAccent = PrivacyShieldDark,
    privacyContainer = PrivacyContainerDark,
    onPrivacyContainer = OnPrivacyContainerDark,
    elevatedSheet = SurfaceElevated,
    isDark = true
)

private val LightStudioTokens = StudioTokens(
    hairlineBorder = HairlineLight,
    privacyAccent = PrivacyShieldLight,
    privacyContainer = PrivacyContainerLight,
    onPrivacyContainer = OnPrivacyContainerLight,
    elevatedSheet = SurfaceElevatedLight,
    isDark = false
)

val LocalStudioTokens = staticCompositionLocalOf { DarkStudioTokens }

val MaterialTheme.studioTokens: StudioTokens
    @Composable get() = LocalStudioTokens.current

private val DarkColorScheme = darkColorScheme(
    primary = PrimaryCyanDark,
    onPrimary = BgDark,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = OnPrimaryContainerDark,
    secondary = SecondaryAmberDark,
    onSecondary = BgDark,
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = OnSecondaryContainerDark,
    tertiary = PrivacyShieldDark,
    onTertiary = BgDark,
    tertiaryContainer = PrivacyContainerDark,
    onTertiaryContainer = OnPrivacyContainerDark,
    background = BgDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceContainerLow = SurfaceDark,
    surfaceContainer = SurfaceDark,
    surfaceContainerHigh = SurfaceElevated,
    surfaceContainerHighest = SurfaceElevated,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = OutlineDark,
    outlineVariant = HairlineDark,
    error = ErrorRed,
    onError = Color.White,
    errorContainer = ErrorRed.copy(alpha = 0.14f),
    onErrorContainer = ErrorRed,
)

private val LightColorScheme = lightColorScheme(
    primary = PrimaryCyanLight,
    onPrimary = Color.White,
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = OnPrimaryContainerLight,
    secondary = SecondaryAmberLight,
    onSecondary = Color.White,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OnSecondaryContainerLight,
    tertiary = PrivacyShieldLight,
    onTertiary = Color.White,
    tertiaryContainer = PrivacyContainerLight,
    onTertiaryContainer = OnPrivacyContainerLight,
    background = BgLight,
    onBackground = TextPrimaryLight,
    surface = SurfaceLight,
    onSurface = TextPrimaryLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceLight,
    surfaceContainerHigh = SurfaceElevatedLight,
    surfaceContainerHighest = SurfaceElevatedLight,
    surfaceVariant = SurfaceElevatedLight,
    onSurfaceVariant = TextSecondaryLight,
    outline = OutlineLight,
    outlineVariant = HairlineLight,
    error = ErrorRedLight,
    onError = Color.White,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight
)

@Composable
fun StatusHDTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val studioTokens = if (darkTheme) DarkStudioTokens else LightStudioTokens

    CompositionLocalProvider(LocalStudioTokens provides studioTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
