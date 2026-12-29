package com.pastecamera

// Entry activity hosting the Porcelain-themed CameraScreen with edge-to-edge system bars.

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.core.content.ContextCompat
import com.pastecamera.camera.CameraViewModel
import com.pastecamera.ui.CameraScreen
import com.pastecamera.ui.theme.PasteCameraTheme
import com.pastecamera.update.AndroidPhone

class MainActivity : ComponentActivity() {
    private val viewModel: CameraViewModel by viewModels()

    // Shutter keys whose press was taken as a photo, so their release is swallowed too.
    private val heldShutterKeys = mutableSetOf<Int>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val darkTheme = isSystemInDarkTheme()
            DisposableEffect(darkTheme) {
                val style = if (darkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    )
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            val reducedMotion = Settings.Global.getFloat(
                contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
            PasteCameraTheme(darkTheme = darkTheme, reducedMotion = reducedMotion) {
                CameraScreen(viewModel)
            }
        }
    }

    /**
     * Volume, camera and focus keys take a photo while the viewfinder is showing, like stock camera apps.
     * Holding a key takes one photo: auto-repeats are swallowed. Elsewhere the keys behave as usual.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        if (keyCode !in SHUTTER_KEYS) return super.dispatchKeyEvent(event)
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0) {
                    if (!isViewfinderShowing()) return super.dispatchKeyEvent(event)
                    heldShutterKeys += keyCode
                    viewModel.capture()
                    return true
                }
                if (keyCode in heldShutterKeys) return true
            }
            KeyEvent.ACTION_UP -> if (heldShutterKeys.remove(keyCode)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppVisible()
        AndroidPhone.updater(this).opened()
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppHidden()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) viewModel.onAppFocused() else heldShutterKeys.clear()
    }

    private fun isViewfinderShowing(): Boolean {
        val state = viewModel.state.value
        return !state.showPreview && !state.showDoodle && !state.showJoin &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    private companion object {
        val SHUTTER_KEYS = setOf(
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_CAMERA,
            KeyEvent.KEYCODE_FOCUS,
        )
    }
}
