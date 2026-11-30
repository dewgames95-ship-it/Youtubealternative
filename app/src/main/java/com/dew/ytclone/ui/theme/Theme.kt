package com.dew.ytclone.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** YouTube dark palette (2024+ app) */
object YT {
    val Bg = Color(0xFF0F0F0F)
    val Surface = Color(0xFF212121)
    val Chip = Color(0xFF272727)
    val ChipSelected = Color(0xFFF1F1F1)
    val Divider = Color(0xFF3F3F3F)
    val Text = Color(0xFFF1F1F1)
    val TextSecondary = Color(0xFFAAAAAA)
    val Red = Color(0xFFFF0000)
    val Blue = Color(0xFF3EA6FF)
    val Overlay = Color(0xCC000000)
    val SubscribeBg = Color(0xFFF1F1F1)
    val SubscribeText = Color(0xFF0F0F0F)
}

private val scheme = darkColorScheme(
    primary = YT.Text,
    onPrimary = YT.Bg,
    secondary = YT.Blue,
    background = YT.Bg,
    onBackground = YT.Text,
    surface = YT.Bg,
    onSurface = YT.Text,
    surfaceVariant = YT.Chip,
    onSurfaceVariant = YT.TextSecondary,
    surfaceContainer = YT.Surface,
    surfaceContainerHigh = YT.Surface,
    surfaceContainerHighest = YT.Chip,
    outline = YT.Divider,
    error = YT.Red,
)

private val typography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = YT.Text),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = YT.Text, lineHeight = 22.sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = YT.Text),
    bodyLarge = TextStyle(fontSize = 15.sp, color = YT.Text),
    bodyMedium = TextStyle(fontSize = 14.sp, color = YT.Text),
    bodySmall = TextStyle(fontSize = 12.sp, color = YT.TextSecondary),
    labelMedium = TextStyle(fontSize = 12.sp, color = YT.TextSecondary),
)

@Composable
fun YTTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
