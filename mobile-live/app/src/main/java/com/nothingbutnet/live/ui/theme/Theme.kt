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

// "Liquid Glass & Ember", the website's design language (src/client/css/index.css). Makes are solid
// ember and misses are an open ring, so the two never depend on telling colours apart.

/** The website's page as it renders: its 40% black over a deep indigo, never pure black. */
val Canvas = Color(0xFF07060F)

/** An opaque surface a step above the page, for the few things that cannot be see-through. */
val Night = Color(0xFF12111F)

/** The navy-charcoal tint of every glass surface, rgba(30, 30, 47). */
val GlassTint = Color(0xFF1E1E2F)

/** --bg-input, for the few surfaces that must be opaque. */
val Raised = Color(0xFF222222)

/** --text-primary, and --text-secondary cooled a touch to sit on the indigo. */
val Chalk = Color(0xFFFFFFFF)
val Silver = Color(0xFFAFAEBE)

/** Captions and placeholders. */
val Smoke = Color(0xFF7A798F)

/** Rules between rows. */
val Hairline = Color(0x14FFFFFF)

/** --accent-color, its hover shade, and the brighter ember used for small text so it stays legible. */
val Ember = Color(0xFFD64B17)
val EmberDeep = Color(0xFFC14C1F)
val EmberLight = Color(0xFFFF6A2B)

/** The colours of the website's liquid background: gold, hot orange and coral. */
val Gold = Color(0xFFFFD214)
val Blaze = Color(0xFFFF5805)
val Coral = Color(0xFFFF4606)

/** The website's up and down deltas. */
val Up = Color(0xFF4ADE80)
val Down = Color(0xFFF87171)

/** Glass dense enough to read over a live camera picture, dark enough not to look muddy on it. */
val CameraGlass = Color(0xC40A0914)

/**
 * Cal Sans for everything, headings and text alike. It has a single weight, so every weight a style
 * asks for points at the same file: Android would otherwise smear a fake bold over it.
 */
val CalSans = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { Font(R.font.calsans_regular, it) },
)

/** Cal Sans cut at its largest optical size, for numbers and headlines. */
val CalSansDisplay = FontFamily(Font(R.font.calsans_display, FontWeight.Normal))

/** Big numbers, as .metric-value on the website. Tabular, so digits do not shift as the score changes. */
fun scoreboard(size: Int) = TextStyle(
    fontFamily = CalSansDisplay,
    fontSize = size.sp,
    lineHeight = (size * 1.0f).sp,
    letterSpacing = (-0.03f * size).sp,
    fontFeatureSettings = "tnum",
)

/** .metric-label: small capitals spaced wide. */
val Eyebrow = TextStyle(
    fontFamily = CalSans,
    fontSize = 11.sp,
    lineHeight = 14.sp,
    letterSpacing = 1.8.sp,
)

private val type = Typography(
    displayLarge = TextStyle(fontFamily = CalSansDisplay, fontSize = 52.sp, lineHeight = 56.sp, letterSpacing = (-1.2).sp),
    displayMedium = TextStyle(fontFamily = CalSansDisplay, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontFamily = CalSansDisplay, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontFamily = CalSans, fontSize = 27.sp, lineHeight = 32.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontFamily = CalSans, fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
    // Cal Sans is drawn tight for headlines, so the small sizes get a little air between letters.
    titleMedium = TextStyle(fontFamily = CalSans, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = CalSans, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.1.sp),
    bodyMedium = TextStyle(fontFamily = CalSans, fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.15.sp),
    labelLarge = TextStyle(fontFamily = CalSans, fontSize = 17.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = CalSans, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.2.sp),
)

private val colors = darkColorScheme(
    primary = Ember,
    onPrimary = Chalk,
    secondary = EmberLight,
    background = Canvas,
    onBackground = Chalk,
    surface = Canvas,
    onSurface = Chalk,
    surfaceVariant = Raised,
    onSurfaceVariant = Silver,
    outline = Hairline,
    error = Down,
)

/** Settles quickly without a bounce. Used for most movement. */
val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/** The website's button curve, which overshoots a little. Used for things that pop in. */
val Overshoot = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

@Composable
fun NbnTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type, content = content)
}
