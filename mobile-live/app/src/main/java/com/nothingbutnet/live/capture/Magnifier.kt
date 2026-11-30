package com.nothingbutnet.live.capture

import android.graphics.Bitmap
import com.nothingbutnet.live.engine.LumaFrame
import com.nothingbutnet.live.engine.ShotEngine
import java.nio.ByteBuffer

/** A close-up of one spot in a frame. [x] and [y] are where that spot sits inside the bitmap, 0..1. */
class CloseUp(val bitmap: Bitmap, val x: Float, val y: Float)

/** Cuts a small square out of a camera frame, upright and in colour. */
class Magnifier {
    private val bitmaps = arrayOfNulls<Bitmap>(2)
    private var pixels: ByteBuffer? = null
    private var turn = 0

    fun cut(f: LumaFrame, uprightX: Float, uprightY: Float): CloseUp? {
        val chroma = f.chroma ?: return null
        val side = (minOf(f.width, f.height) / 9) and 1.inv()
        if (side < 8) return null
        val left = (uprightX.toInt() - side / 2).coerceIn(0, f.uprightWidth - side)
        val top = (uprightY.toInt() - side / 2).coerceIn(0, f.uprightHeight - side)
        // The same square in sensor orientation, on even pixels so the half-size chroma lines up.
        val (bx, by) = when (f.rotation) {
            90 -> top to f.height - left - side
            180 -> f.width - left - side to f.height - top - side
            270 -> f.width - top - side to left
            else -> left to top
        }.let { (a, b) -> (a.coerceAtLeast(0) and 1.inv()) to (b.coerceAtLeast(0) and 1.inv()) }
        val buffer = pixels?.takeIf { it.capacity() == side * side * 4 }
            ?: ByteBuffer.allocateDirect(side * side * 4).also { pixels = it }
        ShotEngine.toRgba(
            f.buffer, f.offset + by * f.rowStride + bx * f.pixelStride, f.rowStride, f.pixelStride,
            chroma.u, chroma.v, by / 2 * chroma.rowStride + bx / 2 * chroma.pixelStride, chroma.rowStride, chroma.pixelStride,
            side, side, f.rotation, buffer, side, side,
        )
        turn = 1 - turn
        val bitmap = bitmaps[turn]?.takeIf { it.width == side }
            ?: Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { bitmaps[turn] = it }
        buffer.rewind()
        bitmap.copyPixelsFromBuffer(buffer)
        return CloseUp(bitmap, (uprightX - left) / side, (uprightY - top) / side)
    }

    /** The same for the still first frame of a clip. [scale] is bitmap pixels per image pixel. */
    fun cut(still: Bitmap, scale: Float, imageX: Float, imageY: Float): CloseUp? {
        val side = minOf(still.width, still.height) / 9
        if (side < 8) return null
        val x = imageX * scale
        val y = imageY * scale
        val left = (x.toInt() - side / 2).coerceIn(0, still.width - side)
        val top = (y.toInt() - side / 2).coerceIn(0, still.height - side)
        return CloseUp(Bitmap.createBitmap(still, left, top, side, side), (x - left) / side, (y - top) / side)
    }
}
