package com.nothingbutnet.live.ui.components

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import kotlin.math.roundToInt
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingbutnet.live.R
import com.nothingbutnet.live.ui.theme.Blaze
import com.nothingbutnet.live.ui.theme.CalSans
import com.nothingbutnet.live.ui.theme.CameraGlass
import com.nothingbutnet.live.ui.theme.Canvas
import com.nothingbutnet.live.ui.theme.Chalk
import com.nothingbutnet.live.ui.theme.Coral
import com.nothingbutnet.live.ui.theme.EaseOut
import com.nothingbutnet.live.ui.theme.Ember
import com.nothingbutnet.live.ui.theme.EmberLight
import com.nothingbutnet.live.ui.theme.Eyebrow
import com.nothingbutnet.live.ui.theme.GlassTint
import com.nothingbutnet.live.ui.theme.Gold
import com.nothingbutnet.live.ui.theme.Silver
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** True when the phone is set to remove animations. Everything that moves on its own checks this. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * The website's liquid background, made cheap enough for a phone. The page is the website's deep
 * indigo; its gold, orange and coral gather as a glow along the top, like light over a court, with a
 * cooler pool low down for depth. It only redraws, never recomposes, and allocates nothing per frame.
 */
@Composable
fun EmberBackdrop(modifier: Modifier = Modifier, moving: Boolean = true) {
    val still = rememberReducedMotion()
    // Paused rather than stopped, so it carries on from the same place when it moves again.
    val clock = remember { Animatable(0.12f) }
    LaunchedEffect(moving, still) {
        if (!moving || still) return@LaunchedEffect
        while (true) clock.animateTo(clock.value + 1f, tween(40_000, easing = LinearEasing))
    }
    Spacer(
        modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                // Each pool is a unit gradient moved into place, so the shaders are made once per size.
                fun pool(color: Color, alpha: Float, radius: Float, mid: Float = 0.4f) = Paint().apply {
                    isDither = true
                    shader = RadialGradient(
                        0f, 0f, radius,
                        intArrayOf(color.copy(alpha = alpha).toArgb(), color.copy(alpha = alpha * mid).toArgb(), Color.Transparent.toArgb()),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                val blaze = pool(Blaze, 0.34f, w * 1.05f)
                val gold = pool(Gold, 0.20f, w * 0.55f)
                val coral = pool(Coral, 0.10f, w * 0.75f)
                val indigo = pool(Color(0xFF3A2C9A), 0.22f, w * 1.1f, mid = 0.35f)
                val matrix = Matrix()
                fun Paint.at(x: Float, y: Float): Paint {
                    matrix.setTranslate(x, y)
                    shader.setLocalMatrix(matrix)
                    return this
                }
                onDrawBehind {
                    drawRect(Canvas)
                    val a = clock.value * 2 * PI.toFloat()
                    val h = size.height
                    drawIntoCanvas { c ->
                        val n = c.nativeCanvas
                        n.drawRect(0f, 0f, w, h, indigo.at(w * (0.05f + 0.10f * sin(a)), h * (1.02f - 0.03f * cos(a))))
                        n.drawRect(0f, 0f, w, h, coral.at(w * (1.05f - 0.08f * cos(a * 2)), h * (0.78f + 0.05f * sin(a))))
                        n.drawRect(0f, 0f, w, h, blaze.at(w * (0.42f + 0.14f * sin(a)), -w * (0.42f + 0.05f * cos(a))))
                        n.drawRect(0f, 0f, w, h, gold.at(w * (0.70f - 0.12f * cos(a)), -w * (0.20f + 0.04f * sin(a * 2))))
                    }
                }
            },
    )
}

/**
 * The website's .glass: a navy tint lit from the top left, so it reads as a pane catching the light,
 * and a border that is brightest at that corner and fades out towards the opposite one. There is no
 * blur behind it; over the soft backdrop the gradient reads the same and costs nothing.
 */
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color = GlassTint.copy(alpha = 0.42f),
    lit: Boolean = true,
    overhead: Boolean = false,
): Modifier =
    clip(shape).drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        // The light falls along the longer side, so a wide card and a tall one catch it the same way.
        // [overhead] lights it straight from above instead, so a symmetrical strip stays even across.
        val reach = if (overhead) Offset(0f, size.height) else Offset(minOf(size.width, size.height * 1.6f), minOf(size.height, size.width * 0.9f))
        val light = Brush.linearGradient(
            0f to Color.White.copy(alpha = if (overhead) 0.06f else 0.085f),
            0.5f to Color.White.copy(alpha = 0.025f),
            1f to Color.Transparent,
            start = Offset.Zero,
            end = reach,
        )
        val edge = Brush.linearGradient(
            0f to Color.White.copy(alpha = if (overhead) 0.18f else 0.30f),
            0.45f to Color.White.copy(alpha = if (overhead) 0.09f else 0.07f),
            1f to Color.White.copy(alpha = if (overhead) 0.07f else 0.035f),
            start = Offset.Zero,
            end = reach,
        )
        // Twice as wide as it shows: the clip removes the outer half.
        val stroke = Stroke(2.dp.toPx())
        onDrawBehind {
            drawOutline(outline, tint)
            if (lit) drawOutline(outline, light)
            drawOutline(outline, edge, style = stroke)
        }
    }

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(20.dp),
    radius: Dp = 24.dp,
    tint: Color = GlassTint.copy(alpha = 0.42f),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.glass(RoundedCornerShape(radius), tint).padding(padding), content = content)
}

