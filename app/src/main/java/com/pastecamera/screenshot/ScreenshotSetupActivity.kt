package com.pastecamera.screenshot

// Where the person turns on screenshots without the prompt, once. Android only lets them do that in its own
// accessibility settings, so this says what the service does and opens that page. It opens on the tile's first tap,
// from the camera screen while the service is off, and on a long press on the tile.

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pastecamera.ui.ScreenshotSetupScreen
import com.pastecamera.ui.theme.PasteCameraTheme

class ScreenshotSetupActivity : ComponentActivity() {
    private var turnedOn by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        preferences(this).edit().putBoolean(OFFERED, true).apply()
        val fromTile = intent.getBooleanExtra(EXTRA_FROM_TILE, false)
        setContent {
            PasteCameraTheme {
                ScreenshotSetupScreen(
                    supported = ScreenshotAccessibilityService.isSupported,
                    turnedOn = turnedOn,
                    // Android 13 and newer lock this setting for apps installed from a file until it's allowed there.
                    mayBeRestricted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                    dismissLabel = if (fromTile) "Use the prompt this time" else "Not now",
                    onOpenAccessibilitySettings = { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onOpenAppInfo = {
                        open(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", packageName, null),
                            ),
                        )
                    },
                    onDismiss = {
                        if (fromTile) startActivity(ScreenshotActivity.intent(this))
                        finish()
                    },
                    onDone = { finish() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Coming back from Settings re-checks it.
        turnedOn = ScreenshotAccessibilityService.isTurnedOn(this)
    }

    private fun open(settings: Intent) {
        runCatching { startActivity(settings) }
            .onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    companion object {
        private const val EXTRA_FROM_TILE = "from_tile"
        private const val OFFERED = "setup_offered"

        private fun preferences(context: Context) =
            context.getSharedPreferences("screenshots", Context.MODE_PRIVATE)

        /** True until this screen has been shown once, on phones where the service exists and is off. */
        fun shouldOffer(context: Context): Boolean =
            canTurnOn(context) && !preferences(context).getBoolean(OFFERED, false)

        fun canTurnOn(context: Context): Boolean =
            ScreenshotAccessibilityService.isSupported && !ScreenshotAccessibilityService.isTurnedOn(context)

        fun intent(context: Context) = Intent(context, ScreenshotSetupActivity::class.java)

        fun tileIntent(context: Context) = intent(context)
            .putExtra(EXTRA_FROM_TILE, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
