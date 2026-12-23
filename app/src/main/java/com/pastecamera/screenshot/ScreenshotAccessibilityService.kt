package com.pastecamera.screenshot

// Takes the tile's screenshot without Android's screen recording prompt. The person turns this service on once in
// Android's accessibility settings; Android 11 and newer then let it take a screenshot at any time.
//
// It asks for that one ability and nothing else (see res/xml/screenshot_accessibility_service.xml): no accessibility
// events, no window content, no gestures. It only captures when ScreenshotActivity asks, after a tap on the tile.

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.annotation.RequiresApi
import java.util.concurrent.Executors
// Inside an AccessibilityService, plain "ScreenshotResult" means Android's own class of that name.
import com.pastecamera.screenshot.ScreenshotResult as Outcome

class ScreenshotAccessibilityService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private var busy = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        if (connected === this) connected = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (connected === this) connected = null
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** Main thread only. Takes one screenshot; the result goes to [ScreenshotResults]. */
    @RequiresApi(Build.VERSION_CODES.R)
    fun capture() {
        // One capture at a time: a second tap that lands mid-capture gets the first one's result.
        if (busy) return
        busy = true
        capture(startedAt = System.currentTimeMillis(), mayRetry = true)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun capture(startedAt: Long, mayRetry: Boolean) {
        val callback = object : TakeScreenshotCallback {
            override fun onSuccess(screenshot: ScreenshotResult) {
                deliver(keep(screenshot, startedAt))
            }

            override fun onFailure(errorCode: Int) {
                when (errorCode) {
                    // Android spaces these calls out, by up to a second.
                    ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT ->
                        if (mayRetry) {
                            main.postDelayed({ capture(startedAt, mayRetry = false) }, RETRY_MS)
                        } else {
                            deliver(Outcome.Unavailable)
                        }
                    ERROR_TAKE_SCREENSHOT_SECURE_WINDOW -> deliver(Outcome.Protected)
                    else -> deliver(Outcome.Unavailable)
                }
            }
        }
        runCatching { takeScreenshot(Display.DEFAULT_DISPLAY, worker, callback) }
            .onFailure { deliver(Outcome.Unavailable) }
    }

    /** Worker thread. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun keep(screenshot: ScreenshotResult, startedAt: Long): Outcome {
        val bitmap = screenshot.hardwareBuffer.use { buffer ->
            // The frame lives in graphics memory; reading and compressing it needs an ordinary copy.
            runCatching {
                val frame = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                frame?.copy(Bitmap.Config.ARGB_8888, false).also { frame?.recycle() }
            }.getOrNull()
        } ?: return Outcome.Unavailable
        return ScreenshotStore.keep(this, bitmap, startedAt).also { bitmap.recycle() }
    }

    private fun deliver(result: Outcome) {
        main.post { busy = false }
        ScreenshotResults.deliver(this, result)
    }

    companion object {
        private const val RETRY_MS = 1_000L

        // Outlives the service on purpose: turning the service off mid-capture must not leave Android's answer with
        // nowhere to run. It holds one idle thread, and only after the first screenshot.
        private val worker = Executors.newSingleThreadExecutor()

        /** The running service, or null while it's off or Android is still starting it. Main thread only. */
        var connected: ScreenshotAccessibilityService? = null
            private set

        /** Services can take screenshots from Android 11 on. */
        val isSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

        /** Whether the person has turned the service on, even if Android hasn't started it yet. */
        fun isTurnedOn(context: Context): Boolean {
            if (!isSupported) return false
            val component = ComponentName(context, ScreenshotAccessibilityService::class.java)
            return context.getSystemService(AccessibilityManager::class.java)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { info ->
                    val service = info.resolveInfo?.serviceInfo ?: return@any false
                    ComponentName(service.packageName, service.name) == component
                }
        }
    }
}