/** .header-pill: a small ember-tinted capsule with a label in capitals. */
@Composable
fun HeaderPill(text: String, modifier: Modifier = Modifier, dot: Boolean = false, pulse: Boolean = false, color: Color = Ember) {
    Row(
        modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.28f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (dot) PulseDot(color, pulse)
        Text(text.uppercase(), style = com.nothingbutnet.live.ui.theme.PillLabel, color = Chalk)
    }
}

@Composable
fun PulseDot(color: Color, pulse: Boolean = true, size: Dp = 7.dp) {
    val still = rememberReducedMotion() || !pulse
    val ring = if (still) null else rememberInfiniteTransition("pulse").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = EaseOut)), label = "ring",
    )
    Canvas(Modifier.size(size)) {
        ring?.let {
            val t = it.value
            drawCircle(color.copy(alpha = 0.5f * (1 - t)), radius = this.size.minDimension / 2 * (1 + 1.4f * t))
        }
        drawCircle(color)
    }
}

/** .metric-label. */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = Silver) {
    Text(text.uppercase(), modifier, style = Eyebrow, color = color)
}

/** A card's or section's heading in Cal Sans capitals, as the website's .card-header h3. */
@Composable
fun CardHeading(text: String, modifier: Modifier = Modifier, color: Color = Silver) {
    Text(text.uppercase(), modifier.semantics { heading() }, style = com.nothingbutnet.live.ui.theme.CardHeading, color = color)
}

/** .bento-icon-wrapper: an ember-tinted tile that holds an icon. */
@Composable
fun IconWell(icon: ImageVector, modifier: Modifier = Modifier, size: Dp = 40.dp, tint: Color = EmberLight) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(tint.copy(alpha = 0.12f))
            .border(1.dp, tint.copy(alpha = 0.24f), RoundedCornerShape(size * 0.32f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(size * 0.52f), tint = tint)
    }
}

/** The website's nav title: logo and "nothingbutnet" in one word. */
@Composable
fun Wordmark(modifier: Modifier = Modifier, size: Dp = 30.dp) {
    Row(
        modifier.clearAndSetSemantics { contentDescription = "Nothing But Net" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Image(painterResource(R.drawable.nbn_logo), null, Modifier.size(size))
        Text("nothingbutnet", style = TextStyle(fontFamily = CalSans, fontSize = (size.value * 0.72f).sp, letterSpacing = (-0.6).sp), color = Chalk)
    }
}

/**
 * The website's fadeIn: rise 16dp while fading in, one after another. Only for what is on screen when
 * a page opens; pass [enabled] false afterwards so items scrolled back into view do not replay it.
 */
@Composable
fun Modifier.riseIn(order: Int, enabled: Boolean = true): Modifier {
    if (!enabled || rememberReducedMotion()) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(order * 60L)
        progress.animateTo(1f, tween(560, easing = EaseOut))
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1 - progress.value) * 16.dp.toPx()
    }
}

/** A hairline between rows inside a card. */
@Composable
fun Rule(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.075f)))
}

/** Keeps a surface readable over a camera picture or anything else busy. Unlit: a sheen over a photo looks milky. */
fun Modifier.cameraGlass(shape: Shape = RoundedCornerShape(24.dp)) = glass(shape, CameraGlass, lit = false)

/**
 * One row of a grouped glass list, like the rows of a settings page: the first row carries the top
 * of the pane and its light, the last carries the bottom, and those between are the plain middle.
 * Rows after the first get a rule along the top, inset by [inset].
 */
