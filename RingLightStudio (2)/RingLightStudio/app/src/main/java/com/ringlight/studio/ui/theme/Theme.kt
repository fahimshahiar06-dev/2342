package com.ringlight.studio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Neon {
    val Cyan = Color(0xFF00E5FF)
    val Magenta = Color(0xFFFF2E88)
    val Violet = Color(0xFFB388FF)
    val Lime = Color(0xFF76FF7A)
    val Amber = Color(0xFFFFC14D)
    val Red = Color(0xFFFF4D6D)
    val Black = Color(0xFF000000)
    val Surface = Color(0xFF0B0B10)
    val Surface2 = Color(0xFF13131B)
    val Surface3 = Color(0xFF1C1C27)
    val Outline = Color(0xFF2A2A38)
    val TextDim = Color(0xFF9A9AB0)
}

private val scheme = darkColorScheme(
    primary = Neon.Cyan,
    onPrimary = Color(0xFF001F24),
    primaryContainer = Color(0xFF003740),
    onPrimaryContainer = Color(0xFFB8F6FF),
    secondary = Neon.Magenta,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF3D0A22),
    onSecondaryContainer = Color(0xFFFFD9E4),
    tertiary = Neon.Violet,
    background = Neon.Black,
    onBackground = Color(0xFFECECF4),
    surface = Neon.Surface,
    onSurface = Color(0xFFECECF4),
    surfaceVariant = Neon.Surface2,
    onSurfaceVariant = Neon.TextDim,
    surfaceContainer = Neon.Surface2,
    surfaceContainerHigh = Neon.Surface3,
    surfaceContainerHighest = Color(0xFF242432),
    surfaceContainerLow = Neon.Surface,
    surfaceContainerLowest = Neon.Black,
    outline = Neon.Outline,
    outlineVariant = Color(0xFF1F1F2B),
    error = Neon.Red,
)

val Mono = FontFamily.Monospace

private val typography = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = t.labelSmall.copy(letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold),
    )
}

val CodeStyle = TextStyle(fontFamily = Mono, fontSize = 13.5.sp, lineHeight = 20.sp, color = Color(0xFFE6E6F0))

@Composable
fun RingLightTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
