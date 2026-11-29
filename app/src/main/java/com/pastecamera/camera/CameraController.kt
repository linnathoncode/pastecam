package com.pastecamera.camera

// Owns CameraX lifecycle binding, capture, flash, tap-to-focus, and continuous zoom state.

import android.content.Context
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.ZoomState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class CameraZoomState(
    val zoomRatio: Float = 1f,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 4f,
    val linearZoom: Float = 0f,
)

class CameraController(private val context: Context) {
    private val imageCapture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
        .build()

    private var camera: Camera? = null
    private var lifecycleOwner: LifecycleOwner? = null
    private var previewView: PreviewView? = null
    private var lensFacing = CameraSelector.LENS_FACING_BACK

    private val _zoomState = MutableStateFlow(CameraZoomState())
    val zoomState: StateFlow<CameraZoomState> = _zoomState.asStateFlow()

    private val zoomObserver = Observer<ZoomState> { state ->
        _zoomState.value = CameraZoomState(
            zoomRatio = state.zoomRatio,
            minZoomRatio = state.minZoomRatio,
            maxZoomRatio = state.maxZoomRatio,
            linearZoom = state.linearZoom,
        )
    }

    fun bind(owner: LifecycleOwner, previewView: PreviewView) {
        lifecycleOwner = owner
        this.previewView = previewView
        bindCamera()
    }

    fun toggleCamera() {
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        bindCamera()
    }

    private fun bindCamera() {
        val owner = lifecycleOwner ?: return
        val view = previewView ?: return
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            if (!provider.hasCamera(selector)) {
                lensFacing = CameraSelector.LENS_FACING_BACK
            }
            camera?.cameraInfo?.zoomState?.removeObserver(zoomObserver)
            val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
            provider.unbindAll()
            val bound = provider.bindToLifecycle(
                owner,
                CameraSelector.Builder().requireLensFacing(lensFacing).build(),
                preview,
                imageCapture,
            )
            camera = bound
            bound.cameraInfo.zoomState.observe(owner, zoomObserver)
        }, ContextCompat.getMainExecutor(context))
    }

    fun capture(file: File, onSuccess: () -> Unit, onError: (Throwable) -> Unit) {
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) = onSuccess()
                override fun onError(exception: ImageCaptureException) = onError(exception)
            },
        )
    }

    fun setFlash(mode: Int) {
        imageCapture.flashMode = mode
    }

    fun focusAndMeter(x: Float, y: Float, previewView: PreviewView) {
        val point = previewView.meteringPointFactory.createPoint(x, y)
        camera?.cameraControl?.startFocusAndMetering(
            FocusMeteringAction.Builder(point).build(),
        )
    }

    fun setLinearZoom(linearZoom: Float) {
        camera?.cameraControl?.setLinearZoom(linearZoom.coerceIn(0f, 1f))
    }

    fun setZoomRatio(ratio: Float) {
        val current = camera?.cameraInfo?.zoomState?.value ?: return
        camera?.cameraControl?.setZoomRatio(
            ratio.coerceIn(current.minZoomRatio, current.maxZoomRatio),
        )
    }

    /** Scales the optical/digital zoom ratio smoothly during a two-finger pinch gesture. */
    fun adjustZoomByScale(scaleFactor: Float) {
        val current = camera?.cameraInfo?.zoomState?.value ?: return
        val targetRatio = (current.zoomRatio * scaleFactor).coerceIn(
            current.minZoomRatio,
            current.maxZoomRatio,
        )
        camera?.cameraControl?.setZoomRatio(targetRatio)
    }

    /** Adjusts linear zoom smoothly during a one-handed vertical drag gesture. */
    fun adjustZoomByLinearDelta(delta: Float) {
        val current = camera?.cameraInfo?.zoomState?.value ?: return
        val targetLinear = (current.linearZoom + delta).coerceIn(0f, 1f)
        camera?.cameraControl?.setLinearZoom(targetLinear)
    }

    /** Double-tap quick toggle between 1.0x and 2.0x (clamped to device max). */
    fun toggleQuickZoom() {
        val current = camera?.cameraInfo?.zoomState?.value ?: return
        val target = if (current.zoomRatio >= 1.5f) {
            1f.coerceIn(current.minZoomRatio, current.maxZoomRatio)
        } else {
            2f.coerceAtMost(current.maxZoomRatio)
        }
        camera?.cameraControl?.setZoomRatio(target)
    }
}
