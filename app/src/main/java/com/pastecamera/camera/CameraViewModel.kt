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
import com.pastecamera.storage.JoinLayout
import com.pastecamera.storage.JoinRenderer
import com.pastecamera.storage.TemporaryImageStore
import com.pastecamera.ui.components.ToastAction
import com.pastecamera.ui.components.ToastMessage
import com.pastecamera.ui.components.ToastTone
import com.pastecamera.ui.theme.DesignMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    val toast: ToastMessage? = null,
    val showPreview: Boolean = false,
    val showDoodle: Boolean = false,
    val showJoin: Boolean = false,
    // Photos the Join screen shows first: this session's, newest first.
    val joinCandidates: List<Uri> = emptyList(),
    // Earlier photos still in the cache, behind Join's Load older button.
    val joinOlder: List<Uri> = emptyList(),
    val isJoining: Boolean = false,
)

class CameraViewModel(application: Application) : AndroidViewModel(application) {
    private val store = TemporaryImageStore(application)
    private val clipboard = ImageClipboard(application)
    private val saver = ImageSaver(application)
    val controller = CameraController(application)
    val zoomState: StateFlow<CameraZoomState> = controller.zoomState

    private var lastFile: File? = null

    // A session is one run of the camera screen: it starts when Pastecam opens and lasts while the app stays in
    // memory, including trips to another app to paste. Join shows this session's photos first. Screenshots taken
    // with the Quick Settings tile since the app was last left count as this session too.
    private val sessionStartedAt = System.currentTimeMillis().let { now ->
        minOf(now, store.outsideCapturesSince() ?: now)
    }
    private var toastCounter = 0L

    // A deleted capture waits here until its Undo toast times out.
    private var pendingDelete: Pair<File, Uri>? = null
    private var pendingDeleteJob: Job? = null
    private val _state = MutableStateFlow(CameraUiState())
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    init {
        store.finishInterruptedDelete()
        // Android may have closed the app since the last photo. It was copied when it was taken, so the clipboard is
        // left alone here.
        store.currentCapture()?.let { file ->
            lastFile = file
            _state.value = _state.value.copy(lastCapture = store.contentUri(file))
        }
        viewModelScope.launch { TemporaryImageStore.cleaned.collect { dropMissingPhotos() } }
    }

    private fun CameraUiState.withToast(
        text: String,
        tone: ToastTone = ToastTone.Positive,
        action: ToastAction? = null,
    ) = copy(toast = ToastMessage(text, tone, action, id = ++toastCounter))

    private fun CameraUiState.withCopyToast(text: String) =
        if (ImageClipboard.systemShowsCopyOverlay) copy(toast = null) else withToast(text)

    fun dismissToast() {
        _state.value = _state.value.copy(toast = null)
    }

    fun onToastAction(action: ToastAction) {
        when (action) {
            ToastAction.Undo -> undoDelete()
            ToastAction.Retry -> capture()
        }
    }

    fun capture() {
        if (_state.value.isCapturing) return
        val file = store.createCaptureFile()
        finishPendingDelete()
        _state.value = _state.value.copy(isCapturing = true, toast = null)
        controller.capture(
            file,
            onSuccess = {
                val uri = store.contentUri(file)
                clipboard.copy(uri)
                lastFile = file
                store.rememberCurrent(file)
                store.cleanup()
                _state.value = _state.value
                    .copy(lastCapture = uri, isCapturing = false)
                    .withCopyToast("Copied. Paste it anywhere")
            },
            onError = {
                file.delete()
                _state.value = _state.value
                    .copy(isCapturing = false)
                    .withToast("Couldn't take the photo", ToastTone.Negative, ToastAction.Retry)
            },
        )
    }

