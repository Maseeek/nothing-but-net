package com.nothingbutnet.live.ui.live

/** Maps upright image pixels onto the screen. The camera fills the view, a clip fits inside it. */
data class Placement(val scale: Float, val offsetX: Float, val offsetY: Float) {
    fun x(imageX: Float) = imageX * scale + offsetX
    fun y(imageY: Float) = imageY * scale + offsetY
    fun imageX(x: Float) = (x - offsetX) / scale
    fun imageY(y: Float) = (y - offsetY) / scale

    companion object {
        fun of(imageW: Int, imageH: Int, viewW: Int, viewH: Int, fill: Boolean): Placement {
            if (imageW <= 0 || imageH <= 0 || viewW <= 0 || viewH <= 0) return Placement(1f, 0f, 0f)
            val sx = viewW.toFloat() / imageW
            val sy = viewH.toFloat() / imageH
            val s = if (fill) maxOf(sx, sy) else minOf(sx, sy)
            return Placement(s, (viewW - imageW * s) / 2, (viewH - imageH * s) / 2)
        }
    }
}
