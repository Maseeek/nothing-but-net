package com.nothingbutnet.live.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingbutnet.live.domain.Shot
import com.nothingbutnet.live.ui.theme.Blaze
import com.nothingbutnet.live.ui.theme.Chalk
import com.nothingbutnet.live.ui.theme.EaseOut
import com.nothingbutnet.live.ui.theme.Ember
import com.nothingbutnet.live.ui.theme.EmberDeep
import com.nothingbutnet.live.ui.theme.EmberLight
import com.nothingbutnet.live.ui.theme.Gold
import com.nothingbutnet.live.ui.theme.Inter
import androidx.compose.ui.text.font.FontWeight
import com.nothingbutnet.live.ui.theme.Night
import com.nothingbutnet.live.ui.theme.Silver
import com.nothingbutnet.live.ui.theme.Smoke
import kotlin.math.roundToInt

/** A make is a solid ember ball, a miss an open silver ring. The same marks appear everywhere a shot does. */
fun DrawScope.shotMark(center: Offset, radius: Float, made: Boolean, alpha: Float = 1f) {
    if (made) {
        drawCircle(Ember, radius * 1.55f, center, alpha = 0.26f * alpha)
        drawCircle(
            Brush.radialGradient(listOf(EmberLight, Ember, EmberDeep), center = center + Offset(-radius * 0.35f, -radius * 0.35f), radius = radius * 1.6f),
            radius, center, alpha = alpha,
        )
    } else {
        drawCircle(Silver, radius * 0.82f, center, style = Stroke(radius * 0.30f), alpha = 0.85f * alpha)
    }
}

/**
 * A session's shots in order, evenly spaced. When they do not all fit, the end that is cut off fades
 * out: the oldest shots when [latest] is set, as on the camera page, and otherwise the newest.
 */
@Composable
fun ShotStrip(shots: List<Shot>, modifier: Modifier = Modifier, mark: Dp = 9.dp, latest: Boolean = false) {
    Canvas(
        modifier
            .fillMaxWidth()
            .height(mark + 8.dp)
            .semantics { contentDescription = "${shots.count { it.made }} of ${shots.size} made" },
    ) {
        val r = mark.toPx() / 2
        val step = mark.toPx() * 1.75f
        val fit = ((size.width - 2 * r * 1.2f) / step).toInt() + 1
        val cut = shots.size > fit
        val shown = if (!cut) shots else if (latest) shots.takeLast(fit) else shots.take(fit)
        shown.forEachIndexed { i, s ->
            // The marks nearest the cut-off end fade out, faintest at the very edge.
            val fromEdge = if (latest) i else shown.lastIndex - i
            val fade = if (cut && fromEdge < 4) (fromEdge + 1) / 5f else 1f
            val c = Offset(r * 1.2f + i * step, size.height / 2)
            shotMark(c, r, s.made, fade)
        }
    }
}

/**
 * Every shot as a numbered bubble, like the website's shot timeline, for correcting the ones that
 * were called wrong. A gold dot marks a call the engine was not sure of.
 */
