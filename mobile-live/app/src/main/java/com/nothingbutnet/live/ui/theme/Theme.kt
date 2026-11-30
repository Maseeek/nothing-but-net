package com.nothingbutnet.live.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nothingbutnet.live.R

// The brand's charcoal and ember, with a warmer white. Makes are solid ember and misses are an open
// ring, so the two never depend on telling colours apart.
val Canvas = Color(0xFF121212)
val Raised = Color(0xFF1D1B1A)
val RaisedHigh = Color(0xFF2A2725)
val Line = Color(0x1FFFF6EE)
val Ember = Color(0xFFD64B17)
val EmberBright = Color(0xFFFF6A2B)
val Bone = Color(0xFFF6F1EB)
val Ash = Color(0xFFA8A099)
val Scrim = Color(0xB8121212)

val Condensed = FontFamily(
    Font(R.font.barlowcondensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlowcondensed_bold, FontWeight.Bold),
)
val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)

/** Scoreboard numerals. Tabular, so digits do not shift as the score changes. */
fun scoreboard(size: Int) = TextStyle(
    fontFamily = Condensed,
    fontWeight = FontWeight.Bold,
    fontSize = size.sp,
    lineHeight = (size * 0.86f).sp,
    letterSpacing = (-0.01f * size).sp,
    fontFeatureSettings = "tnum",
)

private val type = Typography(
    headlineLarge = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 38.sp),
    headlineMedium = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp),
)

private val colors = darkColorScheme(
    primary = Ember,
    onPrimary = Color.White,
    secondary = EmberBright,
    background = Canvas,
    onBackground = Bone,
    surface = Canvas,
    onSurface = Bone,
    surfaceVariant = Raised,
    onSurfaceVariant = Ash,
    outline = Line,
    error = EmberBright,
)

val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

@Composable
fun NbnTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type, content = content)
}