fun Modifier.groupedGlass(first: Boolean, last: Boolean, inset: Dp = 18.dp, radius: Dp = 24.dp): Modifier {
    val r = radius
    val shape = RoundedCornerShape(
        topStart = if (first) r else 0.dp, topEnd = if (first) r else 0.dp,
        bottomStart = if (last) r else 0.dp, bottomEnd = if (last) r else 0.dp,
    )
    return clip(shape).drawWithCache {
        val px = r.toPx()
        val reach = 6.dp.toPx()
        // The border is stroked on a shape that runs past the open ends, so the clip leaves only the sides.
        val frame = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    0f, if (first) 0f else -reach, size.width, if (last) size.height else size.height + reach,
                    topLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(if (first) px else 0f),
                    topRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(if (first) px else 0f),
                    bottomRightCornerRadius = androidx.compose.ui.geometry.CornerRadius(if (last) px else 0f),
                    bottomLeftCornerRadius = androidx.compose.ui.geometry.CornerRadius(if (last) px else 0f),
                ),
            )
        }
        val edge = if (first) {
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.30f),
                1f to Color.White.copy(alpha = 0.06f),
                start = Offset.Zero,
                end = Offset(size.width * 0.35f, size.height),
            )
        } else {
            androidx.compose.ui.graphics.SolidColor(Color.White.copy(alpha = if (last) 0.05f else 0.06f))
        }
        val light = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.06f), 1f to Color.Transparent, endY = 140.dp.toPx())
        val stroke = Stroke(2.dp.toPx())
        val rule = inset.toPx()
        onDrawBehind {
            drawRect(GlassTint.copy(alpha = 0.42f))
            if (first) drawRect(light)
            drawPath(frame, edge, style = stroke)
            if (!first) drawLine(Color.White.copy(alpha = 0.07f), Offset(rule, 0f), Offset(size.width - rule, 0f), 1.dp.toPx())
        }
    }
}

/** A row of small figures in one glass strip, split by hairlines, as the website's small stat cards. */
@Composable
fun Figures(items: List<Pair<String, String>>, modifier: Modifier = Modifier, size: Int = 26) {
    // Proportional, without a tabular 1's gap, and tracked a little looser than the hero number.
    val style = com.nothingbutnet.live.ui.theme.scoreboard(size).copy(fontFeatureSettings = "pnum", letterSpacing = (-0.015f * size).sp)
    Row(
        modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp), overhead = true),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, (value, label) ->
            if (i > 0) Box(Modifier.width(1.dp).height(28.dp).background(Color.White.copy(alpha = 0.11f)))
            Figure(value, label, style, Modifier.weight(1f))
        }
    }
}

/** A figure over its label, spaced by their ink: as much room above the digits as below the label. */
@Composable
private fun Figure(value: String, label: String, style: TextStyle, modifier: Modifier) {
    Layout(
        content = {
            Text(value, style = style, color = Chalk, maxLines = 1)
            Text(label.uppercase(), style = Eyebrow, color = Silver.copy(alpha = 0.8f), maxLines = 1)
        },
        modifier = modifier.semantics(mergeDescendants = true) { },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val number = measurables[0].measure(loose)
        val name = measurables[1].measure(loose)
        val margin = 17.dp.toPx()
        // Cal Sans figures and Inter capitals stand about 0.72 em tall.
        val numberBaseline = margin + 0.72f * style.fontSize.toPx()
        val nameBaseline = numberBaseline + 10.dp.toPx() + 0.72f * Eyebrow.fontSize.toPx()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else maxOf(number.width, name.width)
        layout(width, (nameBaseline + margin).roundToInt()) {
            number.place((width - number.width) / 2, (numberBaseline - number[FirstBaseline]).roundToInt())
            name.place((width - name.width) / 2, (nameBaseline - name[FirstBaseline]).roundToInt())
        }
    }
}

/**
 * Pages scroll under the clock and the navigation buttons, edge to edge. These fade whatever passes
 * under them into the page so the bars stay readable.
 */
@Composable
fun BoxScope.SystemBarScrims() {
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .height(insets.calculateTopPadding() + 16.dp)
            .background(Brush.verticalGradient(0f to Canvas.copy(alpha = 0.88f), 1f to Color.Transparent)),
    )
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(insets.calculateBottomPadding() + 16.dp)
            .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Canvas.copy(alpha = 0.92f))),
    )
}