@Composable
fun ShotGrid(shots: List<Shot>, selected: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val number = remember { TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, fontFeatureSettings = "tnum") }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // As many columns as fit at a comfortable size, spread across the whole width like a calendar.
        val columns = maxOf(5, (maxWidth / 52.dp).toInt())
        val cell = maxWidth / columns
        Column {
            shots.indices.chunked(columns).forEach { row ->
                Row {
                    row.forEach { i ->
                        val s = shots[i]
                        Box(
                            Modifier
                                .semantics { contentDescription = "Shot ${i + 1}, ${if (s.made) "made" else "missed"}${if (s.unsure) ", not certain" else ""}" }
                                .pressable { onSelect(i) }
                                .size(cell, 52.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(Modifier.size(48.dp)) {
                                val r = 17.dp.toPx()
                                if (selected == i) {
                                    drawCircle(Chalk, r + 4.5.dp.toPx(), center, style = Stroke(2.dp.toPx()))
                                }
                                if (s.made) {
                                    drawCircle(Ember.copy(alpha = 0.20f), r * 1.32f, center)
                                    drawCircle(
                                        Brush.radialGradient(listOf(EmberLight, Ember, EmberDeep), center = center + Offset(-r * 0.4f, -r * 0.4f), radius = r * 1.7f),
                                        r, center,
                                    )
                                } else {
                                    drawCircle(Color.White.copy(alpha = 0.035f), r, center)
                                    drawCircle(Silver.copy(alpha = 0.55f), r - 0.75.dp.toPx(), center, style = Stroke(1.5.dp.toPx()))
                                }
                                val text = measurer.measure("${i + 1}", number.copy(color = if (s.made) Chalk else Silver))
                                drawText(text, topLeft = center - Offset(text.size.width / 2f, text.size.height / 2f))
                                if (s.unsure) {
                                    val at = center + Offset(r * 0.74f, -r * 0.74f)
                                    drawCircle(Night, 5.5.dp.toPx(), at)
                                    drawCircle(Gold, 4.dp.toPx(), at)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Runs from where it was to [percent] once when first shown, so the gauge and the number move together. */
@Composable
fun rememberSweep(percent: Double, animate: Boolean): State<Float> {
    val target = (percent / 100).toFloat().coerceIn(0f, 1f)
    val sweep = remember { Animatable(if (animate) 0f else target) }
    LaunchedEffect(target) { sweep.animateTo(target, tween(if (animate) 1200 else 500, easing = EaseOut)) }
    return sweep.asState()
}

/**
 * The hero dial: a ring of ticks open at the bottom that fills like a glass, up both sides at once
 * from the gap to the top, so it is symmetrical whatever it shows. Full, the sides meet on the centre
 * tick ([ticks] is odd so there is one). The lit ticks warm from deep ember low down towards gold,
 * hottest at the level, glow, and end in a pale needle on each side.
 */
@Composable
fun TickDial(sweep: State<Float>, modifier: Modifier = Modifier, ticks: Int = 57, length: Dp = 15.dp) {
    val glow = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = Blaze.copy(alpha = 0.7f).toArgb()
        }
    }
    Canvas(modifier) {
        val long = length.toPx()
        val width = 3.2.dp.toPx()
        val outer = dialOuter(size.minDimension, long)
        val s = sweep.value
        val half = (ticks - 1) / 2
        // How far up each side is lit, in ticks from the gap. -1 lights nothing.
        val level = if (s <= 0.001f) -1 else (s * half).roundToInt()
        // A warm pool behind the number, brighter the fuller the dial.
        drawCircle(
            Brush.radialGradient(listOf(Ember.copy(alpha = 0.12f + 0.08f * s), Color.Transparent), center, outer),
            outer, center,
        )
        fun ends(i: Int, inward: Float, outward: Float = 0f): Pair<Offset, Offset> {
            val a = Math.toRadians((DialStart + DialSpan * i / (ticks - 1)).toDouble())
            val dir = Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat())
            return center + dir * (outer - inward) to center + dir * (outer + outward)
        }
        fun height(i: Int) = minOf(i, ticks - 1 - i)
        drawIntoCanvas {
            glow.strokeWidth = width * 1.6f
            glow.maskFilter = BlurMaskFilter(width * 3f, BlurMaskFilter.Blur.NORMAL)
            for (i in 0 until ticks) {
                if (height(i) > level) continue
                val (p, q) = ends(i, long)
                it.nativeCanvas.drawLine(p.x, p.y, q.x, q.y, glow)
            }
        }
        for (i in 0 until ticks) {
            val h = height(i)
            val needle = h == level
            val (p, q) = if (needle) ends(i, long + 2.dp.toPx(), 1.5.dp.toPx()) else ends(i, long)
            val color = when {
                // Pure white only where the two sides meet; otherwise a warm ivory that belongs to the ember.
                needle -> if (h == half) Chalk else Ivory
                // By height, and by how near the level it is, so the top of any fill runs hottest.
                h < level -> heat(0.35f * h / half + 0.65f * h / level)
                else -> Color.White.copy(alpha = 0.16f)
            }
            drawLine(color, p, q, width, StrokeCap.Round)
        }
    }
}

/** Where the dial's ring starts and how far round it runs, in degrees clockwise from three o'clock. */
private const val DialSpan = 264f
private const val DialStart = 90f + (360f - DialSpan) / 2
private val Ivory = Color(0xE6FFEBD2)

/** The radius of the ticks' outer ends, for a dial [size] across with ticks [long] long. */
private fun dialOuter(size: Float, long: Float) = size / 2 - long * 0.3f

/** Deep ember at the bottom of the dial, through the website's hot orange, to gold at the top. */
private fun heat(t: Float): Color = when {
    t < 0.55f -> androidx.compose.ui.graphics.lerp(EmberDeep, Blaze, t / 0.55f)
    else -> androidx.compose.ui.graphics.lerp(Blaze, Color(0xFFFFB020), (t - 0.55f) / 0.45f)
}

/**
 * A [TickDial] with its reading inside: [label] above the percentage, [caption] below it, and
 * [footer] in the gap at the bottom. The lines are spaced alike and the block is centred on the
 * ring: with a caption the percentage's capitals sit on the centre, without one the label and the
 * percentage together do.
 */
@Composable
fun DialReading(
    sweep: State<Float>,
    label: String,
    modifier: Modifier = Modifier,
    dial: Dp = 300.dp,
    ticks: Int = 57,
    length: Dp = 15.dp,
    size: Int = 84,
    caption: String? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    Layout(
        content = {
            TickDial(sweep, Modifier.size(dial), ticks, length)
            Text(label.uppercase(), style = com.nothingbutnet.live.ui.theme.Eyebrow, color = Silver)
            PercentText((sweep.value * 100).roundToInt(), size, balance = 0.55f)
            if (caption != null) Text(caption, style = CaptionStyle, color = Silver)
            if (footer != null) Box { footer() }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val ring = measurables[0].measure(loose)
        val top = measurables[1].measure(loose)
        val number = measurables[2].measure(loose)
        val below = if (caption != null) measurables[3].measure(loose) else null
        val foot = if (footer != null) measurables.last().measure(loose) else null
        fun baseline(p: androidx.compose.ui.layout.Placeable) =
            p[FirstBaseline].takeIf { it != AlignmentLine.Unspecified } ?: (p.height * 0.8f).roundToInt()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else ring.width
        val cx = width / 2
        val cy = ring.height / 2
        val cap = CapHeight * size.sp.toPx()
        val labelCap = CapHeight * com.nothingbutnet.live.ui.theme.Eyebrow.fontSize.toPx()
        // The space between lines grows with the number, so a smaller dial keeps its proportions.
        val gap = (size * 0.2f).dp.toPx()
        // With a caption the number's capitals straddle the centre and the label and caption balance
        // each other; without one, the label and number are centred together.
        val numberBaseline = cy + cap / 2 + if (below == null) (gap + labelCap) / 2 else 0f
        val labelBaseline = numberBaseline - cap - gap
        val captionBaseline = numberBaseline + gap + CapHeight * CaptionStyle.fontSize.toPx()
        // The footer sits inside the gap, centred between the ring's last ticks.
        val long = length.toPx()
        val tickMiddle = dialOuter(ring.height.toFloat(), long) - long / 2
        val mouth = cy + tickMiddle * kotlin.math.cos(Math.toRadians((360.0 - DialSpan) / 2)).toFloat()
        val footTop = foot?.let { (mouth - it.height / 2f).roundToInt() } ?: 0
        val bottom = maxOf(mouth + long, footTop + (foot?.height ?: 0).toFloat())
        layout(width, bottom.roundToInt()) {
            ring.place(cx - ring.width / 2, 0)
            top.place(cx - top.width / 2, (labelBaseline - baseline(top)).roundToInt())
            number.place(cx - number.width / 2, (numberBaseline - baseline(number)).roundToInt())
            below?.place(cx - below.width / 2, (captionBaseline - baseline(below)).roundToInt())
            foot?.place(cx - foot.width / 2, footTop)
        }
    }
}

private val CaptionStyle = TextStyle(fontFamily = Inter, fontSize = 14.sp, lineHeight = 18.sp)

/**
 * A number whose digits roll up when they change, like a scoreboard. The digits are tabular, so a
 * changing digit never moves its neighbours.
 */
@Composable
fun RollingNumber(value: Int, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val text = value.toString()
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = text }) {
        text.forEachIndexed { i, c ->
            // Keyed from the right, so the units stay in place when a digit is added in front.
            key(text.length - i) {
                AnimatedContent(
                    targetState = c,
                    transitionSpec = {
                        val up = targetState > initialState || (initialState == '9' && targetState == '0')
                        val dir = if (up) 1 else -1
                        (slideInVertically(tween(320, easing = EaseOut)) { it * dir } + fadeIn(tween(200)))
                            .togetherWith(slideOutVertically(tween(320, easing = EaseOut)) { -it * dir } + fadeOut(tween(160)))
                            .using(SizeTransform(clip = true))
                    },
                    label = "digit",
                ) { digit -> Text(digit.toString(), style = style, color = color) }
            }
        }
    }
}

/** FG% by session, oldest first, as a smooth ember line over a fading fill, with the latest value on its point. */
@Composable
fun TrendChart(values: List<Double>, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val label = remember { TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 10.sp, color = Smoke, fontFeatureSettings = "tnum") }
    val value = remember { TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Chalk, fontFeatureSettings = "tnum") }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(1000, delayMillis = 250, easing = EaseOut)) }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(150.dp)
            .semantics { contentDescription = "Field goal percentage over the last ${values.size} sessions" },
    ) {
        val left = 6.dp.toPx()
        val right = size.width - 40.dp.toPx()
        val top = 26.dp.toPx()
        val bottom = size.height - 4.dp.toPx()
        // Scaled to the sessions shown, in steps of ten, so a change of a few points is visible.
        var low = ((values.minOrNull() ?: 0.0) - 8).coerceAtLeast(0.0).let { (it / 10).toInt() * 10 }
        var high = ((values.maxOrNull() ?: 100.0) + 8).coerceAtMost(100.0).let { minOf(100, ((it + 9.99) / 10).toInt() * 10) }
        // An even number of steps, so the middle line is a round number too.
        if ((high - low) / 10 % 2 == 1) if (high < 100) high += 10 else low -= 10
        val span = (high - low).coerceAtLeast(20)
        fun y(v: Double) = bottom - ((v - low) / span * (bottom - top)).toFloat()
        val dash = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx()))
        for (tick in listOf(low, (low + high) / 2, high)) {
            val at = y(tick.toDouble())
            drawLine(Color.White.copy(alpha = if (tick == low) 0.10f else 0.06f), Offset(0f, at), Offset(right + 8.dp.toPx(), at), 1.dp.toPx(), pathEffect = if (tick == low) null else dash)
            val text = measurer.measure("$tick%", label)
            drawText(text, topLeft = Offset(size.width - text.size.width, at - text.size.height / 2))
        }
        if (values.isEmpty()) return@Canvas
        val points = values.mapIndexed { i, v ->
            Offset(if (values.size == 1) (left + right) / 2 else left + (right - left) * i / (values.size - 1), y(v))
        }
        val line = smooth(points)
        val shown = left + (right - left) * reveal.value
        clipRect(right = shown + 12.dp.toPx(), top = 0f) {
            val area = Path().apply {
                addPath(line)
                lineTo(points.last().x, bottom)
                lineTo(points.first().x, bottom)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(Blaze.copy(alpha = 0.30f), Ember.copy(alpha = 0.0f)), startY = top, endY = bottom))
            drawPath(line, Blaze.copy(alpha = 0.22f), style = Stroke(9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(line, Brush.horizontalGradient(listOf(EmberDeep, Blaze, Color(0xFFFF9A3D)), startX = left, endX = right), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            points.forEachIndexed { i, p ->
                if (i != points.lastIndex) drawCircle(Night, 3.dp.toPx(), p)
                if (i != points.lastIndex) drawCircle(EmberLight.copy(alpha = 0.9f), 3.dp.toPx(), p, style = Stroke(1.5.dp.toPx()))
            }
        }
        if (reveal.value > 0.95f) {
            val p = points.last()
            drawCircle(Blaze.copy(alpha = 0.28f), 11.dp.toPx(), p)
            drawCircle(Chalk, 5.dp.toPx(), p)
            drawCircle(Ember, 2.5.dp.toPx(), p)
            val text = measurer.measure("${values.last().roundToInt()}%", value)
            val tx = (p.x - text.size.width / 2f).coerceIn(0f, size.width - text.size.width)
            val ty = (p.y - 14.dp.toPx() - text.size.height).coerceAtLeast(0f)
            drawText(text, topLeft = Offset(tx, ty))
        }
    }
}

