package com.mynotch.companion.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.mynotch.companion.Prefs

object NensColors {
    val OledBlack = Color(0xFF000000)
    val CardSurface = Color(0xFF121214)
    val CardSurfaceHi = Color(0xFF1A1A1D)
    val CardElevated = Color(0xFF202026)
    val HairlineRim = Color.White.copy(alpha = 0.07f)
    val HairlineStrong = Color.White.copy(alpha = 0.14f)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
    val AccentCyan = Color(0xFF38BDF8)
    val AccentEmerald = Color(0xFF34D399)
    val AccentAmber = Color(0xFFFBBF24)
    val AccentRose = Color(0xFFF43F5E)
    val AccentViolet = Color(0xFFA78BFA)
}

val TabularStyle = TextStyle(
    fontFeatureSettings = "tnum",
    color = NensColors.TextPrimary,
)

private val NensDarkColorScheme = darkColorScheme(
    primary = NensColors.AccentCyan,
    onPrimary = NensColors.OledBlack,
    secondary = NensColors.AccentEmerald,
    onSecondary = NensColors.OledBlack,
    tertiary = NensColors.AccentAmber,
    onTertiary = NensColors.OledBlack,
    background = NensColors.OledBlack,
    onBackground = NensColors.TextPrimary,
    surface = NensColors.CardSurface,
    onSurface = NensColors.TextPrimary,
    surfaceVariant = NensColors.CardSurfaceHi,
    onSurfaceVariant = NensColors.TextSecondary,
    error = NensColors.AccentRose,
    onError = Color.White,
    outline = NensColors.HairlineRim,
)

private val NensTypography = Typography(
    headlineSmall = TextStyle(
        color = NensColors.TextPrimary,
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    ),
    titleMedium = TextStyle(
        color = NensColors.TextPrimary,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyMedium = TextStyle(
        color = NensColors.TextPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        color = NensColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelMedium = TextStyle(
        color = NensColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
    ),
)

@Composable
fun NensTheme(
    language: String? = null,
    content: @Composable () -> Unit,
) {
    val activeLang = language ?: Prefs.getAppLanguage(LocalContext.current)
    val layoutDir = if (activeLang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
        MaterialTheme(
            colorScheme = NensDarkColorScheme,
            typography = NensTypography,
            content = content,
        )
    }
}
