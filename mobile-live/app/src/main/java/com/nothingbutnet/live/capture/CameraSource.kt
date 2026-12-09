package com.nothingbutnet.live.capture

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CaptureRequest
import android.os.Process
import android.util.Range
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import com.nothingbutnet.live.engine.Chroma
import com.nothingbutnet.live.engine.LumaFrame
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * The back or front camera. The preview goes straight to the screen, and the luma plane of every
 * analysis frame goes to [onFrame] without being copied.
 *
 * Analysis frames from the front camera are not mirrored, but its preview is, like a mirror. Anything
 * drawn over the preview in image coordinates has to be flipped to match.
 */
class CameraSource(private val context: Context, private val onFrame: (LumaFrame) -> Unit) : AutoCloseable {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
            task.run()
        }, "nbn-frames")
    }
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var preview: Preview? = null
    private var camera: Camera? = null
    private var view: PreviewView? = null
    private var rotation = 0

    @OptIn(ExperimentalCamera2Interop::class)
    @SuppressLint("UnsafeOptInUsageError")
    suspend fun start(owner: LifecycleOwner, view: PreviewView, front: Boolean) {
        val provider = ProcessCameraProvider.awaitInstance(context)
        this.provider = provider
        this.view = view
        val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        if (!provider.hasCamera(selector)) throw IllegalStateException("This phone has no ${if (front) "front" else "back"} camera.")

        // 60 fps when the camera can hold it: twice the points on every arc, half the motion blur.
        val ranges = provider.getCameraInfo(selector).supportedFrameRateRanges
        val fps = ranges.firstOrNull { it.lower == 60 && it.upper == 60 } ?: ranges.firstOrNull { it.lower == 30 && it.upper == 30 }

        fun resolution(size: Size) = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy(AspectRatio.RATIO_16_9, AspectRatioStrategy.FALLBACK_RULE_AUTO))
            .setResolutionStrategy(ResolutionStrategy(size, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
            .build()

        val previewBuilder = Preview.Builder()
            .setResolutionSelector(resolution(Size(1280, 720)))
            .setTargetRotation(rotation)
        val analysisBuilder = ImageAnalysis.Builder()
            .setResolutionSelector(resolution(Size(1280, 720)))
            .setTargetRotation(rotation)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setImageQueueDepth(3)
        if (fps != null) {
            Camera2Interop.Extender(previewBuilder)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(fps.lower, fps.upper))
        }
        val preview = previewBuilder.build().also { it.surfaceProvider = view.surfaceProvider }
        val analysis = analysisBuilder.build().also { it.setAnalyzer(executor, ::deliver) }
        provider.unbindAll()
        camera = provider.bindToLifecycle(owner, selector, preview, analysis)
        this.preview = preview
        this.analysis = analysis
        setRotation(rotation)
    }

    private fun deliver(image: ImageProxy) {
        image.use {
            val (plane, u, v) = it.planes
            onFrame(
                LumaFrame(
                    buffer = plane.buffer,
                    offset = 0,
                    width = it.width,
                    height = it.height,
                    rowStride = plane.rowStride,
                    pixelStride = plane.pixelStride,
                    rotation = it.imageInfo.rotationDegrees,
                    timestampNs = it.imageInfo.timestamp,
                    chroma = Chroma(u.buffer, v.buffer, u.rowStride, u.pixelStride),
                ),
            )
        }
    }

    /** Safe to call before the camera has started: opening it can take a second or more. */
    fun setRotation(rotation: Int) {
        this.rotation = rotation
        analysis?.targetRotation = rotation
        preview?.targetRotation = rotation
    }

    /** Focuses on the rim, then freezes exposure and white balance so the background holds still. */
    @OptIn(ExperimentalCamera2Interop::class)
    @SuppressLint("UnsafeOptInUsageError")
    fun lockOn(viewX: Float, viewY: Float) {
        val camera = camera ?: return
        view?.let {
            val point = it.meteringPointFactory.createPoint(viewX, viewY)
            camera.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).disableAutoCancel().build())
        }
        setAutoLock(true)
    }

    fun unlock() {
        camera?.cameraControl?.cancelFocusAndMetering()
        setAutoLock(false)
    }

    @OptIn(ExperimentalCamera2Interop::class)
    @SuppressLint("UnsafeOptInUsageError")
    private fun setAutoLock(locked: Boolean) {
        val control = camera?.cameraControl ?: return
        Camera2CameraControl.from(control).captureRequestOptions = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, locked)
            .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, locked)
            .build()
    }

    override fun close() {
        analysis?.clearAnalyzer()
        provider?.unbindAll()
        executor.shutdown()
    }
}