/** A curve through every point that never overshoots them, so a line from 0% never dips below 0%. */
private fun smooth(points: List<Offset>): Path {
    val path = Path()
    if (points.isEmpty()) return path
    path.moveTo(points[0].x, points[0].y)
    if (points.size == 1) return path
    val n = points.size
    val dx = FloatArray(n - 1) { points[it + 1].x - points[it].x }
    val slope = FloatArray(n - 1) { (points[it + 1].y - points[it].y) / dx[it] }
    val tangent = FloatArray(n)
    tangent[0] = slope[0]
    tangent[n - 1] = slope[n - 2]
    for (i in 1 until n - 1) tangent[i] = if (slope[i - 1] * slope[i] <= 0) 0f else (slope[i - 1] + slope[i]) / 2
    for (i in 0 until n - 1) {
        if (slope[i] == 0f) {
            tangent[i] = 0f
            tangent[i + 1] = 0f
        } else {
            val a = tangent[i] / slope[i]
            val b = tangent[i + 1] / slope[i]
            val h = a * a + b * b
            if (h > 9) {
                val t = 3 / kotlin.math.sqrt(h)
                tangent[i] = t * a * slope[i]
                tangent[i + 1] = t * b * slope[i]
            }
        }
    }
    for (i in 0 until n - 1) {
        val p = points[i]
        val q = points[i + 1]
        val third = dx[i] / 3
        path.cubicTo(p.x + third, p.y + tangent[i] * third, q.x - third, q.y - tangent[i + 1] * third, q.x, q.y)
    }
    return path
}

