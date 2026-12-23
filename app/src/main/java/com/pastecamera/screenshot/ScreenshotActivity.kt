package com.pastecamera.screenshot

// Gets the tile's screenshot taken, then shows that it was, the way the system screenshot does: a quick white flash and
// a short haptic tick, then a small card with the thumbnail at the top of the screen for a couple of seconds.
//
// With ScreenshotAccessibilityService turned on, that service takes it and Android asks nothing. Otherwise, or if that
// service can't capture, this asks for Android's screen capture consent and hands the answer to ScreenshotService.
//
// An app can only draw over other apps from a window of its own: a service can't open an activity after the capture
// without the "display over other apps" permission. So this activity stays open while the service captures. Until
// the result comes it is fully transparent, untouchable and unfocusable, so it is neither in the screenshot nor in
// the way.

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.pastecamera.MainActivity
import com.pastecamera.R

class ScreenshotActivity : ComponentActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private var waiting = false
    private var dismissing = false
    private val onResult: (ScreenshotResult) -> Unit = { result ->
        if (result is ScreenshotResult.Unavailable) askForConsent() else show(result)
    }

    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            ScreenshotService.start(this, result.resultCode, data, screenSize())
            waitForResult()
        } else {
            // Cancelling the prompt just ends here: nothing was captured, so there is nothing to say.
            finishWithoutAnimation()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideWindow()
        if (savedInstanceState != null) {
            // Recreated: either the prompt is still up from before, or the capture was already running.
            if (savedInstanceState.getBoolean(STATE_WAITING)) waitForResult()
            return
        }
        if (ScreenshotAccessibilityService.isTurnedOn(this)) captureWithoutPrompt() else askForConsent()
    }

    private fun captureWithoutPrompt() {
        waitForResult()
        // The quick settings panel is still sliding away when this opens. Nothing reports when it's gone, so give it time.
        handler.postDelayed({ captureWhenConnected(SystemClock.uptimeMillis() + CONNECT_LIMIT_MS) }, PANEL_CLOSE_MS)
    }

    /** Right after Pastecam starts, Android may still be starting the service, so give it a moment before the backup. */
    private fun captureWhenConnected(deadline: Long) {
        val service = ScreenshotAccessibilityService.connected
        when {
            service != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> service.capture()
            SystemClock.uptimeMillis() < deadline -> handler.postDelayed({ captureWhenConnected(deadline) }, CONNECT_POLL_MS)
            else -> askForConsent()
        }
    }

    private fun askForConsent() {
        if (isFinishing || isDestroyed) return
        // The prompt can stay up as long as the person likes, so the limit on waiting for a result doesn't apply.
        waiting = false
        handler.removeCallbacksAndMessages(null)
        ScreenshotResults.stopListening(onResult)
        val manager = getSystemService(MediaProjectionManager::class.java)
        val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Whole screen only: skips Android 14's "a single app" choice, which makes no sense for a screenshot.
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        consent.launch(captureIntent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_WAITING, waiting)
    }

    override fun onDestroy() {
        ScreenshotResults.stopListening(onResult)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun waitForResult() {
        waiting = true
        ScreenshotResults.listen(onResult)
        // The service gives up after a few seconds and reports that; this only catches a result that never comes.
        handler.postDelayed({ if (waiting) finishWithoutAnimation() }, WAIT_LIMIT_MS)
    }

    /** Invisible and click-through: a fully transparent window lets touches reach the app below. */
    private fun hideWindow() {
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        window.attributes = window.attributes.apply { alpha = 0f }
    }

    private fun show(result: ScreenshotResult) {
        if (isFinishing || isDestroyed) return
        waiting = false
        handler.removeCallbacksAndMessages(null)
        val success = result is ScreenshotResult.Copied

        val root = FrameLayout(this)
        setContentView(root)
        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        window.attributes = window.attributes.apply { alpha = 1f }

        // CONFIRM and REJECT are the system's own success and failure ticks; they follow the phone's touch feedback
        // setting, so someone who turned haptics off gets none.
        root.post {
            val haptic = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                    if (success) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.REJECT
                else -> if (success) HapticFeedbackConstants.VIRTUAL_KEY else HapticFeedbackConstants.LONG_PRESS
            }
            root.performHapticFeedback(haptic)
        }

        if (success && !reducedMotion()) {
            val flash = View(this).apply {
                setBackgroundColor(Color.WHITE)
                alpha = FLASH_ALPHA
            }
            root.addView(flash, FrameLayout.LayoutParams(MATCH, MATCH))
            flash.animate()
                .alpha(0f)
                .setDuration(FLASH_MS)
                .setListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        root.removeView(flash)
                        showCard(root, result)
                    }
                })
        } else {
            showCard(root, result)
        }
    }

    /**
     * Shrinks the window to a small card at the top, clear of the system's own copy preview at the bottom. Touches
     * outside the card go straight to the app below and close it early; a tap on the card opens Pastecam, where the
     * screenshot is the latest photo.
     */
    private fun showCard(root: FrameLayout, result: ScreenshotResult) {
        val success = result is ScreenshotResult.Copied
        if (isFinishing || isDestroyed) return
        val topInset = ViewCompat.getRootWindowInsets(window.decorView)
            ?.getInsets(WindowInsetsCompat.Type.systemBars())?.top ?: 0
        window.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
        )
        window.setLayout(WRAP, WRAP)
        window.attributes = window.attributes.apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = topInset + dp(10)
        }

        val card = card(result)
        root.addView(card, FrameLayout.LayoutParams(WRAP, WRAP))
        if (success) card.setOnClickListener { openPastecam() }

        if (!reducedMotion()) {
            card.alpha = 0f
            card.translationY = -dp(12).toFloat()
            card.animate().alpha(1f).translationY(0f).setDuration(CARD_IN_MS)
        }
        handler.postDelayed({ dismiss(card) }, if (success) CARD_SHOWN_MS else CARD_FAILED_SHOWN_MS)
    }

    private fun card(result: ScreenshotResult): View {
        val success = result is ScreenshotResult.Copied
        val thumbnail = (result as? ScreenshotResult.Copied)?.thumbnail
        val title = when (result) {
            is ScreenshotResult.Copied -> "Screenshot copied"
            ScreenshotResult.Protected -> "This screen can't be captured"
            ScreenshotResult.Unavailable, ScreenshotResult.Failed -> "Couldn't take the screenshot"
        }
        val detail = when (result) {
            is ScreenshotResult.Copied -> "Paste it anywhere · tap to open"
            ScreenshotResult.Protected -> "The app you're in blocks screenshots"
            ScreenshotResult.Unavailable, ScreenshotResult.Failed -> null
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(if (thumbnail != null) dp(8) else dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(15).toFloat()
                setColor(CARD_COLOR)
            }
            elevation = dp(6).toFloat()
            minimumHeight = dp(56)
        }
        if (thumbnail != null) {
            val image = ImageView(this).apply {
                setImageBitmap(thumbnail)
                scaleType = ImageView.ScaleType.CENTER_CROP
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, dp(6).toFloat())
                    }
                }
                clipToOutline = true
            }
            val height = dp(48)
            val width = (height * thumbnail.width.toFloat() / thumbnail.height).toInt().coerceAtLeast(dp(20))
            card.addView(image, LinearLayout.LayoutParams(width, height).apply { marginEnd = dp(12) })
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(
            TextView(this).apply {
                text = title
                setTextColor(if (success) TITLE_COLOR else ERROR_COLOR)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = ResourcesCompat.getFont(this@ScreenshotActivity, R.font.inter_semibold)
            },
        )
        if (detail != null) {
            texts.addView(
                TextView(this).apply {
                    text = detail
                    setTextColor(META_COLOR)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = ResourcesCompat.getFont(this@ScreenshotActivity, R.font.inter_regular)
                },
            )
        }
        card.addView(texts, LinearLayout.LayoutParams(WRAP, WRAP))
        return card
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // A touch outside the card: the app below gets it as well, so just get out of the way.
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            finishWithoutAnimation()
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    private fun dismiss(card: View) {
        if (dismissing) return
        dismissing = true
        if (reducedMotion()) {
            finishWithoutAnimation()
            return
        }
        card.animate().alpha(0f).setDuration(CARD_OUT_MS).withEndAction { finishWithoutAnimation() }
    }

    private fun openPastecam() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finishWithoutAnimation()
    }

    private fun reducedMotion(): Boolean =
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun screenSize(): ScreenSize {
        val dpi = resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            ScreenSize(bounds.width(), bounds.height(), dpi)
        } else {
            val metrics = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            ScreenSize(metrics.widthPixels, metrics.heightPixels, dpi)
        }
    }

    private fun finishWithoutAnimation() {
        if (isFinishing) return
        waiting = false
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        private const val STATE_WAITING = "waiting"
        private const val WAIT_LIMIT_MS = 8_000L
        private const val PANEL_CLOSE_MS = 700L
        private const val CONNECT_LIMIT_MS = 1_500L
        private const val CONNECT_POLL_MS = 100L
        private const val FLASH_ALPHA = 0.7f
        private const val FLASH_MS = 220L
        private const val CARD_IN_MS = 160L
        private const val CARD_OUT_MS = 150L
        private const val CARD_SHOWN_MS = 2_200L
        private const val CARD_FAILED_SHOWN_MS = 3_000L
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

        // Porcelain dark ink, so the card reads the same over light and dark apps.
        private val CARD_COLOR = Color.parseColor("#F2181A1F")
        private val TITLE_COLOR = Color.parseColor("#F0EFEA")
        private val META_COLOR = Color.parseColor("#9EA3AD")
        private val ERROR_COLOR = Color.parseColor("#DF6B62")

        fun intent(context: Context) = Intent(context, ScreenshotActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}

data class ScreenSize(val width: Int, val height: Int, val densityDpi: Int)
