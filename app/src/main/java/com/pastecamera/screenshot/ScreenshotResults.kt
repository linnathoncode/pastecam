package com.pastecamera.screenshot

// Hands a finished screenshot from whichever service took it to the ScreenshotActivity that is waiting to show it. They
// all run in the same process, so a plain listener is enough. If nothing is waiting (the activity was closed or
// killed), the result falls back to a system toast so there is still some sign of it.

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.pastecamera.clipboard.ImageClipboard

sealed interface ScreenshotResult {
    /** The screenshot is on the clipboard. [thumbnail] is a small copy for the on-screen indicator. */
    class Copied(val thumbnail: Bitmap?) : ScreenshotResult

    /** The app on screen blocks screenshots, so there is no picture. The clipboard is untouched. */
    data object Protected : ScreenshotResult

    /** The accessibility service couldn't capture. The screen recording prompt can still be tried. */
    data object Unavailable : ScreenshotResult

    data object Failed : ScreenshotResult
}

object ScreenshotResults {
    private val main = Handler(Looper.getMainLooper())
    private var listener: ((ScreenshotResult) -> Unit)? = null

    /** Main thread only. */
    fun listen(onResult: (ScreenshotResult) -> Unit) {
        listener = onResult
    }

    /** Main thread only. Removes [onResult] if it is still the one listening. */
    fun stopListening(onResult: (ScreenshotResult) -> Unit) {
        if (listener === onResult) listener = null
    }

    /** Any thread. */
    fun deliver(context: Context, result: ScreenshotResult) {
        val appContext = context.applicationContext
        main.post {
            val waiting = listener
            if (waiting != null) {
                listener = null
                waiting(result)
            } else {
                fallbackToast(appContext, result)
            }
        }
    }

    private fun fallbackToast(context: Context, result: ScreenshotResult) {
        val text = when (result) {
            is ScreenshotResult.Copied ->
                if (ImageClipboard.systemShowsCopyOverlay) null else "Screenshot copied. Paste it anywhere"
            ScreenshotResult.Protected -> "This app blocks screenshots"
            ScreenshotResult.Unavailable, ScreenshotResult.Failed -> "Couldn't take the screenshot"
        } ?: return
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }
}
