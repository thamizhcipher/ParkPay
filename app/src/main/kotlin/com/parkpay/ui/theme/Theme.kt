package com.parkpay.ui.theme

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

/**
 * Exact Obsidian Platinum tokens matching the Stitch design specification.
 * Color is strictly reserved for money status; depth comes from stepped obsidian
 * surfaces and 1dp hairline borders.
 */
object ObsidianColors {
    val Background = Color(0xFF0E0F11)
    val SurfaceLowest = Color(0xFF090A0C)
    val SurfaceLow = Color(0xFF181A1E)
    val SurfaceCard = Color(0xFF151619)
    val SurfaceHigh = Color(0xFF202227)
    val SurfaceHighest = Color(0xFF26282E)
    val SurfaceBright = Color(0xFF292B30)

    val OutlineVariant = Color(0xFF292B30)
    val Outline = Color(0xFFA1A1AA)

    val Platinum = Color(0xFFF4F4F5)
    val OnPlatinum = Color(0xFF0E0F11)
    val Muted = Color(0xFFA1A1AA)

    val Success = Color(0xFF52C9A0)
    val SuccessContainer = Color(0xFF003824)
    val OnSuccessContainer = Color(0xFF77FBBD)

    val Warning = Color(0xFFE2B566)
    val WarningContainer = Color(0xFF432C00)
    val OnWarningContainer = Color(0xFFFFDEAD)

    val Error = Color(0xFFE47474)
    val ErrorContainer = Color(0xFF68000F)
    val OnErrorContainer = Color(0xFFFFDAD8)

    val Scrim = Color(0x99000000)

    // Neutral monochrome/platinum card finish accents for user-created cards
    val CardAccentPalette = listOf(
        0xFF22262E, // Smoked Graphite
        0xFF1C1F25, // Obsidian Slate
        0xFF2B303A, // Titanium Steel
        0xFF19222B, // Deep Marine Slate
        0xFF26232B, // Smoked Plum Charcoal
        0xFF29251E  // Warm Bronze Charcoal
    )
}

private val ObsidianColorScheme = darkColorScheme(
    primary = ObsidianColors.Platinum,
    onPrimary = ObsidianColors.OnPlatinum,
    primaryContainer = ObsidianColors.SurfaceHigh,
    onPrimaryContainer = ObsidianColors.Platinum,
    secondary = ObsidianColors.Muted,
    onSecondary = ObsidianColors.OnPlatinum,
    secondaryContainer = ObsidianColors.SurfaceHigh,
    onSecondaryContainer = ObsidianColors.Platinum,
    tertiary = ObsidianColors.Success,
    onTertiary = Color(0xFF002113),
    tertiaryContainer = ObsidianColors.SuccessContainer,
    onTertiaryContainer = ObsidianColors.OnSuccessContainer,
    background = ObsidianColors.Background,
    onBackground = ObsidianColors.Platinum,
    surface = ObsidianColors.SurfaceCard,
    onSurface = ObsidianColors.Platinum,
    surfaceVariant = ObsidianColors.SurfaceHigh,
    onSurfaceVariant = ObsidianColors.Muted,
    outline = ObsidianColors.Outline,
    outlineVariant = ObsidianColors.OutlineVariant,
    error = ObsidianColors.Error,
    onError = Color(0xFF410006),
    errorContainer = ObsidianColors.ErrorContainer,
    onErrorContainer = ObsidianColors.OnErrorContainer
)

private val ObsidianTypography = Typography(
    displayLarge = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp
    ),
    headlineLarge = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.25).sp
    ),
    headlineMedium = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.1.sp
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp
    )
)

private val ObsidianShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun ParkPayTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ObsidianColorScheme,
        typography = ObsidianTypography,
        shapes = ObsidianShapes,
        content = content
    )
}
