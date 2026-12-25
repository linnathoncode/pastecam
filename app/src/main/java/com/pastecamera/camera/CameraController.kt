package com.pastecamera.camera

// Owns CameraX lifecycle binding, capture, capture rotation, flash, tap-to-focus, and continuous zoom state.

import android.content.Context
import android.view.OrientationEventListener
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import kotlin.math.pow

data class CameraZoomState(
    val zoomRatio: Float = 1f,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 4f,
)

// Preview and photo share the sensor's 4:3 frame, so the 3:4 viewfinder shows exactly what gets captured.
private val FourByThree = ResolutionSelector.Builder()
    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
    .build()

class CameraController(private val context: Context) {
    private val imageCapture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
        .setResolutionSelector(FourByThree)
        .build()

    // Requested at construction (activity onCreate) so CameraX enumerates cameras while Compose builds the UI,
    // instead of starting only once the PreviewView exists.
    private val providerFuture = ProcessCameraProvider.getInstance(context)

    private var camera: Camera? = null
    private var lifecycleOwner: LifecycleOwner? = null
    private var previewView: PreviewView? = null
    private var lensFacing = CameraSelector.LENS_FACING_BACK

    // The screen is locked to portrait, so the camera has to be told how the phone is held. Only the photo turns; the
    // viewfinder already moves with the phone.
    private var captureRotation = Surface.ROTATION_0
    private val orientationListener = object : OrientationEventListener(context) {
        override fun onOrientationChanged(orientation: Int) {
            captureRotation = captureRotation(captureRotation, orientation)
            imageCapture.targetRotation = captureRotation
        }
    }
    private val orientationObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) = orientationListener.enable()
        override fun onStop(owner: LifecycleOwner) = orientationListener.disable()
    }

    private val _zoomState = MutableStateFlow(CameraZoomState())
    val zoomState: StateFlow<CameraZoomState> = _zoomState.asStateFlow()

    private val zoomObserver = Observer<ZoomState> { state ->
        _zoomState.value = CameraZoomState(
            zoomRatio = state.zoomRatio,
            minZoomRatio = state.minZoomRatio,
            maxZoomRatio = state.maxZoomRatio,
        )
    }

    fun bind(owner: LifecycleOwner, previewView: PreviewView) {
        lifecycleOwner?.lifecycle?.removeObserver(orientationObserver)
        lifecycleOwner = owner
        owner.lifecycle.addObserver(orientationObserver)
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
        providerFuture.addListener({
            val provider = providerFuture.get()
            val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            if (!provider.hasCamera(selector)) {
                lensFacing = CameraSelector.LENS_FACING_BACK
            }
            camera?.cameraInfo?.zoomState?.removeObserver(zoomObserver)
            val preview = Preview.Builder().setResolutionSelector(FourByThree).build().also { it.surfaceProvider = view.surfaceProvider }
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

    /**
     * One-handed vertical drag: zoom moves in octaves (one octave = 2x), so every doubling costs the same drag
     * distance across the whole range instead of bunching the telephoto end into a few millimetres.
     */
    fun adjustZoomByOctaves(octaves: Float) {
        val current = camera?.cameraInfo?.zoomState?.value ?: return
        val targetRatio = (current.zoomRatio * 2f.pow(octaves)).coerceIn(
            current.minZoomRatio,
            current.maxZoomRatio,
        )
        camera?.cameraControl?.setZoomRatio(targetRatio)
    }
}
