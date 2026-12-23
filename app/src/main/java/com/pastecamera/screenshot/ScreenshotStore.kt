package com.pastecamera.screenshot

// What happens to a screenshot once it's a bitmap, whichever way it was captured: it is kept in Pastecam's private
// cache like a camera capture and copied to the clipboard. Nothing is written to the gallery or shared storage.

import android.content.Context
import android.graphics.Bitmap
import com.pastecamera.clipboard.ImageClipboard
import com.pastecamera.storage.TemporaryImageStore

object ScreenshotStore {
    private const val JPEG_QUALITY = 95
    private const val THUMBNAIL_HEIGHT = 240

    // The status bar and navigation bar stay visible over a protected app, so only the part between them is checked.
    private const val CHECKED_FROM = 0.15f
    private const val CHECKED_TO = 0.85f

    /**
     * Saves and copies [bitmap], which must not be a hardware bitmap. Run it off the main thread. [startedAt] is when
     * the capture began. The bitmap stays the caller's to recycle.
     */
    fun keep(context: Context, bitmap: Bitmap, startedAt: Long): ScreenshotResult {
        // Android doesn't report protected apps (banking, private browser tabs) as an error for a whole-screen capture.
        // It paints them black, and a black picture isn't worth replacing what's on the clipboard.
        if (runCatching { isBlack(bitmap) }.getOrDefault(false)) return ScreenshotResult.Protected
        return runCatching { store(context, bitmap, startedAt) }.fold(
            onSuccess = { ScreenshotResult.Copied(thumbnailOf(bitmap)) },
            onFailure = { ScreenshotResult.Failed },
        )
    }

    private fun store(context: Context, bitmap: Bitmap, startedAt: Long) {
        val store = TemporaryImageStore(context)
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
        ImageClipboard(context).copy(uri)
        store.rememberCurrent(file)
        store.markOutsideCapture(startedAt)
        store.cleanup()
    }

    /** True only if every pixel between the system bars is pure black. Stops at the first one that isn't. */
    private fun isBlack(bitmap: Bitmap): Boolean {
        val row = IntArray(bitmap.width)
        for (y in (bitmap.height * CHECKED_FROM).toInt() until (bitmap.height * CHECKED_TO).toInt()) {
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            if (row.any { it and 0xFFFFFF != 0 }) return false
        }
        return true
    }

    /** A small copy for the indicator; the full screenshot stays only in the file. */
    private fun thumbnailOf(bitmap: Bitmap): Bitmap? = runCatching {
        val scale = THUMBNAIL_HEIGHT.toFloat() / bitmap.height
        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, width, THUMBNAIL_HEIGHT, true)
        // createScaledBitmap hands back the same bitmap when no scaling is needed, and that one gets recycled.
        if (scaled === bitmap) bitmap.copy(Bitmap.Config.ARGB_8888, false) else scaled
    }.getOrNull()
}
