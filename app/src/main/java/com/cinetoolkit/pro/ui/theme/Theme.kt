package com.cinetoolkit.pro.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// 影视飓风 / 无限工具箱 硬核工业电子监视器配色
val CineBgBlack = Color(0xFF0B0B0D)
val CineCardDark = Color(0xFF141418)
val CineSurfaceElevated = Color(0xFF1B1B22)
val CineBorderGray = Color(0xFF26262C)
val CineSignalOrange = Color(0xFFFF5A1F)
val CineOrangeDim = Color(0x2EFF5A1F)
val CineColdWhite = Color(0xFFF2F4F8)
val CineTextSecondary = Color(0xFF9497A3)
val CineTextMuted = Color(0xFF5E606B)
val CineAlertRed = Color(0xFFFF2A3C)
val CineAlertRedDim = Color(0x2EFF2A3C)
val CineSafeGreen = Color(0xFF00E676)
val CineWarnYellow = Color(0xFFFFD600)

val CineMonoFont = FontFamily.Monospace

private val CineColorScheme = darkColorScheme(
    primary = CineSignalOrange,
    onPrimary = CineBgBlack,
    secondary = CineSignalOrange,
    onSecondary = CineBgBlack,
    background = CineBgBlack,
    onBackground = CineColdWhite,
    surface = CineCardDark,
    onSurface = CineColdWhite,
    surfaceVariant = CineSurfaceElevated,
    onSurfaceVariant = CineTextSecondary,
    outline = CineBorderGray,
    error = CineAlertRed,
    onError = CineColdWhite
)

private val CineTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = CineMonoFont,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        color = CineColdWhite
    ),
    headlineMedium = TextStyle(
        fontFamily = CineMonoFont,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        color = CineColdWhite
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        color = CineColdWhite
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        color = CineColdWhite
    ),
    labelMedium = TextStyle(
        fontFamily = CineMonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        color = CineTextSecondary
    )
)

@Composable
fun CineToolkitTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CineColorScheme,
        typography = CineTypography,
        content = content
    )
}
