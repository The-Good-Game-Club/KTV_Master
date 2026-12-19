package com.ktv.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// KTV Stage Dark Palette (Default)
val StageBgDark = Color(0xFF0B0D14)
val StageSurfaceDark = Color(0xFF121622)
val StageSurfaceLowDark = Color(0xFF161B2A)
val StageSurfaceContainerDark = Color(0xFF1C2234)
val StageSurfaceHighDark = Color(0xFF252D43)
val StageOutlineDark = Color(0xFF38425E)
val StageOutlineVariantDark = Color(0xFF242B3F)

val StageGold = Color(0xFFF5BD41)
val StageGoldBright = Color(0xFFFFD166)
val StageOnGold = Color(0xFF1C1302)
val StageGoldContainer = Color(0xFF3D2D0B)
val StageOnGoldContainer = Color(0xFFFDE39E)

val StageMagenta = Color(0xFFE056FD)
val StageOnMagenta = Color(0xFF2A0533)
val StageMagentaContainer = Color(0xFF3A1347)
val StageOnMagentaContainer = Color(0xFFF5C2FF)

val StageCyan = Color(0xFF4CC9F0)
val StageOnCyan = Color(0xFF041E29)
val StageCyanContainer = Color(0xFF0F2F3E)
val StageOnCyanContainer = Color(0xFFB8EBFC)

val StageTextDark = Color(0xFFF3F5FA)
val StageTextMutedDark = Color(0xFFA2ACC2)

val StageErrorDark = Color(0xFFF87171)
val StageOnErrorDark = Color(0xFF2C0707)
val StageErrorContainerDark = Color(0xFF3D161A)
val StageOnErrorContainerDark = Color(0xFFFECACA)

// KTV Light Palette (Optional)
val StageBgLight = Color(0xFFF6F7FB)
val StageSurfaceLight = Color(0xFFFFFFFF)
val StageSurfaceLowLight = Color(0xFFEEF1F8)
val StageSurfaceContainerLight = Color(0xFFFFFFFF)
val StageSurfaceHighLight = Color(0xFFE4E8F2)
val StageOutlineLight = Color(0xFFC2CADB)
val StageOutlineVariantLight = Color(0xFFE1E5F0)

val StageGoldLight = Color(0xFF9E5B00)
val StageOnGoldLight = Color(0xFFFFFFFF)
val StageGoldContainerLight = Color(0xFFFFEAC2)
val StageOnGoldContainerLight = Color(0xFF331B00)

val StageMagentaLight = Color(0xFF9C27B0)
val StageOnMagentaLight = Color(0xFFFFFFFF)
val StageMagentaContainerLight = Color(0xFFF6D9FC)
val StageOnMagentaContainerLight = Color(0xFF360040)

val StageCyanLight = Color(0xFF006A91)
val StageOnCyanLight = Color(0xFFFFFFFF)
val StageCyanContainerLight = Color(0xFFD2EFFC)
val StageOnCyanContainerLight = Color(0xFF002636)

val StageTextLight = Color(0xFF141824)
val StageTextMutedLight = Color(0xFF525D75)

val StageErrorLight = Color(0xFFC62828)
val StageOnErrorLight = Color(0xFFFFFFFF)
val StageErrorContainerLight = Color(0xFFFDECEC)
val StageOnErrorContainerLight = Color(0xFF7F1D1D)

val KtvDarkColorScheme = darkColorScheme(
    primary = StageGold,
    onPrimary = StageOnGold,
    primaryContainer = StageGoldContainer,
    onPrimaryContainer = StageOnGoldContainer,
    secondary = StageCyan,
    onSecondary = StageOnCyan,
    secondaryContainer = StageCyanContainer,
    onSecondaryContainer = StageOnCyanContainer,
    tertiary = StageMagenta,
    onTertiary = StageOnMagenta,
    tertiaryContainer = StageMagentaContainer,
    onTertiaryContainer = StageOnMagentaContainer,
    background = StageBgDark,
    onBackground = StageTextDark,
    surface = StageSurfaceDark,
    onSurface = StageTextDark,
    surfaceVariant = StageSurfaceHighDark,
    onSurfaceVariant = StageTextMutedDark,
    surfaceContainerLowest = StageBgDark,
    surfaceContainerLow = StageSurfaceLowDark,
    surfaceContainer = StageSurfaceContainerDark,
    surfaceContainerHigh = StageSurfaceHighDark,
    surfaceContainerHighest = Color(0xFF2E3752),
    outline = StageOutlineDark,
    outlineVariant = StageOutlineVariantDark,
    error = StageErrorDark,
    onError = StageOnErrorDark,
    errorContainer = StageErrorContainerDark,
    onErrorContainer = StageOnErrorContainerDark,
)

val KtvLightColorScheme = lightColorScheme(
    primary = StageGoldLight,
    onPrimary = StageOnGoldLight,
    primaryContainer = StageGoldContainerLight,
    onPrimaryContainer = StageOnGoldContainerLight,
    secondary = StageCyanLight,
    onSecondary = StageOnCyanLight,
    secondaryContainer = StageCyanContainerLight,
    onSecondaryContainer = StageOnCyanContainerLight,
    tertiary = StageMagentaLight,
    onTertiary = StageOnMagentaLight,
    tertiaryContainer = StageMagentaContainerLight,
    onTertiaryContainer = StageOnMagentaContainerLight,
    background = StageBgLight,
    onBackground = StageTextLight,
    surface = StageSurfaceLight,
    onSurface = StageTextLight,
    surfaceVariant = StageSurfaceHighLight,
    onSurfaceVariant = StageTextMutedLight,
    surfaceContainerLowest = StageSurfaceLight,
    surfaceContainerLow = StageSurfaceLowLight,
    surfaceContainer = StageSurfaceContainerLight,
    surfaceContainerHigh = StageSurfaceHighLight,
    surfaceContainerHighest = Color(0xFFDADFEB),
    outline = StageOutlineLight,
    outlineVariant = StageOutlineVariantLight,
    error = StageErrorLight,
    onError = StageOnErrorLight,
    errorContainer = StageErrorContainerLight,
    onErrorContainer = StageOnErrorContainerLight,
)

@Immutable
data class KtvExtraColors(
    val isDark: Boolean,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val spotlightGold: Color,
    val spotlightMagenta: Color,
    val spotlightCyan: Color,
    val sweepSung: Color,
    val sweepUnsung: Color,
)

val DarkExtraColors = KtvExtraColors(
    isDark = true,
    success = Color(0xFF34D399),
    successContainer = Color(0xFF0E2F24),
    warning = Color(0xFFFB923C),
    warningContainer = Color(0xFF382010),
    spotlightGold = Color(0x38F5BD41),
    spotlightMagenta = Color(0x2EE056FD),
    spotlightCyan = Color(0x264CC9F0),
    sweepSung = Color(0xFFFFFFFF),
    sweepUnsung = StageGold,
)

val LightExtraColors = KtvExtraColors(
    isDark = false,
    success = Color(0xFF137A54),
    successContainer = Color(0xFFE5F6EE),
    warning = Color(0xFFB45309),
    warningContainer = Color(0xFFFEF3E2),
    spotlightGold = Color(0x24F5BD41),
    spotlightMagenta = Color(0x1CD946EF),
    spotlightCyan = Color(0x1A0288D1),
    sweepSung = Color(0xFF141824),
    sweepUnsung = Color(0xFFD48806),
)

val LocalKtvColors = staticCompositionLocalOf { DarkExtraColors }
