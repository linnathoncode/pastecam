package com.pastecamera.screenshot

// Takes one screenshot with MediaProjection, keeps it in Pastecam's private cache like a camera capture and copies
// it to the clipboard. Nothing is written to the gallery or shared storage.

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.pastecamera.R
import com.pastecamera.clipboard.ImageClipboard
import com.pastecamera.storage.TemporaryImageStore

class ScreenshotService : Service() {
    private var thread: HandlerThread? = null
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var latest: Image? = null
    private var settled = false
    @Volatile private var busy = false
    private var startedAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android requires a media projection service to be in the foreground before it gets the projection.
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )
        // One capture at a time; consent for a second tap that lands mid-capture is simply dropped.
        if (busy || intent == null) {
            if (!busy) finish()
            return START_NOT_STICKY
        }
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val data = consentData(intent)
        val width = intent.getIntExtra(EXTRA_WIDTH, 0)
        val height = intent.getIntExtra(EXTRA_HEIGHT, 0)
        val dpi = intent.getIntExtra(EXTRA_DPI, 0)
        if (resultCode != Activity.RESULT_OK || data == null || width <= 0 || height <= 0 || dpi <= 0) {
            fail()
            return START_NOT_STICKY
        }
        busy = true
        startedAt = System.currentTimeMillis()
        val worker = HandlerThread("pastecam-screenshot").also { it.start() }
        thread = worker
        val workerHandler = Handler(worker.looper)
        // Everything from here runs on one background thread, so capture state is never shared across threads.
        workerHandler.post { beginCapture(resultCode, data, ScreenSize(width, height, dpi), workerHandler) }
        return START_NOT_STICKY
    }

    private fun beginCapture(resultCode: Int, data: Intent, size: ScreenSize, workerHandler: Handler) {
        val manager = getSystemService(MediaProjectionManager::class.java)
        val granted = runCatching { manager.getMediaProjection(resultCode, data) }.getOrNull()
        if (granted == null) {
            fail()
            return
        }
        projection = granted
        // Android 14 requires a callback before the virtual display exists; it also tells us if the user or
        // system stops the projection early.
        granted.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    if (busy) workerHandler.post { fail() }
                }
            },
            workerHandler,
        )

        val imageReader = ImageReader.newInstance(size.width, size.height, PixelFormat.RGBA_8888, MAX_IMAGES)
        reader = imageReader
        imageReader.setOnImageAvailableListener({ source ->
            val image = runCatching { source.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            latest?.close()
            latest = image
            if (settled) takeLatest()
        }, workerHandler)
        display = runCatching {
            granted.createVirtualDisplay(
                "pastecam-screenshot",
                size.width,
                size.height,
                size.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader.surface,
                null,
                workerHandler,
            )
        }.getOrNull()
        if (display == null) {
            fail()
            return
        }
        // Frames from the first moments can still show the consent prompt fading out. Keep only the newest frame
        // and take it once the screen has had time to settle: a still screen sends no new frames, so the last
        // one received is what's on screen now.
        workerHandler.postDelayed({
            settled = true
            if (latest != null) takeLatest()
        }, SETTLE_MS)
        workerHandler.postDelayed({ if (busy) fail() }, TIMEOUT_MS)
    }

    private fun takeLatest() {
        if (!busy) return
        val image = latest ?: return
        latest = null
        busy = false
        val bitmap = runCatching { image.toBitmap() }
        image.close()
        releaseProjection()
        val result = bitmap.mapCatching { store(it) }
        val thumbnail = if (result.isSuccess) bitmap.getOrNull()?.let { thumbnailOf(it) } else null
        bitmap.getOrNull()?.recycle()
        ScreenshotResults.deliver(
            this,
            if (result.isSuccess) ScreenshotResult.Copied(thumbnail) else ScreenshotResult.Failed,
        )
        finish()
    }

    private fun store(bitmap: Bitmap) {
        val store = TemporaryImageStore(this)
        val file = store.createCaptureFile()
        try {
            file.outputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) { "JPEG encode failed" }
            }
        } catch (error: Throwable) {
            file.delete()
            throw error
        }
        val uri = store.contentUri(file)
        ImageClipboard(this).copy(uri)
        store.rememberCurrent(file)
        store.markOutsideCapture(startedAt)
        store.cleanup()
    }

    private fun fail() {
        busy = false
        releaseProjection()
        ScreenshotResults.deliver(this, ScreenshotResult.Failed)
        finish()
    }

    /** A small copy for the indicator; the full screenshot stays only in the file. */
    private fun thumbnailOf(bitmap: Bitmap): Bitmap? = runCatching {
        val scale = THUMBNAIL_HEIGHT.toFloat() / bitmap.height
        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, width, THUMBNAIL_HEIGHT, true)
        // createScaledBitmap hands back the same bitmap when no scaling is needed, and that one gets recycled.
        if (scaled === bitmap) bitmap.copy(Bitmap.Config.ARGB_8888, false) else scaled
    }.getOrNull()

    private fun releaseProjection() {
        latest?.close()
        latest = null
        display?.release()
        display = null
        reader?.close()
        reader = null
        projection?.stop()
        projection = null
    }

    private fun finish() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        busy = false
        releaseProjection()
        thread?.quitSafely()
        thread = null
        super.onDestroy()
    }

    private fun notification(): Notification {
        // Lowest importance: no status bar icon that could end up in the screenshot.
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Screenshots", NotificationManager.IMPORTANCE_MIN),
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_screenshot)
            .setContentTitle("Taking a screenshot")
            .setOngoing(true)
            .build()
    }

    private fun consentData(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_DATA)
        }

    companion object {
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_DATA = "data"
        private const val EXTRA_WIDTH = "width"
        private const val EXTRA_HEIGHT = "height"
        private const val EXTRA_DPI = "dpi"
        private const val CHANNEL_ID = "screenshot"
        private const val NOTIFICATION_ID = 41
        private const val MAX_IMAGES = 3
        private const val SETTLE_MS = 450L
        private const val TIMEOUT_MS = 5_000L
        private const val JPEG_QUALITY = 95
        private const val THUMBNAIL_HEIGHT = 240

        fun start(context: Context, resultCode: Int, data: Intent, size: ScreenSize) {
            val intent = Intent(context, ScreenshotService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
                .putExtra(EXTRA_WIDTH, size.width)
                .putExtra(EXTRA_HEIGHT, size.height)
                .putExtra(EXTRA_DPI, size.densityDpi)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}

/** RGBA frame to a bitmap, dropping the row padding some devices add. */
private fun Image.toBitmap(): Bitmap {
    val plane = planes[0]
    val pixelStride = plane.pixelStride
    val rowPadding = plane.rowStride - pixelStride * width
    val padded = Bitmap.createBitmap(width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888)
    padded.copyPixelsFromBuffer(plane.buffer)
    if (padded.width == width) return padded
    return Bitmap.createBitmap(padded, 0, 0, width, height).also { padded.recycle() }
}