/** Release angle of every measured shot. Makes stack above the axis and misses below it. */
@Composable
fun AngleChart(shots: List<Shot>, target: Int, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val label = remember { TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 11.sp, color = Smoke) }
    val measured = shots.filter { it.releaseDeg > 0 }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(176.dp)
            .semantics { contentDescription = "Release angles of ${measured.size} shots, target $target degrees" },
    ) {
        val low = minOf(35.0, measured.minOfOrNull { it.releaseDeg } ?: 35.0) - 2
        val high = maxOf(65.0, measured.maxOfOrNull { it.releaseDeg } ?: 65.0) + 2
        val pad = 10.dp.toPx()
        fun x(deg: Double) = pad + ((deg - low) / (high - low) * (size.width - 2 * pad)).toFloat()
        val axis = size.height / 2
        val band = 2.0
        val bandTop = 22.dp.toPx()
        val bandBottom = size.height - 20.dp.toPx()
        drawRoundRect(
            Brush.verticalGradient(listOf(Ember.copy(alpha = 0.0f), Ember.copy(alpha = 0.16f), Ember.copy(alpha = 0.0f)), startY = bandTop, endY = bandBottom),
            Offset(x(target - band), bandTop),
            Size(x(target + band) - x(target - band), bandBottom - bandTop),
            CornerRadius(4.dp.toPx()),
        )
        drawLine(Ember.copy(alpha = 0.5f), Offset(x(target.toDouble()), bandTop), Offset(x(target.toDouble()), bandBottom), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())))
        drawLine(Color.White.copy(alpha = 0.12f), Offset(0f, axis), Offset(size.width, axis), 1.dp.toPx())
        var tick = ((low / 10).toInt() + 1) * 10
        while (tick < high) {
            val text = measurer.measure("$tick°", label)
            drawText(text, topLeft = Offset(x(tick.toDouble()) - text.size.width / 2, size.height - text.size.height))
            tick += 10
        }
        val heading = measurer.measure("Target $target°", label.copy(color = EmberLight))
        drawText(heading, topLeft = Offset((x(target.toDouble()) - heading.size.width / 2).coerceIn(0f, size.width - heading.size.width), 0f))
        // Stack marks that would overlap, making them smaller when a stack would not fit.
        fun stack(r: Float): Map<Pair<Boolean, Int>, List<Shot>> =
            measured.groupBy { it.made to (x(it.releaseDeg) / (2.4f * r)).toInt() }
        var r = 5.5.dp.toPx()
        val room = axis - 26.dp.toPx()
        while (r > 1.5.dp.toPx() && (stack(r).values.maxOfOrNull { it.size } ?: 0) * 2.5f * r > room) r *= 0.85f
        for ((key, shown) in stack(r)) {
            val (made, column) = key
            // Beyond that the stack is cut off at the top of the chart rather than drawn over the page.
            repeat(minOf(shown.size, (room / (2.5f * r)).toInt())) { n ->
                val offset = (n + 0.5f) * 2.5f * r + 3.dp.toPx()
                shotMark(Offset((column + 0.5f) * 2.4f * r, if (made) axis - offset else axis + offset), r, made)
            }
        }
    }
}

