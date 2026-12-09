package com.nothingbutnet.live.ui.live

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nothingbutnet.live.capture.CloseUp
import com.nothingbutnet.live.engine.Rim
import com.nothingbutnet.live.ui.theme.Chalk
import com.nothingbutnet.live.ui.theme.Ember
import com.nothingbutnet.live.ui.theme.EmberLight
import kotlin.math.atan2
import kotlin.math.hypot

private val TrailLength = 22

private class Trail {
    val xs = FloatArray(TrailLength)
    val ys = FloatArray(TrailLength)
    var count = 0
    var head = 0

    fun add(x: Float, y: Float) {
        xs[head] = x
        ys[head] = y
        head = (head + 1) % TrailLength
        if (count < TrailLength) count++
    }

    fun clear() {
        count = 0
    }
}

/** Ball, trail, predicted arc and rim. Reads the newest frame while drawing, so it never recomposes. */
@Composable
internal fun TrackingOverlay(viewModel: LiveViewModel, placement: Placement, rim: Rim?, modifier: Modifier) {
    val trail = remember { Trail() }
    val seen = remember { arrayOfNulls<Any>(1) }
    Canvas(modifier) {
        val frame = viewModel.frame ?: return@Canvas
        if (seen[0] !== frame) {
            seen[0] = frame
            if (frame.ballVisible) trail.add(frame.ballX, frame.ballY) else trail.clear()
        }
        rim?.let { drawRim(it, placement, Chalk.copy(alpha = 0.75f)) }

        frame.arc?.let { arc ->
            // The flight the engine expects from here: up to three quarters of a second.
            var previous: Offset? = null
            for (i in 0..24) {
                val t = i * 0.03f
                val y = arc.ay + arc.by * t + arc.cy * t * t
                val p = Offset(placement.x(arc.ax + arc.bx * t), placement.y(y))
                previous?.let { if (i % 2 == 0) drawLine(Chalk.copy(alpha = 0.8f), it, p, 3.dp.toPx(), StrokeCap.Round) }
                previous = p
                if (rim != null && arc.by + 2 * arc.cy * t > 0 && y > maxOf(rim.leftY, rim.rightY)) break
            }
        }
        for (i in 1 until trail.count) {
            val a = (trail.head - i - 1 + 2 * TrailLength) % TrailLength
            val b = (trail.head - i + 2 * TrailLength) % TrailLength
            val fade = 1f - i / TrailLength.toFloat()
            drawLine(
                Ember.copy(alpha = fade),
                Offset(placement.x(trail.xs[a]), placement.y(trail.ys[a])),
                Offset(placement.x(trail.xs[b]), placement.y(trail.ys[b])),
                (2 + 5 * fade).dp.toPx(), StrokeCap.Round,
            )
        }
        if (frame.ballVisible) {
            drawCircle(
                EmberLight, frame.ballR * placement.scale * 1.25f,
                Offset(placement.x(frame.ballX), placement.y(frame.ballY)), style = Stroke(3.dp.toPx()),
            )
        }
    }
}

private fun DrawScope.drawRim(rim: Rim, p: Placement, color: Color) {
    val a = Offset(p.x(rim.leftX), p.y(rim.leftY))
    val b = Offset(p.x(rim.rightX), p.y(rim.rightY))
    val width = hypot(b.x - a.x, b.y - a.y)
    val mid = Offset((a.x + b.x) / 2, (a.y + b.y) / 2)
    rotate(Math.toDegrees(atan2(b.y - a.y, b.x - a.x).toDouble()).toFloat(), mid) {
        drawOval(
            color, Offset(mid.x - width / 2, mid.y - width * 0.1f), Size(width, width * 0.2f),
            style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))),
        )
    }
}

/**
 * Two rings to put on the ends of the rim. Each is moved by a grip hanging below it, so the finger
 * never covers the spot being lined up. Dragging is relative: the ring does not jump to the finger.
 */
