package com.personal.albumvault.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Apple Liquid Glass x Vercel design tokens:
 * pure OLED obsidian canvas, crisp monochrome primary actions, translucent
 * specular glass surfaces, hairline borders, and restrained semantic dots.
 */
object VaultColors {
    // Vercel OLED canvas
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF09090B)
    val SurfaceContainerLow = Color(0xFF0E0E11)
    val SurfaceContainer = Color(0xFF141418)
    val SurfaceContainerHigh = Color(0xFF1B1B20)
    val SurfaceContainerHighest = Color(0xFF24242B)

    // Translucent Liquid Glass fills & specular edge stops
    val GlassFill = Color(0x12FFFFFF)          // ~7% white
    val GlassFillElevated = Color(0x1CFFFFFF)  // ~11% white
    val GlassFillActive = Color(0x26FFFFFF)    // ~15% white
    val GlassFillPressed = Color(0x30FFFFFF)   // ~19% white
    val GlassFillDark = Color(0xB809090B)      // ~72% obsidian frost for floating docks

    val GlassBorderBright = Color(0x38FFFFFF)  // ~22% white top-left highlight
    val GlassBorderMid = Color(0x1FFFFFFF)     // ~12% white hairline
    val GlassBorderDim = Color(0x0DFFFFFF)     // ~5% white bottom-right edge
    val GlassSheenTop = Color(0x1FFFFFFF)      // subtle internal specular sheen

    // Ambient backdrop radial glow hues (ultra-restrained)
    val AmbientGlowCool = Color(0x1A60A5FA)    // soft ice blue @ 10%
    val AmbientGlowIndigo = Color(0x14818CF8)  // soft violet-indigo @ 8%
    val AmbientGlowSilver = Color(0x12E4E4E7)  // crisp Vercel silver @ 7%

    val Outline = Color(0xFF34343B)
    val OutlineVariant = Color(0xFF1F1F24)

    // Crisp Vercel monochrome primary
    val Primary = Color(0xFFFAFAFA)
    val OnPrimary = Color(0xFF09090B)
    val PrimaryContainer = Color(0x22FFFFFF)
    val OnPrimaryContainer = Color(0xFFFAFAFA)

    // Refined secondary (cool crystal tint)
    val Secondary = Color(0xFFA1A1AA)
    val OnSecondary = Color(0xFF09090B)
    val SecondaryContainer = Color(0x18FFFFFF)
    val OnSecondaryContainer = Color(0xFFE4E4E7)

    // Typography inks
    val TextPrimary = Color(0xFFFAFAFA)
    val TextSecondary = Color(0xFFA1A1AA)
    val TextTertiary = Color(0xFF71717A)

    // Restrained Apple/Vercel semantic signals
    val Error = Color(0xFFFF453A)
    val OnError = Color(0xFF2B0604)
    val ErrorContainer = Color(0x26FF453A)
    val OnErrorContainer = Color(0xFFFFB4AE)

    val Verified = Color(0xFF30D158)
    val VerifiedContainer = Color(0x1F30D158)
    val Warning = Color(0xFFF5A623)
    val WarningContainer = Color(0x21F5A623)
    val Favorite = Color(0xFFFFD60A)
    val InfoTint = Color(0xFF64D2FF)
}

object VaultSpacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 16.dp
    val Lg = 24.dp
    val Xl = 32.dp
}

object VaultTextStyles {
    val TabularMeta = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
        letterSpacing = 0.2.sp,
    )

    val MonoAudit = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
        letterSpacing = 0.4.sp,
    )

    val GlassBadge = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
        letterSpacing = 0.9.sp,
    )
}

private val VaultColorScheme = darkColorScheme(
    primary = VaultColors.Primary,
    onPrimary = VaultColors.OnPrimary,
    primaryContainer = VaultColors.PrimaryContainer,
    onPrimaryContainer = VaultColors.OnPrimaryContainer,
    secondary = VaultColors.Secondary,
    onSecondary = VaultColors.OnSecondary,
    secondaryContainer = VaultColors.SecondaryContainer,
    onSecondaryContainer = VaultColors.OnSecondaryContainer,
    background = VaultColors.Background,
    onBackground = VaultColors.TextPrimary,
    surface = VaultColors.Surface,
    onSurface = VaultColors.TextPrimary,
    surfaceVariant = VaultColors.SurfaceContainerHigh,
    onSurfaceVariant = VaultColors.TextSecondary,
    surfaceContainerLowest = VaultColors.Background,
    surfaceContainerLow = VaultColors.SurfaceContainerLow,
    surfaceContainer = VaultColors.SurfaceContainer,
    surfaceContainerHigh = VaultColors.SurfaceContainerHigh,
    surfaceContainerHighest = VaultColors.SurfaceContainerHighest,
    outline = VaultColors.Outline,
    outlineVariant = VaultColors.OutlineVariant,
    error = VaultColors.Error,
    onError = VaultColors.OnError,
    errorContainer = VaultColors.ErrorContainer,
    onErrorContainer = VaultColors.OnErrorContainer,
)

private val VaultTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 32.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.9).sp,
    ),
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 31.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.6).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 21.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.15).sp,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.1).sp,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.05).sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = "tnum",
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
        letterSpacing = 0.1.sp,
    ),
    labelSmall = TextStyle(
        fontSize = 10.5.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
        letterSpacing = 0.4.sp,
    ),
)

private val VaultShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun VaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VaultColorScheme,
        typography = VaultTypography,
        shapes = VaultShapes,
        content = content,
    )
}
