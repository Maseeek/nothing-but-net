package com.nothingbutnet.live.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.nothingbutnet.live.engine.LumaFrame
import com.nothingbutnet.live.engine.ShotEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.max

/**
 * A video file, decoded on the phone. Nothing is uploaded and no frame is skipped. The decoder's own
 * buffers go straight to the engine.
 */
class ClipSource(private val context: Context, private val uri: Uri) {

    class Poster(val bitmap: Bitmap, val width: Int, val height: Int, val durationMs: Long)

    /** First frame, upright. [Poster.width] and [Poster.height] are the full video size. */
    suspend fun poster(): Poster = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            fun number(key: Int) = retriever.extractMetadata(key)?.toIntOrNull() ?: 0
            val w = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val h = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val turned = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0
            val width = if (turned) h else w
            val height = if (turned) w else h
            if (width <= 0 || height <= 0) throw IOException("This file has no video in it.")
            val scale = minOf(1f, 1280f / max(width, height))
            val frame = retriever.getScaledFrameAtTime(
                0, MediaMetadataRetriever.OPTION_CLOSEST, (width * scale).toInt(), (height * scale).toInt(),
            ) ?: throw IOException("Could not read the first frame.")
            Poster(frame, width, height, number(MediaMetadataRetriever.METADATA_KEY_DURATION).toLong())
        } catch (e: RuntimeException) {
            throw IOException("This video could not be opened.", e)
        } finally {
            retriever.release()
        }
    }

    /**
     * Decodes every frame. [onFrame] runs before the next frame is decoded. [onPicture] gets a small
     * upright picture about 30 times a second. With [realTime] the clip plays at normal speed,
     * otherwise as fast as the decoder goes.
     */
    suspend fun play(
        realTime: Boolean,
        onFrame: (LumaFrame, progress: Float) -> Unit,
        onPicture: (Bitmap) -> Unit,
    ) = withContext(Dispatchers.Default) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: throw IOException("This file has no video in it.")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            val pictures = Pictures()
            var fed = false
            var startedNs = 0L
            var lastPictureNs = 0L
            var lastPts = Long.MIN_VALUE
            while (true) {
                currentCoroutineContext().ensureActive()
                if (!fed) {
                    val i = codec.dequeueInputBuffer(0)
                    if (i >= 0) {
                        val size = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            fed = true
                        } else {
                            codec.queueInputBuffer(i, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 5_000)
                if (o < 0) continue
                val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                val image = if (info.size > 0) codec.getOutputImage(o) else null
                if (image != null && info.presentationTimeUs > lastPts) {
                    lastPts = info.presentationTimeUs
                    val now = System.nanoTime()
                    if (startedNs == 0L) startedNs = now
                    if (realTime) {
                        val waitNs = startedNs + info.presentationTimeUs * 1000 - now
                        if (waitNs > 1_000_000) kotlinx.coroutines.delay(waitNs / 1_000_000)
                    }
                    val progress = if (duration > 0) (info.presentationTimeUs.toFloat() / duration).coerceIn(0f, 1f) else 0f
                    onFrame(image.luma(rotation, info.presentationTimeUs * 1000), progress)
                    if (System.nanoTime() - lastPictureNs > 30_000_000) {
                        lastPictureNs = System.nanoTime()
                        pictures.from(image, rotation)?.let(onPicture)
                    }
                }
                image?.close()
                codec.releaseOutputBuffer(o, false)
                if (end) break
            }
        } catch (e: RuntimeException) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw IOException("This video could not be decoded.", e)
        } finally {
            codec?.runCatching { stop() }
            codec?.release()
            extractor.release()
        }
    }

    private fun Image.luma(rotation: Int, tNs: Long): LumaFrame {
        val plane = planes[0]
        val crop = cropRect
        // 10-bit (HDR) video keeps the useful 8 bits in the high byte of each sample.
        val highByte = if (format == ImageFormat.YCBCR_P010) 1 else 0
        return LumaFrame(
            buffer = plane.buffer,
            offset = crop.top * plane.rowStride + crop.left * plane.pixelStride + highByte,
            width = crop.width(),
            height = crop.height(),
            rowStride = plane.rowStride,
            pixelStride = plane.pixelStride,
            rotation = rotation,
            timestampNs = tNs + 1,
        )
    }

    /** Two bitmaps used in turn, so the one on screen is never the one being written. */
    private class Pictures {
        private val bitmaps = arrayOfNulls<Bitmap>(2)
        private var pixels: ByteBuffer? = null
        private var turn = 0

        fun from(image: Image, rotation: Int): Bitmap? {
            val crop = image.cropRect
            val w = if (rotation % 180 == 0) crop.width() else crop.height()
            val h = if (rotation % 180 == 0) crop.height() else crop.width()
            val scale = minOf(1f, 960f / max(w, h))
            val outW = (w * scale).toInt()
            val outH = (h * scale).toInt()
            val buffer = pixels?.takeIf { it.capacity() == outW * outH * 4 }
                ?: ByteBuffer.allocateDirect(outW * outH * 4).also { pixels = it }
            val (y, u, v) = image.planes
            val wide = if (image.format == ImageFormat.YCBCR_P010) 1 else 0
            ShotEngine.toRgba(
                y.buffer, crop.top * y.rowStride + crop.left * y.pixelStride + wide, y.rowStride, y.pixelStride,
                u.buffer, v.buffer, crop.top / 2 * u.rowStride + crop.left / 2 * u.pixelStride + wide, u.rowStride, u.pixelStride,
                crop.width(), crop.height(), rotation, buffer, outW, outH,
            )
            turn = 1 - turn
            val bitmap = bitmaps[turn]?.takeIf { it.width == outW && it.height == outH }
                ?: Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).also { bitmaps[turn] = it }
            buffer.rewind()
            bitmap.copyPixelsFromBuffer(buffer)
            return bitmap
        }
    }
}