@Composable
internal fun RimAimer(
    rim: Rim,
    placement: Placement,
    size: IntSize,
    closeUp: () -> CloseUp?,
    onAim: (Boolean?) -> Unit,
    onMove: (Rim) -> Unit,
    modifier: Modifier,
) {
    val currentRim by rememberUpdatedState(rim)
    val currentPlacement by rememberUpdatedState(placement)
    val currentMove by rememberUpdatedState(onMove)
    val currentAim by rememberUpdatedState(onAim)
    Canvas(
        modifier
            .semantics { contentDescription = "Rim handles. Drag them onto the two ends of the rim." }
            .pointerInput(size) {
                val drop = 64.dp.toPx()
                val reach = 44.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val p = currentPlacement
                    val start = currentRim
                    val l = Offset(p.x(start.leftX), p.y(start.leftY))
                    val r = Offset(p.x(start.rightX), p.y(start.rightY))
                    // Grabbing either the grip or the ring works. The nearest one wins.
                    fun reachTo(end: Offset) = minOf((down.position - end).getDistance(), (down.position - end - Offset(0f, drop)).getDistance())
                    val dl = reachTo(l)
                    val dr = reachTo(r)
                    if (minOf(dl, dr) > reach) return@awaitEachGesture
                    val left = dl <= dr
                    down.consume()
                    currentAim(left)
                    // Several moves can arrive in one frame, before the rim has been recomposed, so the
                    // travel is added up here rather than onto the rim from the last composition.
                    var travel = Offset.Zero
                    try {
                        drag(down.id) { change ->
                            travel += change.positionChange()
                            change.consume()
                            val place = currentPlacement
                            val minGap = 12f
                            fun x(from: Float, low: Float, high: Float) = (from + travel.x / place.scale).coerceIn(low, maxOf(low, high))
                            fun y(from: Float) = (from + travel.y / place.scale).coerceIn(place.imageY(0f), place.imageY(size.height.toFloat()))
                            currentMove(
                                if (left) start.copy(
                                    leftX = x(start.leftX, place.imageX(0f), start.rightX - minGap),
                                    leftY = y(start.leftY),
                                ) else start.copy(
                                    rightX = x(start.rightX, start.leftX + minGap, place.imageX(size.width.toFloat())),
                                    rightY = y(start.rightY),
                                ),
                            )
                        }
                    } finally {
                        currentAim(null)
                    }
                }
            },
    ) {
        drawRim(rim, placement, Chalk)
        handle(Offset(placement.x(rim.leftX), placement.y(rim.leftY)))
        handle(Offset(placement.x(rim.rightX), placement.y(rim.rightY)))
        closeUp()?.let { drawCloseUp(it, rim, placement) }
    }
}

/** A magnifier beside the rim, wherever there is room for it clear of the buttons and the help. */
private fun DrawScope.drawCloseUp(shot: CloseUp, rim: Rim, placement: Placement) {
    val radius = 74.dp.toPx()
    val reach = radius + 34.dp.toPx()
    val left = placement.x(rim.leftX)
    val right = placement.x(rim.rightX)
    val top = placement.y(minOf(rim.leftY, rim.rightY))
    val bottom = placement.y(maxOf(rim.leftY, rim.rightY))
    val free = Rect(8.dp.toPx(), 28.dp.toPx(), size.width - 8.dp.toPx(), size.height - 104.dp.toPx())
    val midY = ((top + bottom) / 2).coerceIn(free.top + radius, maxOf(free.top + radius, free.bottom - radius))
    val midX = ((left + right) / 2).coerceIn(free.left + radius, maxOf(free.left + radius, free.right - radius))
    val centre = listOf(
        Offset(midX, top - reach),
        Offset(left - reach, midY),
        Offset(right + reach, midY),
        Offset(midX, bottom + reach + 64.dp.toPx()),
    ).firstOrNull { it.x - radius >= free.left && it.x + radius <= free.right && it.y - radius >= free.top && it.y + radius <= free.bottom }
        // The rings are far apart and nothing fits outside them, so sit in the corner away from them.
        ?: Offset(if (midX > size.width / 2) free.left + radius else free.right - radius, free.bottom - radius)
    val image = shot.bitmap.asImageBitmap()
    val side = 2 * radius
    clipPath(Path().apply { addOval(Rect(centre, radius)) }) {
        drawImage(
            image,
            dstOffset = IntOffset((centre.x - radius).toInt(), (centre.y - radius).toInt()),
            dstSize = IntSize(side.toInt(), side.toInt()),
        )
        val spot = Offset(centre.x - radius + shot.x * side, centre.y - radius + shot.y * side)
        val arm = 16.dp.toPx()
        val line = 1.5.dp.toPx()
        for ((color, width) in listOf(Color.Black.copy(alpha = 0.5f) to line * 2.4f, EmberLight to line)) {
            drawLine(color, spot - Offset(arm, 0f), spot - Offset(4.dp.toPx(), 0f), width)
            drawLine(color, spot + Offset(4.dp.toPx(), 0f), spot + Offset(arm, 0f), width)
            drawLine(color, spot - Offset(0f, arm), spot - Offset(0f, 4.dp.toPx()), width)
            drawLine(color, spot + Offset(0f, 4.dp.toPx()), spot + Offset(0f, arm), width)
        }
    }
    drawCircle(Color.White, radius, centre, style = Stroke(2.5.dp.toPx()))
}

private fun DrawScope.handle(at: Offset) {
    val grip = at + Offset(0f, 64.dp.toPx())
    val shade = Color.Black.copy(alpha = 0.45f)
    drawLine(shade, at + Offset(0f, 9.dp.toPx()), grip, 5.dp.toPx())
    drawLine(Chalk, at + Offset(0f, 9.dp.toPx()), grip, 2.dp.toPx())
    drawCircle(shade, 10.dp.toPx(), at, style = Stroke(5.dp.toPx()))
    drawCircle(EmberLight, 9.dp.toPx(), at, style = Stroke(2.5.dp.toPx()))
    drawCircle(Color.White, 1.5.dp.toPx(), at)
    drawCircle(Ember, 16.dp.toPx(), grip)
    drawCircle(Color.White, 16.dp.toPx(), grip, style = Stroke(2.dp.toPx()))
}