/**
 * A percentage with a small sign level with the top of the digits, like a unit. [balance] is the share
 * of the sign's width left empty in front of the digits: centred, 0 centres the whole and 1 the digits
 * alone. The sign is small and light, so the eye puts the middle somewhere between the two.
 */
@Composable
fun PercentText(value: Int, size: Int, modifier: Modifier = Modifier, rolling: Boolean = false, balance: Float = 0f) {
    val signSize = (size * 0.42f).roundToInt().coerceAtLeast(13)
    Layout(
        content = {
            val style = com.nothingbutnet.live.ui.theme.scoreboard(size)
            // Rolling digits must be tabular so they do not shift; still ones read better proportional,
            // without the wide gap a tabular 1 leaves.
            if (rolling) RollingNumber(value, style, Chalk) else Text("$value", style = style.copy(fontFeatureSettings = "pnum"), color = Chalk)
            Text("%", style = com.nothingbutnet.live.ui.theme.scoreboard(signSize), color = EmberLight)
        },
        modifier = modifier.clearAndSetSemantics { contentDescription = "$value percent" },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val digits = measurables[0].measure(loose)
        val sign = measurables[1].measure(loose)
        fun baseline(p: androidx.compose.ui.layout.Placeable) =
            p[FirstBaseline].takeIf { it != AlignmentLine.Unspecified } ?: (p.height * 0.8f).roundToInt()
        // Lines up the top of the sign with the top of the digits, which stand one cap height tall.
        val signY = (baseline(digits) - CapHeight * size.sp.toPx()) - (baseline(sign) - CapHeight * signSize.sp.toPx())
        // The digits' tight tracking also trims the space after the last one, so the gap gives that
        // back: without it a 7's arm runs into the sign. A share of the sign's width is mirrored on
        // the left, so that when the whole is centred the digits sit nearer the middle.
        val gap = (size * 0.035f).sp.roundToPx()
        val lead = ((sign.width + gap) * balance).roundToInt()
        // The digits' baseline, not the raised sign's, is the one to line up with.
        val line = baseline(digits)
        layout(lead + digits.width + gap + sign.width, digits.height, mapOf(FirstBaseline to line, LastBaseline to line)) {
            digits.place(lead, 0)
            sign.place(lead + digits.width + gap, signY.roundToInt())
        }
    }
}

/** Cal Sans digits and capitals stand 0.72 em tall. */
private const val CapHeight = 0.72f
