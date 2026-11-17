package com.harvey.shiji.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
data class ShijiColors(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val line: Color,
    val brand: Color,
    val brand2: Color,
    val brandSoft: Color,
    val gold: Color,
    val goldSoft: Color,
    val income: Color,
    val danger: Color,
    val scrim: Color
)

private val Light = ShijiColors(
    isDark = false,
    bg = Color(0xFFF4F2EC),
    surface = Color(0xFFFFFFFF),
    surfaceAlt = Color(0xFFFAF8F3),
    ink = Color(0xFF16201C),
    ink2 = Color(0xFF5A655F),
    ink3 = Color(0xFF98A29C),
    line = Color(0xFFE7E3D8),
    brand = Color(0xFF0F5C4C),
    brand2 = Color(0xFF1B7E67),
    brandSoft = Color(0xFFE2EFE9),
    gold = Color(0xFFB08A44),
    goldSoft = Color(0xFFF7EFDE),
    income = Color(0xFFB23A2A),
    danger = Color(0xFFC0392B),
    scrim = Color(0x66000000)
)

private val Dark = ShijiColors(
    isDark = true,
    bg = Color(0xFF0C110F),
    surface = Color(0xFF151B18),
    surfaceAlt = Color(0xFF1A211D),
    ink = Color(0xFFE9EFEA),
    ink2 = Color(0xFFA6B1AB),
    ink3 = Color(0xFF6E7A74),
    line = Color(0xFF26302A),
    brand = Color(0xFF45B79B),
    brand2 = Color(0xFF2E8C74),
    brandSoft = Color(0xFF143029),
    gold = Color(0xFFD2AE68),
    goldSoft = Color(0xFF2A2418),
    income = Color(0xFFE0776A),
    danger = Color(0xFFE0776A),
    scrim = Color(0x99000000)
)

val LocalShijiColors = staticCompositionLocalOf { Light }

object Shiji {
    val colors: ShijiColors
        @Composable get() = LocalShijiColors.current
}

private val Typo = Typography(
    displayLarge = TextStyle(fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.2).sp),
    displayMedium = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 15.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 23.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 13.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontSize = 11.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp)
)

private val Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun ShijiTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (dark) Dark else Light
    val scheme = if (dark) darkColorScheme(
        primary = c.brand, onPrimary = Color(0xFF06211B),
        secondary = c.gold, onSecondary = Color(0xFF211A08),
        background = c.bg, onBackground = c.ink,
        surface = c.surface, onSurface = c.ink,
        surfaceVariant = c.surfaceAlt, onSurfaceVariant = c.ink2,
        outline = c.line, error = c.danger
    ) else lightColorScheme(
        primary = c.brand, onPrimary = Color.White,
        secondary = c.gold, onSecondary = Color.White,
        background = c.bg, onBackground = c.ink,
        surface = c.surface, onSurface = c.ink,
        surfaceVariant = c.surfaceAlt, onSurfaceVariant = c.ink2,
        outline = c.line, error = c.danger
    )
    CompositionLocalProvider(LocalShijiColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = Typo, shapes = Shapes, content = content)
    }
}
