package com.mynotch.companion.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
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
    val SurfaceRecessed = Color(0xFF0C0C0F)
    val CardSurface = Color(0xFF121216)
    val CardSurfaceHi = Color(0xFF15151A)
    val CardPressed = Color(0xFF1E1E25)
    val CardElevated = Color(0xFF141418)
    val HairlineRim = Color.White.copy(alpha = 0.06f)
    val HairlineStrong = Color.White.copy(alpha = 0.11f)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFF8E8E98)
    val TextMuted = Color(0xFF5E5E68)
    val AccentCyan = Color(0xFF38BDF8)
    val AccentEmerald = Color(0xFF34D399)
    val AccentAmber = Color(0xFFFBBF24)
    val AccentRose = Color(0xFFF43F5E)
    val AccentViolet = Color(0xFFA78BFA)

    val SpecularRimBrush = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.02f))
    )
    val SpecularRimStrongBrush = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.03f))
    )

    fun accentSpecularRim(
        accent: Color,
        topAlpha: Float = 0.34f,
        bottomAlpha: Float = 0.08f,
    ): Brush = Brush.verticalGradient(
        listOf(accent.copy(alpha = topAlpha), accent.copy(alpha = bottomAlpha))
    )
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
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.65).sp,
        lineHeight = 32.sp,
    ),
    titleMedium = TextStyle(
        color = NensColors.TextPrimary,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.25).sp,
    ),
    titleSmall = TextStyle(
        color = NensColors.TextPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
    ),
    bodyMedium = TextStyle(
        color = NensColors.TextPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        color = NensColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 16.sp,
    ),
    labelMedium = TextStyle(
        color = NensColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp,
    ),
    labelSmall = TextStyle(
        color = NensColors.TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.15.sp,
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
