package com.nothingbutnet.live.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The two ends of the rim, in upright image pixels. */
data class Rim(val leftX: Float, val leftY: Float, val rightX: Float, val rightY: Float)

data class EngineConfig(
    /** Ball radius divided by rim width. A full-size ball on a full-size rim is 0.264. */
    val ballToRim: Float = 0.264f,
    val hasNet: Boolean = true,
    /** How far below the rim the ball is released, in metres. */
    val releaseDropM: Float = 0.95f,
)

enum class ShotEvent { NONE, MAKE, MISS }
enum class Phase { IDLE, TRACKING, IN_FLIGHT, AT_RIM }

/** What the engine saw in one frame. Positions are upright image pixels. */
data class EngineFrame(
    val event: ShotEvent,
    val phase: Phase,
    val ballVisible: Boolean,
    val sceneChanged: Boolean,
    val ballX: Float,
    val ballY: Float,
    val ballR: Float,
    /** Predicted flight: x = ax + bx t, y = ay + by t + cy t², with t in seconds from now. */
    val arc: Arc?,
    val entryDeg: Float,
    val releaseDeg: Float,
    val confidence: Float,
    val stepMicros: Float,
)

data class Arc(val ax: Float, val bx: Float, val ay: Float, val by: Float, val cy: Float)

class Chroma(val u: ByteBuffer, val v: ByteBuffer, val rowStride: Int, val pixelStride: Int)

/** A view of one camera or video frame's luma plane, in sensor orientation. */
class LumaFrame(
    val buffer: ByteBuffer,
    val offset: Int,
    val width: Int,
    val height: Int,
    val rowStride: Int,
    val pixelStride: Int,
    val rotation: Int,
    val timestampNs: Long,
    /** Only needed to draw the magnifier while aiming. */
    val chroma: Chroma? = null,
) {
    val uprightWidth get() = if (rotation % 180 == 0) width else height
    val uprightHeight get() = if (rotation % 180 == 0) height else width
}

/**
 * Kotlin handle on the native engine in mobile-live/engine. Frames come in on the capture thread and
 * the rim can be moved from the UI thread, so every call is serialised.
 */
class ShotEngine(rim: Rim, config: EngineConfig = EngineConfig()) : AutoCloseable {
    private var handle = nativeCreate(
        rim.leftX, rim.leftY, rim.rightX, rim.rightY,
        config.ballToRim, config.hasNet, config.releaseDropM,
    )
    private val out: ByteBuffer = ByteBuffer.allocateDirect(RESULT_BYTES).order(ByteOrder.nativeOrder())

    @Synchronized
    fun step(f: LumaFrame): EngineFrame? {
        if (handle == 0L) return null
        val ok = nativeStep(
            handle, f.buffer, f.offset, f.width, f.height, f.rowStride, f.pixelStride,
            f.rotation, f.timestampNs, out,
        )
        if (!ok) return null
        return EngineFrame(
            event = ShotEvent.entries[out.getInt(0)],
            phase = Phase.entries[out.getInt(4)],
            ballVisible = out.getInt(8) != 0,
            sceneChanged = out.getInt(12) != 0,
            ballX = out.getFloat(16),
            ballY = out.getFloat(20),
            ballR = out.getFloat(24),
            arc = if (out.getInt(28) == 0) null else Arc(
                out.getFloat(32), out.getFloat(36), out.getFloat(40), out.getFloat(44), out.getFloat(48),
            ),
            entryDeg = out.getFloat(52),
            releaseDeg = out.getFloat(56),
            confidence = out.getFloat(60),
            stepMicros = out.getFloat(72),
        )
    }

    /** Moves the rim and relearns the background. */
    @Synchronized
    fun setRim(rim: Rim) {
        if (handle != 0L) nativeSetRim(handle, rim.leftX, rim.leftY, rim.rightX, rim.rightY)
    }

    @Synchronized
    override fun close() {
        if (handle != 0L) nativeDestroy(handle)
        handle = 0
    }

    companion object {
        private const val RESULT_BYTES = 76

        init {
            System.loadLibrary("nbn")
        }

        /** Converts a YUV image to upright RGBA, scaled to outW x outH. */
        fun toRgba(
            y: ByteBuffer, yOffset: Int, yRow: Int, yPixel: Int,
            u: ByteBuffer, v: ByteBuffer, uvOffset: Int, uvRow: Int, uvPixel: Int,
            width: Int, height: Int, rotation: Int, out: ByteBuffer, outW: Int, outH: Int,
        ) = nativeToRgba(y, yOffset, yRow, yPixel, u, v, uvOffset, uvRow, uvPixel, width, height, rotation, out, outW, outH)

        @JvmStatic
        private external fun nativeCreate(
            lx: Float, ly: Float, rx: Float, ry: Float, ballToRim: Float, hasNet: Boolean, releaseDropM: Float,
        ): Long

        @JvmStatic
        private external fun nativeDestroy(handle: Long)

        @JvmStatic
        private external fun nativeSetRim(handle: Long, lx: Float, ly: Float, rx: Float, ry: Float)

        @JvmStatic
        private external fun nativeStep(
            handle: Long, luma: ByteBuffer, offset: Int, width: Int, height: Int,
            rowStride: Int, pixelStride: Int, rotation: Int, tNs: Long, out: ByteBuffer,
        ): Boolean

        @JvmStatic
        private external fun nativeToRgba(
            y: ByteBuffer, yOffset: Int, yRow: Int, yPixel: Int,
            u: ByteBuffer, v: ByteBuffer, uvOffset: Int, uvRow: Int, uvPixel: Int,
            width: Int, height: Int, rotation: Int, out: ByteBuffer, outW: Int, outH: Int,
        )
    }
}
