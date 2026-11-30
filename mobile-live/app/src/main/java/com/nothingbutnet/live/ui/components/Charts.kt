package com.nothingbutnet.live.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingbutnet.live.domain.Shot
import com.nothingbutnet.live.ui.theme.Ash
import com.nothingbutnet.live.ui.theme.Barlow
import com.nothingbutnet.live.ui.theme.Bone
import com.nothingbutnet.live.ui.theme.Ember
import com.nothingbutnet.live.ui.theme.EmberBright
import com.nothingbutnet.live.ui.theme.Line

fun DrawScope.shotMark(center: Offset, radius: Float, made: Boolean, color: Color = if (made) EmberBright else Ash) {
    if (made) drawCircle(color, radius, center)
    else drawCircle(color, radius * 0.82f, center, style = Stroke(radius * 0.36f))
}

/** A session's shots in order. The same marks appear everywhere a shot does. */
@Composable
fun ShotStrip(shots: List<Shot>, modifier: Modifier = Modifier, max: Int = 24, mark: Dp = 9.dp) {
    val shown = shots.takeLast(max)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(mark + 2.dp)
            .semantics { contentDescription = "${shots.count { it.made }} of ${shots.size} made" },
    ) {
        val r = mark.toPx() / 2
        val gap = minOf(mark.toPx() * 1.5f, if (shown.size > 1) (size.width - 2 * r) / (shown.size - 1) else mark.toPx())
        shown.forEachIndexed { i, s -> shotMark(Offset(r + i * gap, size.height / 2), r, s.made) }
    }
}

/** Every shot as its own target, for correcting the ones that were called wrong. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShotGrid(shots: List<Shot>, selected: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        shots.forEachIndexed { i, s ->
            Box(
                Modifier
                    .semantics { contentDescription = "Shot ${i + 1}, ${if (s.made) "made" else "missed"}${if (s.unsure) ", not certain" else ""}" }
                    .pressable { onSelect(i) }
                    .size(48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(48.dp)) {
                    if (selected == i) drawCircle(Line, 22.dp.toPx())
                    shotMark(center, 11.dp.toPx(), s.made)
                    if (s.unsure) drawLine(Bone, Offset(center.x - 6.dp.toPx(), center.y + 18.dp.toPx()), Offset(center.x + 6.dp.toPx(), center.y + 18.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}

/** FG% by session, oldest first. */
@Composable
fun TrendChart(values: List<Double>, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val label = remember { TextStyle(fontFamily = Barlow, fontSize = 12.sp, color = Ash) }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(140.dp)
            .semantics { contentDescription = "Field goal percentage over the last ${values.size} sessions" },
    ) {
        val left = 34.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 8.dp.toPx()
        val right = size.width - 8.dp.toPx()
        fun y(v: Double) = bottom - (v / 100 * (bottom - top)).toFloat()
        for (tick in listOf(0, 50, 100)) {
            drawLine(Line, Offset(left, y(tick.toDouble())), Offset(size.width, y(tick.toDouble())), 1.dp.toPx())
            val text = measurer.measure("$tick%", label)
            drawText(text, topLeft = Offset(0f, y(tick.toDouble()) - text.size.height / 2))
        }
        if (values.isEmpty()) return@Canvas
        val inset = 12.dp.toPx()
        fun x(i: Int) = if (values.size == 1) (left + right) / 2 else left + inset + (right - left - inset) * i / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
        drawPath(path, Ember, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        values.forEachIndexed { i, v -> drawCircle(if (i == values.lastIndex) EmberBright else Ember, if (i == values.lastIndex) 5.dp.toPx() else 3.dp.toPx(), Offset(x(i), y(v))) }
    }
}

/** Release angle of every measured shot. Makes stack above the axis and misses below it. */
@Composable
fun AngleChart(shots: List<Shot>, target: Int, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val label = remember { TextStyle(fontFamily = Barlow, fontSize = 12.sp, color = Ash) }
    val measured = shots.filter { it.releaseDeg > 0 }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(180.dp)
            .semantics { contentDescription = "Release angles of ${measured.size} shots, target $target degrees" },
    ) {
        val low = minOf(35.0, measured.minOfOrNull { it.releaseDeg } ?: 35.0) - 2
        val high = maxOf(65.0, measured.maxOfOrNull { it.releaseDeg } ?: 65.0) + 2
        val pad = 10.dp.toPx()
        fun x(deg: Double) = pad + ((deg - low) / (high - low) * (size.width - 2 * pad)).toFloat()
        val axis = size.height / 2
        val band = 2.0
        drawRect(Line, Offset(x(target - band), 18.dp.toPx()), androidx.compose.ui.geometry.Size(x(target + band) - x(target - band), size.height - 36.dp.toPx()))
        drawLine(Line, Offset(0f, axis), Offset(size.width, axis), 1.dp.toPx())
        var tick = ((low / 10).toInt() + 1) * 10
        while (tick < high) {
            val text = measurer.measure("$tick°", label)
            drawText(text, topLeft = Offset(x(tick.toDouble()) - text.size.width / 2, size.height - text.size.height))
            tick += 10
        }
        val heading = measurer.measure("Target $target°", label.copy(color = Bone))
        drawText(heading, topLeft = Offset((x(target.toDouble()) - heading.size.width / 2).coerceIn(0f, size.width - heading.size.width), 0f))
        // Stack marks that would overlap, making them smaller when a stack would not fit.
        fun stack(r: Float): Map<Pair<Boolean, Int>, List<Shot>> =
            measured.groupBy { it.made to (x(it.releaseDeg) / (2.1f * r)).toInt() }
        var r = 5.5.dp.toPx()
        val room = axis - 24.dp.toPx()
        while (r > 1.5.dp.toPx() && (stack(r).values.maxOfOrNull { it.size } ?: 0) * 2.2f * r > room) r *= 0.85f
        for ((key, shown) in stack(r)) {
            val (made, column) = key
            // Beyond that the stack is cut off at the top of the chart rather than drawn over the page.
            repeat(minOf(shown.size, (room / (2.2f * r)).toInt())) { n ->
                val offset = (n + 0.5f) * 2.2f * r + 3.dp.toPx()
                shotMark(Offset((column + 0.5f) * 2.1f * r, if (made) axis - offset else axis + offset), r, made)
            }
        }
    }
}
