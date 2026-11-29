package com.pastecamera.camera

// Connects camera controls, clipboard copy, temporary storage, and UI state.

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.camera.core.ImageCapture
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pastecamera.clipboard.ImageClipboard
import com.pastecamera.storage.DoodleRenderer
import com.pastecamera.storage.DoodleStroke
import com.pastecamera.storage.ImageSaver
import com.pastecamera.storage.TemporaryImageStore
import com.pastecamera.ui.components.ToastTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class CameraUiState(
    val lastCapture: Uri? = null,
    val isCapturing: Boolean = false,
    val flashMode: Int = ImageCapture.FLASH_MODE_OFF,
    val isFrontCamera: Boolean = false,
    val message: String? = null,
    val messageTone: ToastTone = ToastTone.Positive,
    // Bumped on every message so repeating the same text still shows a toast.
    val messageId: Long = 0,
    val showPreview: Boolean = false,
    val showDoodle: Boolean = false,
)

class CameraViewModel(application: Application) : AndroidViewModel(application) {
    private val store = TemporaryImageStore(application)
    private val clipboard = ImageClipboard(application)
    private val saver = ImageSaver(application)
    val controller = CameraController(application)
    val zoomState: StateFlow<CameraZoomState> = controller.zoomState

    private var lastFile: File? = null
    private val _state = MutableStateFlow(CameraUiState())
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    init {
        store.cleanup()
    }

    private fun CameraUiState.withMessage(text: String?, tone: ToastTone = ToastTone.Positive) =
        copy(message = text, messageTone = tone, messageId = messageId + 1)

    fun capture() {
        if (_state.value.isCapturing) return
        val file = store.createCaptureFile()
        _state.value = _state.value.copy(isCapturing = true).withMessage(null)
        controller.capture(
            file,
            onSuccess = {
                val uri = store.contentUri(file)
                clipboard.copy(uri)
                lastFile = file
                store.rememberCurrent(file)
                store.cleanup()
                _state.value = _state.value.copy(lastCapture = uri, isCapturing = false)
            },
            onError = { error ->
                file.delete()
                _state.value = _state.value
                    .copy(isCapturing = false)
                    .withMessage(error.message ?: "Could not take photo", ToastTone.Negative)
            },
        )
    }

    fun cycleFlash() {
        val next = if (_state.value.flashMode == ImageCapture.FLASH_MODE_ON) {
            ImageCapture.FLASH_MODE_OFF
        } else {
            ImageCapture.FLASH_MODE_ON
        }
        controller.setFlash(next)
        _state.value = _state.value.copy(flashMode = next)
    }

    fun flipCamera() {
        controller.toggleCamera()
        _state.value = _state.value.copy(isFrontCamera = !_state.value.isFrontCamera)
    }

    fun setLinearZoom(linearZoom: Float) = controller.setLinearZoom(linearZoom)
    fun setZoomRatio(ratio: Float) = controller.setZoomRatio(ratio)
    fun toggleQuickZoom() = controller.toggleQuickZoom()

    fun openPreview() {
        if (_state.value.lastCapture != null) _state.value = _state.value.copy(showPreview = true)
    }

    fun closePreview() {
        _state.value = _state.value.copy(showPreview = false)
    }

    fun openDoodle() {
        if (_state.value.lastCapture != null) {
            _state.value = _state.value.copy(showPreview = false, showDoodle = true)
        }
    }

    fun closeDoodle() {
        _state.value = _state.value.copy(showDoodle = false)
    }

    fun applyDoodle(strokes: List<DoodleStroke>) {
        val sourceUri = _state.value.lastCapture ?: return
        val destination = store.createCaptureFile()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                DoodleRenderer.renderToFile(getApplication(), sourceUri, strokes, destination)
            }
            if (result.isSuccess) {
                val uri = store.contentUri(destination)
                clipboard.copy(uri)
                lastFile = destination
                store.rememberCurrent(destination)
                store.cleanup()
                _state.value = _state.value.copy(
                    lastCapture = uri,
                    showDoodle = false,
                )
            } else {
                destination.delete()
                _state.value = _state.value
                    .copy(showDoodle = false)
                    .withMessage("Could not save doodle", ToastTone.Negative)
            }
        }
    }

    fun copyAgain() {
        _state.value.lastCapture?.let {
            clipboard.copy(it)
            _state.value = _state.value.withMessage("Copied", ToastTone.Positive)
        }
    }

    fun save() {
        _state.value.lastCapture?.let { uri ->
            val saved = saver.saveToGallery(uri).isSuccess
            _state.value = _state.value.withMessage(
                text = if (saved) "Saved to gallery" else "Could not save image",
                tone = if (saved) ToastTone.Positive else ToastTone.Negative,
            )
        }
    }

    fun share() {
        _state.value.lastCapture?.let { uri ->
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            getApplication<Application>().startActivity(
                Intent.createChooser(intent, "Share image").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun delete() {
        lastFile?.let(store::delete)
        lastFile = null
        _state.value = CameraUiState(messageId = _state.value.messageId)
            .withMessage("Temporary image deleted", ToastTone.Signal)
    }
}
