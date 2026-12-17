package com.vidora.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Violet = Color(0xFF6C3CE1)
val VioletDark = Color(0xFF4B22B5)
val Coral = Color(0xFFFF5A5F)
val Mint = Color(0xFF16B47E)

val BrandGradient = Brush.linearGradient(listOf(Color(0xFF7B4BF0), Coral))

private val Light = lightColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE5FF),
    onPrimaryContainer = VioletDark,
    secondary = Coral,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE3E4),
    tertiary = Mint,
    background = Color(0xFFF7F6FB),
    surface = Color.White,
    surfaceVariant = Color(0xFFF0EEF6),
    onSurfaceVariant = Color(0xFF5E5A6E),
    outline = Color(0xFFD9D5E6),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB79CFF),
    onPrimary = Color(0xFF2A0F6B),
    primaryContainer = Color(0xFF3B2390),
    onPrimaryContainer = Color(0xFFEDE5FF),
    secondary = Color(0xFFFF8A8E),
    tertiary = Color(0xFF5FD6A8),
    background = Color(0xFF121017),
    surface = Color(0xFF1B1822),
    surfaceVariant = Color(0xFF262230),
    onSurfaceVariant = Color(0xFFC9C3D8),
    outline = Color(0xFF3A3546),
)

private val AppTypography = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp),
)

@Composable
fun VidoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = AppTypography,
        content = content,
    )
}
