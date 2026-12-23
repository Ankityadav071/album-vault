package com.personal.albumvault.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object VaultColors {
    val Background = Color(0xFF0F1115)
    val Surface = Color(0xFF151821)
    val SurfaceContainerLow = Color(0xFF191D27)
    val SurfaceContainer = Color(0xFF1D222E)
    val SurfaceContainerHigh = Color(0xFF242A38)
    val SurfaceContainerHighest = Color(0xFF2C3344)
    val Outline = Color(0xFF394256)
    val OutlineVariant = Color(0xFF282F3E)

    val Primary = Color(0xFF7CB2FF)
    val OnPrimary = Color(0xFF06254D)
    val PrimaryContainer = Color(0xFF1A365D)
    val OnPrimaryContainer = Color(0xFFD6E6FF)

    val Secondary = Color(0xFF7AD3BE)
    val OnSecondary = Color(0xFF062F28)
    val SecondaryContainer = Color(0xFF153B34)
    val OnSecondaryContainer = Color(0xFFC9F2E7)

    val TextPrimary = Color(0xFFE6ECF5)
    val TextSecondary = Color(0xFFA0AEC0)

    val Error = Color(0xFFF28B82)
    val OnError = Color(0xFF4F1410)
    val ErrorContainer = Color(0xFF441F1E)
    val OnErrorContainer = Color(0xFFFFD6D2)

    val Verified = Color(0xFF6ED3A5)
    val VerifiedContainer = Color(0xFF143326)
    val Warning = Color(0xFFF2C97D)
    val WarningContainer = Color(0xFF3A2D14)
}

object VaultSpacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 16.dp
    val Lg = 24.dp
    val Xl = 32.dp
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
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.25).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
)

private val VaultShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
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
