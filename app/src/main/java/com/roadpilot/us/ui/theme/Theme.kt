package com.roadpilot.us.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val CockpitBg = Color(0xFF0A0F1A)
val CockpitSurface = Color(0xFF111827)
val CockpitCard = Color(0xFF182235)
val CockpitBorder = Color(0xFF283548)
val CyanAccent = Color(0xFF38BDF8)
val EmeraldSafe = Color(0xFF34D399)
val AmberWarn = Color(0xFFFBBF24)
val CrimsonAlert = Color(0xFFF87171)
val SlateMuted = Color(0xFF94A3B8)

private val RoadPilotColorScheme = darkColorScheme(
    primary = CyanAccent,
    onPrimary = Color(0xFF041421),
    secondary = EmeraldSafe,
    onSecondary = Color(0xFF052E16),
    tertiary = AmberWarn,
    background = CockpitBg,
    onBackground = Color(0xFFF1F5F9),
    surface = CockpitSurface,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = CockpitCard,
    onSurfaceVariant = SlateMuted,
    error = CrimsonAlert,
    outline = CockpitBorder,
)

private val RoadPilotTypography = Typography(
    displaySmall = TextStyle(fontSize = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun RoadPilotTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RoadPilotColorScheme,
        typography = RoadPilotTypography,
        content = content,
    )
}