    /**
     * Picks up a screenshot taken with the Quick Settings tile while the app was away, so it shows as the latest
     * photo, ready to open, draw on or join. It is already on the clipboard, so nothing is copied here. Photos that
     * passed 24 hours are deleted first, in case Android held the cleanup alarm back.
     */
    fun onAppVisible() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.cleanup() }
            dropMissingPhotos()
            val since = withContext(Dispatchers.IO) { store.outsideCapturesSince() } ?: return@launch
            val current = withContext(Dispatchers.IO) { store.currentCapture() } ?: return@launch
            if (current.lastModified() < since || current == lastFile) return@launch
            if (current.name == pendingDelete?.first?.name) return@launch
            lastFile = current
            _state.value = _state.value.copy(lastCapture = store.contentUri(current))
        }
    }

    /** The app went out of view: from here on, tile screenshots are new outside captures. */
    fun onAppHidden() {
        store.clearOutsideCaptures()
    }

    /** Only an app in focus may look at the clipboard, so a copied photo that has expired is cleared from here. */
    fun onAppFocused() = clipboard.clearIfGone()

    /** Lets go of photos whose files are gone, closing whatever was showing them, so no screen is left without one. */
    private fun dropMissingPhotos() {
        clipboard.clearIfGone()
        val state = _state.value
        val file = lastFile
        if (file != null && !file.exists()) {
            lastFile = null
            _state.value = state
                .copy(
                    lastCapture = null,
                    showPreview = false,
                    showDoodle = false,
                    showJoin = false,
                    joinCandidates = emptyList(),
                    joinOlder = emptyList(),
                )
                .withToast("Photo deleted after 24 hours", ToastTone.Signal)
        } else if (state.showJoin) {
            _state.value = state.copy(
                joinCandidates = state.joinCandidates.filter(store::exists),
                joinOlder = state.joinOlder.filter(store::exists),
            )
        }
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

    fun setZoomRatio(ratio: Float) = controller.setZoomRatio(ratio)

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
                // Back to the sheet the editor was opened from, showing the drawn version.
                _state.value = _state.value
                    .copy(lastCapture = uri, showDoodle = false, showPreview = true)
                    .withCopyToast("Doodle copied")
            } else {
                destination.delete()
                _state.value = _state.value
                    .copy(showDoodle = false, showPreview = _state.value.lastCapture != null)
                    .withToast("Couldn't save the doodle", ToastTone.Negative)
            }
        }
    }

    fun openJoin() {
        val current = _state.value.lastCapture ?: return
        val pendingName = pendingDelete?.first?.name
        viewModelScope.launch {
            val (thisSession, older) = withContext(Dispatchers.IO) {
                store.recentCaptures()
                    .filter { it.name != pendingName }
                    .partition { it.lastModified() >= sessionStartedAt }
                    .let { (now, before) -> now.map(store::contentUri) to before.map(store::contentUri) }
            }
            // The photo the sheet was showing always leads the list, even if it's from an earlier session.
            _state.value = _state.value.copy(
                showPreview = false,
                showJoin = true,
                joinCandidates = listOf(current) + thisSession.filter { it != current },
                joinOlder = older.filter { it != current },
            )
        }
    }

    fun closeJoin() {
        _state.value = _state.value.copy(showJoin = false, joinCandidates = emptyList(), joinOlder = emptyList())
    }

    fun applyJoin(sources: List<Uri>, layout: JoinLayout) {
        if (sources.size < 2 || _state.value.isJoining) return
        val destination = store.createCaptureFile()
        _state.value = _state.value.copy(isJoining = true)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                JoinRenderer.renderToFile(getApplication(), sources, layout, destination)
            }
            if (result.isSuccess) {
                val uri = store.contentUri(destination)
                clipboard.copy(uri)
                lastFile = destination
                store.rememberCurrent(destination)
                store.cleanup()
                // Back to the sheet, showing the joined photo, which is now on the clipboard.
                _state.value = _state.value
                    .copy(
                        lastCapture = uri,
                        showJoin = false,
                        joinCandidates = emptyList(),
                        joinOlder = emptyList(),
                        isJoining = false,
                        showPreview = true,
                    )
                    .withCopyToast("Joined ${sources.size} photos and copied")
            } else {
                destination.delete()
                _state.value = _state.value
                    .copy(
                        isJoining = false,
                        showJoin = false,
                        joinCandidates = emptyList(),
                        joinOlder = emptyList(),
                        showPreview = _state.value.lastCapture != null,
                    )
                    .withToast("Couldn't join the photos", ToastTone.Negative)
            }
        }
    }

    fun copyAgain() {
        _state.value.lastCapture?.let {
            clipboard.copy(it)
            _state.value = _state.value.withCopyToast("Copied")
        }
    }

    fun save() {
        _state.value.lastCapture?.let { uri ->
            val saved = saver.saveToGallery(uri).isSuccess
            _state.value = if (saved) {
                _state.value.withToast("Saved to Pictures/pastecam")
            } else {
                _state.value.withToast("Couldn't save to the gallery", ToastTone.Negative)
            }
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

    /**
     * Removes the capture from view and from the clipboard right away, but keeps the file until the Undo toast
     * times out, so a mistaken tap costs nothing.
     */
    fun delete() {
        val file = lastFile ?: return
        val uri = _state.value.lastCapture ?: return
        finishPendingDelete()
        clipboard.clearIfOurs()
        pendingDelete = file to uri
        store.markDeleting(file)
        lastFile = null
        _state.value = _state.value
            .copy(lastCapture = null, showPreview = false, showDoodle = false, showJoin = false)
            .withToast("Photo deleted", ToastTone.Signal, ToastAction.Undo)
        pendingDeleteJob = viewModelScope.launch {
            delay(DesignMotion.ToastWithActionMs)
            finishPendingDelete()
        }
    }

    private fun undoDelete() {
        val (file, uri) = pendingDelete ?: return
        pendingDeleteJob?.cancel()
        pendingDelete = null
        if (!file.exists()) return
        lastFile = file
        store.rememberCurrent(file)
        clipboard.copy(uri)
        _state.value = _state.value.copy(lastCapture = uri).withToast("Photo restored and copied")
    }

    private fun finishPendingDelete() {
        pendingDeleteJob?.cancel()
        pendingDeleteJob = null
        pendingDelete?.let { (file, _) -> store.delete(file) }
        pendingDelete = null
    }

    override fun onCleared() {
        finishPendingDelete()
    }
}
