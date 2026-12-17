package com.aispace.ar.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.aispace.ar.R

object AISpaceColors {
    // V4 Dark Graphite + Electric Cyan + Luminous Violet Spatial System
    val GraphiteBg = Color(0xFF090B11)
    val SpaceBg = GraphiteBg
    val GraphiteElevated = Color(0xFF111520)
    val SpaceRadialCenter = Color(0xFF1A2238)
    val SpaceRadialEdge = Color(0xFF090B11)
    val WelcomeOverlayCenter = Color(0xFF151C31)
    val WelcomeOverlayEdge = Color(0xFF07090E)
    val WelcomeCardTop = Color(0xF5141A29)
    val WelcomeCardBottom = Color(0xF50B0E17)

    // High-readability opaque-enough spatial window surfaces
    val PanelTop = Color(0xF2121826)
    val PanelBottom = Color(0xED0B0F1A)
    val PanelHeaderBg = Color(0x14FFFFFF)
    val PanelHeaderDivider = Color(0x22FFFFFF)
    val PanelBorder = Color(0x6600E5FF)
    val PanelBorderHover = Color(0xFF00E5FF)
    val PanelBorderDrag = Color(0xFF8B5CF6)
    val PanelPinnedBorder = Color(0xFF8B5CF6)
    val AppIconBg = Color(0x2B00E5FF)

    val DockBg = Color(0xE80D111C)
    val DockBtnBg = Color(0x14FFFFFF)
    val DockBtnBorder = Color(0x28FFFFFF)
    val DockBtnActiveBg = Color(0x3800E5FF)
    val PickerBg = Color(0xF70D111D)
    val PillBg = Color(0xDB0E1320)
    val PillBorder = Color(0x4D00E5FF)
    val HintBg = Color(0xE00D121E)
    val HintBorder = Color(0x528B5CF6)

    // Primary Electric Cyan & Violet Accents
    val ElectricCyan = Color(0xFF00E5FF)
    val CyanMuted = Color(0xFF67E8F9)
    val LuminousViolet = Color(0xFF8B5CF6)
    val VioletSoft = Color(0xFFA78BFA)
    val PrimaryBlue = Color(0xFF2563EB)
    val PrimaryBlueBorder = Color(0xFF60A5FA)
    val AccentBlue = ElectricCyan
    val BrandSpanBlue = ElectricCyan
    val ActionSecondaryBg = Color(0x298B5CF6)
    val ActionSecondaryBorder = Color(0x668B5CF6)

    val FieldBg = Color(0xFF090D16)
    val FieldBorder = Color(0x554B5E82)

    val TextPrimary = Color(0xFFF5F8FF)
    val TextBody = Color(0xFFE2E8F5)
    val TextMuted = Color(0xFFA4B3CC)
    val TextSmall = Color(0xFF8C9BB8)
    val NoticeAmber = Color(0xFFF6C66C)
    val DangerRed = Color(0xFFF87171)

    val StatusIdleAmber = Color(0xFFF6C66C)
    val StatusActiveMint = Color(0xFF34D399)

    val HudCyan = Color(0xFF00E5FF)
    val HudCyanStroke = Color(0xE600E5FF)
    val HudBracketCyan = Color(0x8800E5FF)
    val HudPinchAmber = Color(0xFFFFB86B)
    val HudHoldMint = Color(0xFF34D399)
    val HudViolet = Color(0xFF8B5CF6)
    val HudLabel = Color(0xFFE8FBFF)
    val HudScaleLabel = Color(0xFFFFE3C2)

    val CalcOpBg = Color(0x3D8B5CF6)
    val CalcKeyBg = Color(0x1CFFFFFF)
    val CalcKeyBorder = Color(0x28FFFFFF)
}

val SpaceGroteskFontFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val InterFontFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold),
    Font(R.font.inter, FontWeight.ExtraBold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.SemiBold),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

private val AISpaceDarkColorScheme = darkColorScheme(
    primary = AISpaceColors.ElectricCyan,
    onPrimary = AISpaceColors.GraphiteBg,
    secondary = AISpaceColors.LuminousViolet,
    onSecondary = Color.White,
    tertiary = AISpaceColors.StatusActiveMint,
    background = AISpaceColors.GraphiteBg,
    onBackground = AISpaceColors.TextPrimary,
    surface = AISpaceColors.PanelTop,
    onSurface = AISpaceColors.TextPrimary,
    surfaceVariant = AISpaceColors.GraphiteElevated,
    onSurfaceVariant = AISpaceColors.TextMuted,
    outline = AISpaceColors.PanelBorder
)

val AISpaceTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = 2.8.sp,
        color = AISpaceColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        letterSpacing = 0.4.sp,
        color = AISpaceColors.TextPrimary
    ),
    titleSmall = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        letterSpacing = 0.3.sp,
        color = AISpaceColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = AISpaceColors.TextBody
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        color = AISpaceColors.TextMuted
    ),
    labelLarge = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        color = AISpaceColors.TextPrimary
    ),
    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        color = AISpaceColors.TextPrimary
    )
)

@Composable
fun AISpaceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AISpaceDarkColorScheme,
        typography = AISpaceTypography,
        content = content
    )
}
