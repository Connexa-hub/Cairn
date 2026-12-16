package com.cairn.app.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Cairn 1.1 design language: confident black/white blocks, one vivid green,
 * huge tight typography and pill geometry everywhere. Inspired by the
 * *feel* of modern money apps (bold, friendly, thumb-first) without copying
 * any brand's assets or identity.
 */
val CairnGreen = Color(0xFF00D632)
val CairnGreenDeep = Color(0xFF00A826)
val CairnGreenSoft = Color(0xFFB8F5C8)
val CairnBlack = Color(0xFF000000)
val CairnInk = Color(0xFF0A0A0A)
val CairnCardDark = Color(0xFF161616)
val CairnCardDark2 = Color(0xFF1F1F1F)
val CairnHairlineDark = Color(0xFF2B2B2B)
val CairnPaper = Color(0xFFF4F4F2)
val CairnMutedDark = Color(0xFFA3A3A3)
val CairnMutedLight = Color(0xFF6B6B6B)
val CairnDanger = Color(0xFFFF3B30)
val CairnAmber = Color(0xFFFFB800)
val CairnBlue = Color(0xFF2E7CF6)
val CairnPurple = Color(0xFF8B5CF6)
val CairnPink = Color(0xFFFF5C8A)

internal val DarkColors = darkColorScheme(
    primary = CairnGreen, onPrimary = Color.Black,
    primaryContainer = Color(0xFF063D14), onPrimaryContainer = CairnGreenSoft,
    secondary = Color.White, onSecondary = Color.Black,
    secondaryContainer = CairnCardDark2, onSecondaryContainer = Color.White,
    tertiary = CairnBlue, onTertiary = Color.White,
    background = CairnBlack, onBackground = Color.White,
    surface = CairnInk, onSurface = Color.White,
    surfaceVariant = CairnCardDark, onSurfaceVariant = CairnMutedDark,
    surfaceContainer = CairnCardDark, surfaceContainerHigh = CairnCardDark2,
    surfaceContainerHighest = Color(0xFF2A2A2A),
    outline = CairnHairlineDark, outlineVariant = CairnHairlineDark,
    error = CairnDanger, onError = Color.White,
    errorContainer = Color(0xFF4A0E0B), onErrorContainer = Color(0xFFFFC9C4)
)

internal val LightColors = lightColorScheme(
    primary = CairnGreen, onPrimary = Color.Black,
    primaryContainer = CairnGreenSoft, onPrimaryContainer = Color(0xFF063D14),
    secondary = Color.Black, onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8E8E6), onSecondaryContainer = Color.Black,
    tertiary = CairnBlue, onTertiary = Color.White,
    background = CairnPaper, onBackground = Color.Black,
    surface = Color.White, onSurface = Color.Black,
    surfaceVariant = Color(0xFFECECEA), onSurfaceVariant = CairnMutedLight,
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF0F0EE),
    surfaceContainerHighest = Color(0xFFE4E4E1),
    outline = Color(0xFFD8D8D4), outlineVariant = Color(0xFFE2E2DF),
    error = CairnDanger, onError = Color.White,
    errorContainer = Color(0xFFFFE3E0), onErrorContainer = Color(0xFF7A1008)
)

object CairnColors {
    val green = CairnGreen
    val greenDeep = CairnGreenDeep
    val danger = CairnDanger
    val success = CairnGreen
    val amber = CairnAmber
    val blue = CairnBlue
    val purple = CairnPurple
    val pink = CairnPink
    val accent = CairnGreen
    val accentDim = CairnGreenDeep
    val accentSoft = CairnGreenSoft
    val hairline = CairnHairlineDark
    val stoneMuted = CairnMutedDark
    val tileContacts = CairnGreen
    val tileTimeline = CairnBlue
    val tileStats = CairnAmber
    val tileFavorites = CairnPink
    val tileBackup = CairnPurple
    val avatarPalette = listOf(
        Color(0xFF00D632), Color(0xFF2E7CF6), Color(0xFFFF5C8A),
        Color(0xFFFFB800), Color(0xFF8B5CF6), Color(0xFF00B8A9),
        Color(0xFFFF6B35), Color(0xFF3D5AFE), Color(0xFFD81B60),
        Color(0xFF00897B), Color(0xFF7CB342), Color(0xFF5E35B1)
    )
}

private val CairnFont = FontFamily.Default

val CairnTypography = Typography(
    displayLarge = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.ExtraBold, fontSize = 52.sp, lineHeight = 54.sp, letterSpacing = (-1.5).sp),
    displayMedium = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.ExtraBold, fontSize = 40.sp, lineHeight = 42.sp, letterSpacing = (-1).sp),
    headlineLarge = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.Bold, fontSize = 15.sp),
    labelMedium = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
    labelSmall = TextStyle(fontFamily = CairnFont, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, letterSpacing = 1.2.sp)
)

val CairnShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(32.dp),
    extraLarge = RoundedCornerShape(40.dp)
)

/** Default-avatar style (cairn | initials | custom), provided by CairnTheme. */
val LocalAvatarStyle = compositionLocalOf { "cairn" }

/** Custom default-avatar picture path, provided by CairnTheme. */
val LocalCustomAvatarPath = compositionLocalOf<String?> { null }

@Composable
fun CairnTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    accentColor: Color = CairnGreen,
    avatarStyle: String = "cairn",
    customAvatarPath: String? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val base = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    val onAccent = if (accentColor.luminance() > 0.45f) Color.Black else Color.White
    val colorScheme = base.copy(
        primary = accentColor, onPrimary = onAccent,
        primaryContainer = accentColor.copy(alpha = if (darkTheme) 0.22f else 0.28f),
        onPrimaryContainer = if (darkTheme) Color.White else Color.Black,
        tertiary = accentColor, onTertiary = onAccent
    )
    // LocalContentColor must be provided explicitly: a bare MaterialTheme
    // leaves it at its black default, so any Text/Icon without an explicit
    // colour rendered black-on-black in dark mode (invisible contact names
    // in v1.3.0). Providing onBackground makes the default content colour
    // always contrast with the app background; Surfaces still override it
    // with their own content colour for their children.
    MaterialTheme(colorScheme = colorScheme, typography = CairnTypography, shapes = CairnShapes) {
        CompositionLocalProvider(
            LocalContentColor provides colorScheme.onBackground,
            LocalAvatarStyle provides avatarStyle,
            LocalCustomAvatarPath provides customAvatarPath,
            content = content
        )
    }
}
